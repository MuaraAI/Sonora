use crate::domain::artwork::normalize_artwork_uri;
use crate::domain::models::{AudioQuality, Track, TrackSource};
use regex::Regex;
use serde_json::{json, Value};
use std::collections::HashSet;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

const WEB_USER_AGENT: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const YTM_CLIENT_VERSION: &str = "1.20250101.01.00";
const YTM_SONGS_PARAMS: &str = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D";

struct ClientSpec {
    name: &'static str,
    number: &'static str,
    version: &'static str,
    user_agent: &'static str,
    android_sdk: Option<u32>,
    device_make: Option<&'static str>,
    device_model: Option<&'static str>,
    os_name: Option<&'static str>,
    os_version: Option<&'static str>,
}

// Matches mediora v0.6.4 verified client priority: VISIONOS 1.02 primary -> IOS -> ANDROID -> ANDROID_VR (+ WATCH_HTML).
const PLAYER_CLIENTS: &[ClientSpec] = &[
    ClientSpec {
        name: "VISIONOS",
        number: "101",
        version: "1.02",
        user_agent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
        android_sdk: None,
        device_make: Some("Apple"),
        device_model: Some("RealityDevice17,1"),
        os_name: Some("visionOS"),
        os_version: Some("26.5.23O471"),
    },
    ClientSpec {
        name: "IOS",
        number: "5",
        version: "20.10.4",
        user_agent: "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
        android_sdk: None,
        device_make: Some("Apple"),
        device_model: Some("iPhone16,2"),
        os_name: Some("iPhone"),
        os_version: Some("18.3.2.22D82"),
    },
    ClientSpec {
        name: "ANDROID",
        number: "3",
        version: "20.10.38",
        user_agent: "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
        android_sdk: Some(34),
        device_make: None,
        device_model: None,
        os_name: Some("Android"),
        os_version: Some("14"),
    },
    ClientSpec {
        name: "ANDROID_VR",
        number: "28",
        version: "1.65.10",
        user_agent: "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user) gzip",
        android_sdk: Some(32),
        device_make: Some("Oculus"),
        device_model: Some("Quest 3"),
        os_name: Some("Android"),
        os_version: Some("12L"),
    },
];

#[derive(Debug, Clone)]
pub struct ExtractedStream {
    pub stream_url: String,
    pub hls_url: Option<String>,
    pub user_agent: String,
    pub ext: String,
    pub client_name: String,
}

static VISITOR_CACHE: OnceLock<Mutex<Option<(String, Instant)>>> = OnceLock::new();
static VISITOR_FETCH_LOCK: OnceLock<tokio::sync::Mutex<()>> = OnceLock::new();

pub fn build_http_client() -> reqwest::Client {
    let policy = reqwest::redirect::Policy::custom(|attempt| {
        if attempt.previous().len() >= 3 {
            return attempt.error("too many redirects");
        }
        let url_str = attempt.url().as_str();
        if is_allowed_stream_url(url_str) || is_allowed_artwork_url(url_str) {
            attempt.follow()
        } else {
            attempt.stop()
        }
    });
    reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(12))
        .read_timeout(Duration::from_secs(25))
        .redirect(policy)
        .build()
        .expect("build reqwest client with strict redirect policy")
}

pub async fn read_text_capped(resp: reqwest::Response, max_bytes: usize) -> Result<String, String> {
    use futures_util::StreamExt;
    let mut buf = Vec::new();
    let mut stream = resp.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let data = chunk.map_err(|e| format!("Read error: {e}"))?;
        if buf.len() + data.len() > max_bytes {
            return Err("Response exceeds size limit".to_string());
        }
        buf.extend_from_slice(&data);
    }
    String::from_utf8(buf).map_err(|_| "Invalid UTF-8 response".to_string())
}

pub fn is_allowed_artwork_url(raw: &str) -> bool {
    let Ok(parsed) = reqwest::Url::parse(raw.trim()) else {
        return false;
    };
    if parsed.scheme() != "https" || !parsed.username().is_empty() || parsed.password().is_some() {
        return false;
    }
    if let Some(port) = parsed.port() {
        if port != 443 {
            return false;
        }
    }
    let Some(host) = parsed.host_str().map(|h| h.to_ascii_lowercase()) else {
        return false;
    };
    matches!(
        host.as_str(),
        "i.ytimg.com"
            | "img.youtube.com"
            | "lh3.googleusercontent.com"
            | "yt3.ggpht.com"
            | "yt3.googleusercontent.com"
    )
}

pub fn is_allowed_stream_url(raw: &str) -> bool {
    let Ok(parsed) = reqwest::Url::parse(raw.trim()) else {
        return false;
    };
    if parsed.scheme() != "https" || !parsed.username().is_empty() || parsed.password().is_some() {
        return false;
    }
    if let Some(port) = parsed.port() {
        if port != 443 {
            return false;
        }
    }
    let Some(host) = parsed.host_str().map(|h| h.to_ascii_lowercase()) else {
        return false;
    };
    host == "googlevideo.com"
        || host.ends_with(".googlevideo.com")
        || host == "youtube.com"
        || host.ends_with(".youtube.com")
}

pub fn friendly_playback_error(raw: &str) -> String {
    let lower = raw.to_ascii_lowercase();
    if lower.contains("http 429") {
        "YouTube rate limit reached. Please wait a moment.".to_string()
    } else if lower.contains("login_required") || lower.contains("not a bot") || lower.contains("http 400") {
        "This track is temporarily restricted by YouTube.".to_string()
    } else if lower.contains("unplayable") {
        "This track is unavailable on YouTube.".to_string()
    } else if lower.contains("http 403") {
        "YouTube blocked this stream request. Try another track.".to_string()
    } else if lower.contains("network") || lower.contains("timeout") || lower.contains("dns") {
        "Network error. Check your connection and try again.".to_string()
    } else if raw.contains('{') || raw.contains('\n') {
        "Could not load audio stream".to_string()
    } else {
        raw.chars().take(72).collect()
    }
}

pub async fn search(client: &reqwest::Client, query: &str, limit: usize) -> Result<Vec<Track>, String> {
    let clean = query.trim();
    if clean.is_empty() {
        return Ok(Vec::new());
    }
    let safe_limit = limit.clamp(1, 30);

    // Run YouTube Music WEB_REMIX (clean songs + square HD covers) and regular YouTube HTML
    // search in parallel so indie, cover, and live tracks appear alongside official songs.
    let body = json!({
        "query": clean,
        "params": YTM_SONGS_PARAMS,
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": YTM_CLIENT_VERSION,
                "hl": "en",
                "gl": "US"
            }
        }
    });
    let ytm_fut = async {
        let resp = post_web_remix(
            client,
            "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
            &body,
        )
        .await?;
        Ok::<_, String>(parse_web_remix_songs(&resp, safe_limit))
    };

    let encoded = urlencoding::encode(clean);
    let url = format!("https://www.youtube.com/results?search_query={encoded}");
    let html_fut = async {
        let resp = client
            .get(url)
            .header("User-Agent", WEB_USER_AGENT)
            .send()
            .await
            .map_err(|e| friendly_playback_error(&format!("Network error: {e}")))?;
        if !resp.status().is_success() {
            return Err(friendly_playback_error(&format!(
                "HTTP {}",
                resp.status().as_u16()
            )));
        }
        let html = read_text_capped(resp, 4 * 1024 * 1024)
            .await
            .map_err(|e| friendly_playback_error(&format!("Read error: {e}")))?;
        capture_visitor_data(&html);
        Ok::<_, String>(parse_search_html(&html, safe_limit))
    };
    let html_fut = tokio::time::timeout(std::time::Duration::from_secs(5), html_fut);

    let (ytm_res, html_res) = tokio::join!(ytm_fut, html_fut);
    let html_res = match html_res {
        Ok(res) => res,
        Err(_) => Err(friendly_playback_error("Request timed out")),
    };
    match (ytm_res, html_res) {
        (Ok(ytm), Ok(html)) => Ok(merge_and_rank_search_results(clean, ytm, html, safe_limit)),
        (Ok(ytm), Err(_)) if !ytm.is_empty() => Ok(ytm),
        (Err(e), Ok(html)) if html.is_empty() => Err(friendly_playback_error(&e)),
        (Err(_), Ok(html)) => Ok(html),
        (Err(e), Err(_)) => Err(friendly_playback_error(&e)),
        (Ok(_), Err(e)) => Err(friendly_playback_error(&e)),
    }
}

pub fn merge_and_rank_search_results(
    query: &str,
    ytm: Vec<Track>,
    html: Vec<Track>,
    limit: usize,
) -> Vec<Track> {
    let q = query.trim().to_lowercase();
    let tokens: Vec<&str> = q.split_whitespace().filter(|t| !t.is_empty()).collect();
    let mut seen: HashSet<String> = HashSet::new();
    let mut scored: Vec<(i32, Track)> = Vec::with_capacity(ytm.len() + html.len());

    let score_track = |t: &Track, idx: usize, from_ytm: bool| -> i32 {
        let title = t.title.to_lowercase();
        let artist = t.artist.to_lowercase();
        let mut s = if from_ytm { 18 } else { 0 };
        if !q.is_empty() {
            if title == q {
                s += 100;
            } else if title.starts_with(&q) {
                s += 60;
            } else if title.contains(&q) {
                s += 40;
            }
            if artist.contains(&q) {
                s += 30;
            }
            if !tokens.is_empty()
                && tokens
                    .iter()
                    .all(|tok| title.contains(tok) || artist.contains(tok))
            {
                s += 25;
            }
        }
        s - idx.min(40) as i32
    };

    for (idx, t) in ytm.into_iter().enumerate() {
        if seen.insert(t.id.clone()) {
            let score = score_track(&t, idx, true);
            scored.push((score, t));
        }
    }
    for (idx, t) in html.into_iter().enumerate() {
        if seen.insert(t.id.clone()) {
            let score = score_track(&t, idx, false);
            scored.push((score, t));
        }
    }
    scored.sort_by(|a, b| b.0.cmp(&a.0));
    scored.into_iter().take(limit).map(|(_, t)| t).collect()
}

pub async fn fetch_suggestions(client: &reqwest::Client, query: &str) -> Vec<String> {
    let clean = query.trim();
    if clean.len() < 2 {
        return Vec::new();
    }
    let body = json!({
        "input": clean,
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": YTM_CLIENT_VERSION,
                "hl": "en",
                "gl": "US"
            }
        }
    });
    let Ok(resp) = post_web_remix(
        client,
        "https://music.youtube.com/youtubei/v1/music/get_search_suggestions?prettyPrint=false",
        &body,
    )
    .await
    else {
        return Vec::new();
    };
    parse_suggestions_json(&resp, 6)
}

pub async fn fetch_related_tracks(
    client: &reqwest::Client,
    video_id: &str,
    limit: usize,
) -> Vec<Track> {
    let body = json!({
        "videoId": video_id,
        "playlistId": format!("RDAMVM{video_id}"),
        "isAudioOnly": true,
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": YTM_CLIENT_VERSION,
                "hl": "en",
                "gl": "US"
            }
        }
    });
    let Ok(resp) = post_web_remix(
        client,
        "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
        &body,
    )
    .await
    else {
        return Vec::new();
    };
    parse_related_json(&resp, video_id, limit.clamp(1, 20))
}

fn parse_related_json(response_text: &str, seed_id: &str, limit: usize) -> Vec<Track> {
    static ID_RE: OnceLock<Regex> = OnceLock::new();
    static TITLE_RE: OnceLock<Regex> = OnceLock::new();
    static AUTHOR_RE: OnceLock<Regex> = OnceLock::new();
    static THUMB_RE: OnceLock<Regex> = OnceLock::new();
    static DUR_RE: OnceLock<Regex> = OnceLock::new();

    let id_re = ID_RE.get_or_init(|| Regex::new(r#""videoId":"([A-Za-z0-9_-]{11})""#).unwrap());
    let title_re =
        TITLE_RE.get_or_init(|| Regex::new(r#""title":\{"runs":\[\{"text":"((?:\\.|[^"\\])+)"#).unwrap());
    let author_re = AUTHOR_RE.get_or_init(|| {
        Regex::new(r#""shortBylineText":\{"runs":\[\{"text":"((?:\\.|[^"\\])+)"#).unwrap()
    });
    let thumb_re = THUMB_RE.get_or_init(|| {
        Regex::new(r#""(https://(?:lh3\.googleusercontent|yt3\.ggpht|i\.ytimg)\.com/[^"\\]+)""#).unwrap()
    });
    let dur_re = DUR_RE
        .get_or_init(|| Regex::new(r#""lengthText":\{"runs":\[\{"text":"([0-9:]+)""#).unwrap());

    let mut seen = HashSet::new();
    seen.insert(seed_id.to_string());
    let mut results = Vec::new();
    for block in response_text.split("\"playlistPanelVideoRenderer\":").skip(1) {
        if results.len() >= limit {
            break;
        }
        let block = &block[..floor_utf8(block, 4000)];
        let Some(vid_cap) = id_re.captures(block) else {
            continue;
        };
        let vid = vid_cap[1].to_string();
        if !seen.insert(vid.clone()) {
            continue;
        }
        let Some(title) = title_re.captures(block).map(|c| unescape_basic(&c[1]).trim().to_string()) else {
            continue;
        };
        let author = author_re
            .captures(block)
            .map(|c| {
                let raw = unescape_basic(&c[1]);
                raw.strip_suffix(" - Topic")
                    .unwrap_or(&raw)
                    .trim()
                    .to_string()
            })
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "YouTube Music".to_string());
        let dur_ms = dur_re
            .captures(block)
            .map(|c| parse_duration_sec(&c[1]) * 1000)
            .unwrap_or(0);
        let thumb = thumb_re
            .captures(block)
            .map(|c| normalize_artwork_uri(&unescape_basic(&c[1])))
            .unwrap_or_else(|| format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg"));

        results.push(Track {
            id: format!("yt:{vid}"),
            source: TrackSource::YouTube,
            title,
            artist: author,
            album: None,
            duration_ms: dur_ms,
            artwork_uri: Some(thumb),
            local_path: None,
            is_liked: false,
            liked_at: None,
        });
    }
    results
}

pub async fn fetch_official_lyrics(client: &reqwest::Client, video_id: &str) -> Option<String> {
    let next_body = json!({
        "videoId": video_id,
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": YTM_CLIENT_VERSION,
                "hl": "en",
                "gl": "US"
            }
        }
    });
    let next_resp = post_web_remix(
        client,
        "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
        &next_body,
    )
    .await
    .ok()?;
    let browse_id = parse_official_lyrics_browse_id(&next_resp)?;
    let browse_body = json!({
        "browseId": browse_id,
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": YTM_CLIENT_VERSION,
                "hl": "en",
                "gl": "US"
            }
        }
    });
    let browse_resp = post_web_remix(
        client,
        "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
        &browse_body,
    )
    .await
    .ok()?;
    parse_official_lyrics_json(&browse_resp)
}

pub async fn extract_audio_excluding(
    client: &reqwest::Client,
    video_id: &str,
    quality: AudioQuality,
    exclude: &[String],
) -> Result<ExtractedStream, String> {
    let visitor = ensure_visitor_data(client).await;
    let mut last_err = String::from("No audio stream available");

    for spec in PLAYER_CLIENTS {
        if exclude.iter().any(|e| e.eq_ignore_ascii_case(spec.name)) {
            continue;
        }
        match fetch_innertube_stream(client, video_id, spec, &visitor, quality).await {
            Ok(stream) => return Ok(stream),
            Err(err) => {
                last_err = err;
            }
        }
    }

    if !exclude.iter().any(|e| e.eq_ignore_ascii_case("WATCH_HTML")) {
        let watch_url = format!("https://www.youtube.com/watch?v={video_id}");
        if let Ok(resp) = client
            .get(&watch_url)
            .header("User-Agent", WEB_USER_AGENT)
            .send()
            .await
        {
            if let Ok(html) = read_text_capped(resp, 4 * 1024 * 1024).await {
                capture_visitor_data(&html);
                if let Some(player_json) = extract_watch_player_json(&html) {
                    if let Ok(stream) =
                        parse_player_json(&player_json, quality, WEB_USER_AGENT, "WATCH_HTML")
                    {
                        return Ok(stream);
                    }
                }
            }
        }
    }

    Err(friendly_playback_error(&last_err))
}

async fn ensure_visitor_data(client: &reqwest::Client) -> String {
    let cache = VISITOR_CACHE.get_or_init(|| Mutex::new(None));
    if let Ok(guard) = cache.lock() {
        if let Some((vd, at)) = guard.as_ref() {
            let ttl = if vd.is_empty() { 60 } else { 600 };
            if at.elapsed() < Duration::from_secs(ttl) {
                return vd.clone();
            }
        }
    }
    let _flight = VISITOR_FETCH_LOCK
        .get_or_init(|| tokio::sync::Mutex::new(()))
        .lock()
        .await;
    if let Ok(guard) = cache.lock() {
        if let Some((vd, at)) = guard.as_ref() {
            let ttl = if vd.is_empty() { 60 } else { 600 };
            if at.elapsed() < Duration::from_secs(ttl) {
                return vd.clone();
            }
        }
    }
    let mut captured = false;
    if let Ok(resp) = client
        .get("https://www.youtube.com/results?search_query=music")
        .header("User-Agent", WEB_USER_AGENT)
        .send()
        .await
    {
        if let Ok(html) = read_text_capped(resp, 4 * 1024 * 1024).await {
            let before = cache
                .lock()
                .ok()
                .and_then(|g| g.as_ref().map(|(v, _)| v.clone()))
                .unwrap_or_default();
            capture_visitor_data(&html);
            let after = cache
                .lock()
                .ok()
                .and_then(|g| g.as_ref().map(|(v, _)| v.clone()))
                .unwrap_or_default();
            captured = !after.is_empty() && after != before || !after.is_empty();
        }
    }
    if !captured {
        if let Ok(mut guard) = cache.lock() {
            *guard = Some((String::new(), Instant::now()));
        }
    }
    cache
        .lock()
        .ok()
        .and_then(|g| g.as_ref().map(|(vd, _)| vd.clone()))
        .unwrap_or_default()
}

fn capture_visitor_data(html: &str) {
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| Regex::new(r#""visitorData":"([^"]+)""#).unwrap());
    if let Some(caps) = re.captures(html) {
        let vd = caps[1].trim();
        if !vd.is_empty() && !vd.contains('\n') {
            let cache = VISITOR_CACHE.get_or_init(|| Mutex::new(None));
            if let Ok(mut guard) = cache.lock() {
                *guard = Some((vd.to_string(), Instant::now()));
            }
        }
    }
}

pub(crate) async fn post_web_remix(
    client: &reqwest::Client,
    url: &str,
    body: &Value,
) -> Result<String, String> {
    let resp = client
        .post(url)
        .header("Content-Type", "application/json")
        .header("User-Agent", WEB_USER_AGENT)
        .header("Origin", "https://music.youtube.com")
        .header("Referer", "https://music.youtube.com/")
        .header("X-YouTube-Client-Name", "67")
        .header("X-YouTube-Client-Version", YTM_CLIENT_VERSION)
        .json(body)
        .send()
        .await
        .map_err(|e| format!("Network error: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("WEB_REMIX HTTP {}", resp.status().as_u16()));
    }
    read_text_capped(resp, 4 * 1024 * 1024).await
}

async fn fetch_innertube_stream(
    client: &reqwest::Client,
    video_id: &str,
    spec: &ClientSpec,
    visitor_data: &str,
    quality: AudioQuality,
) -> Result<ExtractedStream, String> {
    let mut client_obj = json!({
        "clientName": spec.name,
        "clientVersion": spec.version,
        "hl": "en",
        "gl": "US"
    });
    if !visitor_data.is_empty() {
        client_obj["visitorData"] = json!(visitor_data);
    }
    if let Some(sdk) = spec.android_sdk {
        client_obj["androidSdkVersion"] = json!(sdk);
    }
    if let Some(v) = spec.device_make {
        client_obj["deviceMake"] = json!(v);
    }
    if let Some(v) = spec.device_model {
        client_obj["deviceModel"] = json!(v);
    }
    if let Some(v) = spec.os_name {
        client_obj["osName"] = json!(v);
    }
    if let Some(v) = spec.os_version {
        client_obj["osVersion"] = json!(v);
    }

    let body = json!({
        "videoId": video_id,
        "context": { "client": client_obj },
        "playbackContext": {
            "contentPlaybackContext": {
                "html5Preference": "HTML5_PREF_WANTS"
            }
        },
        "contentCheckOk": true,
        "racyCheckOk": true
    });

    let mut req = client
        .post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
        .header("Content-Type", "application/json")
        .header("User-Agent", spec.user_agent)
        .header("X-YouTube-Client-Name", spec.number)
        .header("X-YouTube-Client-Version", spec.version)
        .json(&body);
    if !visitor_data.is_empty() {
        req = req.header("X-Goog-Visitor-Id", visitor_data);
    }
    let resp = req.send().await.map_err(|e| format!("Network error: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("InnerTube HTTP {}", resp.status().as_u16()));
    }
    let text = read_text_capped(resp, 4 * 1024 * 1024).await?;
    parse_player_json(&text, quality, spec.user_agent, spec.name)
}

pub fn parse_player_json(
    response_text: &str,
    quality: AudioQuality,
    user_agent: &str,
    client_name: &str,
) -> Result<ExtractedStream, String> {
    let root: Value = serde_json::from_str(response_text).map_err(|_| "Invalid JSON".to_string())?;
    let status = root
        .pointer("/playabilityStatus/status")
        .and_then(Value::as_str)
        .unwrap_or("");
    if !status.is_empty() && status != "OK" {
        let reason = root
            .pointer("/playabilityStatus/reason")
            .and_then(Value::as_str)
            .unwrap_or("");
        return Err(format!("Playability {status}: {reason}"));
    }

    let hls_url = root
        .pointer("/streamingData/hlsManifestUrl")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|u| !u.is_empty() && is_allowed_stream_url(u))
        .map(String::from);

    let adaptive = root
        .pointer("/streamingData/adaptiveFormats")
        .and_then(Value::as_array)
        .ok_or_else(|| "No adaptive formats".to_string())?;

    // Prefer m4a/mp4 (itag=140) on desktop for zero-C-dependency rodio/symphonia decoding.
    let mut best_m4a: Option<(i64, String)> = None;
    let mut best_other: Option<(i64, String, String)> = None;

    for item in adaptive {
        let Some(url) = item.get("url").and_then(Value::as_str) else {
            continue;
        };
        if !is_allowed_stream_url(url) {
            continue;
        }
        let mime = item.get("mimeType").and_then(Value::as_str).unwrap_or("");
        if !mime.starts_with("audio/") {
            continue;
        }
        let itag = item.get("itag").and_then(Value::as_i64).unwrap_or(0);
        let bitrate = item
            .get("averageBitrate")
            .or_else(|| item.get("bitrate"))
            .and_then(Value::as_i64)
            .unwrap_or(0);
        let score = match quality {
            AudioQuality::Low => -bitrate + if itag == 139 { 1_000_000 } else { 0 },
            AudioQuality::Medium => -(bitrate - 128_000).abs() + if itag == 140 { 1_000_000 } else { 0 },
            AudioQuality::High => bitrate + if itag == 140 { 500_000 } else { 0 },
        };
        if mime.contains("mp4") {
            if best_m4a.as_ref().map(|(s, _)| score > *s).unwrap_or(true) {
                best_m4a = Some((score, url.to_string()));
            }
        } else if best_other.as_ref().map(|(s, _, _)| score > *s).unwrap_or(true) {
            best_other = Some((score, url.to_string(), "webm".to_string()));
        }
    }

    if let Some((_, url)) = best_m4a {
        return Ok(ExtractedStream {
            stream_url: url,
            hls_url,
            user_agent: user_agent.to_string(),
            ext: "m4a".to_string(),
            client_name: client_name.to_string(),
        });
    }
    if let Some((_, url, ext)) = best_other {
        return Ok(ExtractedStream {
            stream_url: url,
            hls_url,
            user_agent: user_agent.to_string(),
            ext,
            client_name: client_name.to_string(),
        });
    }
    Err("No audio-only format found".to_string())
}

pub fn parse_web_remix_songs(response_text: &str, limit: usize) -> Vec<Track> {
    static ID_RE: OnceLock<Regex> = OnceLock::new();
    static TEXT_RE: OnceLock<Regex> = OnceLock::new();
    static THUMB_RE: OnceLock<Regex> = OnceLock::new();
    static DUR_RE: OnceLock<Regex> = OnceLock::new();

    let id_re = ID_RE.get_or_init(|| Regex::new(r#""videoId":"([A-Za-z0-9_-]{11})""#).unwrap());
    let text_re = TEXT_RE.get_or_init(|| Regex::new(r#""text":"((?:\\.|[^"\\])+)""#).unwrap());
    let thumb_re = THUMB_RE.get_or_init(|| {
        Regex::new(r#""(https://(?:lh3\.googleusercontent|yt3\.ggpht|i\.ytimg)\.com/[^"\\]+)""#).unwrap()
    });
    let dur_re = DUR_RE.get_or_init(|| Regex::new(r"^\d{1,2}:\d{2}(?::\d{2})?$").unwrap());

    let mut seen = HashSet::new();
    let mut results = Vec::new();
    for block in response_text.split("\"musicResponsiveListItemRenderer\":").skip(1) {
        if results.len() >= limit {
            break;
        }
        let Some(vid_cap) = id_re.captures(block) else {
            continue;
        };
        let vid = vid_cap[1].to_string();
        if !seen.insert(vid.clone()) {
            continue;
        }
        let slice_end = floor_utf8(block, 4000);
        let runs: Vec<String> = text_re
            .captures_iter(&block[..slice_end])
            .map(|c| unescape_basic(&c[1]).trim().to_string())
            .filter(|t| !t.is_empty() && t != "•" && t != "·" && t != "," && t != "&")
            .collect();
        let Some(title) = runs.first().cloned() else {
            continue;
        };
        let author = runs
            .get(1)
            .map(|s| {
                s.strip_suffix(" - Topic")
                    .unwrap_or(s)
                    .trim()
                    .to_string()
            })
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "YouTube Music".to_string());
        let dur_ms = runs
            .iter()
            .find(|s| dur_re.is_match(s))
            .map(|s| parse_duration_sec(s) * 1000)
            .unwrap_or(0);
        let thumb = thumb_re
            .captures(block)
            .map(|c| normalize_artwork_uri(&unescape_basic(&c[1])))
            .unwrap_or_else(|| format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg"));

        results.push(Track {
            id: format!("yt:{vid}"),
            source: TrackSource::YouTube,
            title,
            artist: author,
            album: None,
            duration_ms: dur_ms,
            artwork_uri: Some(thumb),
            local_path: None,
            is_liked: false,
            liked_at: None,
        });
    }
    results
}

fn parse_search_html(html: &str, limit: usize) -> Vec<Track> {
    static TITLE_RE: OnceLock<Regex> = OnceLock::new();
    static AUTHOR_RE: OnceLock<Regex> = OnceLock::new();
    static DUR_RE: OnceLock<Regex> = OnceLock::new();
    let title_re = TITLE_RE
        .get_or_init(|| Regex::new(r#""title":\{"runs":\[\{"text":"((?:\\.|[^"\\])+)"#).unwrap());
    let author_re = AUTHOR_RE
        .get_or_init(|| Regex::new(r#""ownerText":\{"runs":\[\{"text":"((?:\\.|[^"\\])+)"#).unwrap());
    let dur_re = DUR_RE
        .get_or_init(|| Regex::new(r#""lengthText":\{[^}]*"simpleText":"([0-9:]+)""#).unwrap());

    let mut seen = HashSet::new();
    let mut results = Vec::new();
    for block in html.split("\"videoRenderer\":{\"videoId\":\"").skip(1) {
        if results.len() >= limit || block.len() < 11 {
            break;
        }
        let block = &block[..floor_utf8(block, 4000)];
        let Some(vid) = block.get(..11) else {
            continue;
        };
        if !vid.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-')
            || !seen.insert(vid.to_string())
        {
            continue;
        }
        let title = title_re
            .captures(block)
            .map(|c| unescape_basic(&c[1]))
            .unwrap_or_else(|| vid.to_string());
        let author = author_re
            .captures(block)
            .map(|c| unescape_basic(&c[1]))
            .unwrap_or_else(|| "YouTube".to_string());
        let dur_ms = dur_re
            .captures(block)
            .map(|c| parse_duration_sec(&c[1]) * 1000)
            .unwrap_or(0);
        results.push(Track {
            id: format!("yt:{vid}"),
            source: TrackSource::YouTube,
            title,
            artist: author,
            album: None,
            duration_ms: dur_ms,
            artwork_uri: Some(format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg")),
            local_path: None,
            is_liked: false,
            liked_at: None,
        });
    }
    results
}

fn parse_suggestions_json(response_text: &str, limit: usize) -> Vec<String> {
    let Ok(root) = serde_json::from_str::<Value>(response_text) else {
        return Vec::new();
    };
    let Some(contents) = root.get("contents").and_then(Value::as_array) else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for section in contents {
        let Some(items) = section
            .pointer("/searchSuggestionsSectionRenderer/contents")
            .and_then(Value::as_array)
        else {
            continue;
        };
        for item in items {
            if out.len() >= limit {
                return out;
            }
            let text = item
                .pointer("/searchSuggestionRenderer/navigationEndpoint/searchEndpoint/query")
                .and_then(Value::as_str);
            if let Some(t) = text.map(str::trim).filter(|s| !s.is_empty()) {
                if !out.iter().any(|existing| existing == t) {
                    out.push(t.to_string());
                }
            }
        }
    }
    out
}

pub fn parse_official_lyrics_browse_id(next_body: &str) -> Option<String> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| Regex::new(r#""browseId"\s*:\s*"(MPLYt_[A-Za-z0-9_-]+)""#).unwrap());
    re.captures(next_body).map(|c| c[1].to_string())
}

pub fn parse_official_lyrics_json(browse_body: &str) -> Option<String> {
    let (_, shelf) = browse_body.split_once("\"musicDescriptionShelfRenderer\":")?;
    let slice = &shelf[..floor_utf8(shelf, 64_000)];
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| {
        Regex::new(r#""description"\s*:\s*\{"runs"\s*:\s*\[\{"text"\s*:\s*"((?:\\.|[^"\\])+)""#)
            .unwrap()
    });
    let raw = re.captures(slice)?.get(1)?.as_str();
    let decoded = serde_json::from_str::<String>(&format!("\"{raw}\""))
        .unwrap_or_else(|_| unescape_basic(raw));
    let clean = decoded.replace('\r', "").trim().to_string();
    if clean.is_empty() {
        None
    } else {
        Some(clean)
    }
}

fn floor_utf8(s: &str, max_bytes: usize) -> usize {
    let mut end = s.len().min(max_bytes);
    while end > 0 && !s.is_char_boundary(end) {
        end -= 1;
    }
    end
}

pub fn extract_watch_player_json(html: &str) -> Option<String> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| {
        Regex::new(r"(?s)ytInitialPlayerResponse\s*=\s*(\{.+?\});\s*(?:var|let|const|</script>)")
            .unwrap()
    });
    re.captures(html).map(|c| c[1].to_string())
}

fn parse_duration_sec(text: &str) -> u64 {
    let parts: Vec<u64> = text
        .trim()
        .split(':')
        .filter_map(|p| p.parse::<u64>().ok())
        .collect();
    match parts.as_slice() {
        [m, s] => m * 60 + s,
        [h, m, s] => h * 3600 + m * 60 + s,
        _ => 0,
    }
}

fn unescape_basic(raw: &str) -> String {
    raw.replace("\\u0026", "&")
        .replace("\\u0027", "'")
        .replace("\\u003d", "=")
        .replace("\\/", "/")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn merges_and_ranks_parallel_search_results() {
        let mk = |id: &str, title: &str, artist: &str| Track {
            id: format!("yt:{id}"),
            source: TrackSource::YouTube,
            title: title.to_string(),
            artist: artist.to_string(),
            album: None,
            duration_ms: 180_000,
            artwork_uri: Some(format!("https://i.ytimg.com/vi/{id}/sddefault.jpg")),
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        let ytm = vec![
            mk("aaaaaaaaaaa", "Nina", ".Feast"),
            mk("bbbbbbbbbbb", "Random Mix", "Various"),
        ];
        let html = vec![
            mk("aaaaaaaaaaa", "Nina (Official Video)", ".Feast"),
            mk("ccccccccccc", "Nina (Acoustic Cover)", "Indie Singer"),
        ];
        let merged = merge_and_rank_search_results("nina", ytm, html, 10);
        assert_eq!(merged.len(), 3);
        assert_eq!(merged[0].id, "yt:aaaaaaaaaaa");
        assert_eq!(merged[0].title, "Nina"); // keeps clean WEB_REMIX metadata
        assert_eq!(merged[1].id, "yt:ccccccccccc"); // indie cover surfaces right after exact song
        assert_eq!(merged[2].id, "yt:bbbbbbbbbbb");
    }

    #[test]
    fn validates_stream_urls_strictly() {
        assert!(is_allowed_stream_url(
            "https://rr1---sn-test.googlevideo.com/videoplayback?itag=140"
        ));
        assert!(is_allowed_stream_url(
            "https://manifest.googlevideo.com/api/manifest/hls_variant/index.m3u8"
        ));
        assert!(!is_allowed_stream_url("http://rr1.googlevideo.com/videoplayback"));
        assert!(!is_allowed_stream_url("https://example.com/audio.m4a"));
    }

    #[test]
    fn parses_official_lyrics_and_hls_url() {
        let browse = r#"{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"Line 1\nLine 2"}]}}}"#;
        assert_eq!(parse_official_lyrics_json(browse).as_deref(), Some("Line 1\nLine 2"));

        let player = r#"{
            "playabilityStatus":{"status":"OK"},
            "streamingData":{
                "hlsManifestUrl":"https://manifest.googlevideo.com/api/manifest/hls_variant/index.m3u8",
                "adaptiveFormats":[
                    {"itag":140,"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","averageBitrate":128000,"url":"https://rr1.googlevideo.com/videoplayback?itag=140"}
                ]
            }
        }"#;
        let stream = parse_player_json(player, AudioQuality::Medium, "UA-Test", "VISIONOS").unwrap();
        assert_eq!(stream.ext, "m4a");
        assert_eq!(stream.client_name, "VISIONOS");
        assert!(stream.hls_url.is_some());
    }
}
