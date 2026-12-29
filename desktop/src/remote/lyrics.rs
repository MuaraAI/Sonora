use super::youtube;
use serde::Deserialize;

#[derive(Debug, Deserialize)]
struct LrcLibResponse {
    #[serde(rename = "syncedLyrics")]
    synced_lyrics: Option<String>,
    #[serde(rename = "plainLyrics")]
    plain_lyrics: Option<String>,
}

pub async fn fetch_lyrics(
    client: &reqwest::Client,
    title: &str,
    artist: &str,
    duration_sec: u64,
    video_id: Option<&str>,
) -> Option<(Option<String>, Option<String>)> {
    let clean_title = clean_query_title(title);
    let clean_artist = artist.replace(" - Topic", "").trim().to_string();

    // 1. LRCLIB exact match
    let mut url = format!(
        "https://lrclib.net/api/get?track_name={}&artist_name={}",
        urlencoding::encode(&clean_title),
        urlencoding::encode(&clean_artist)
    );
    if duration_sec > 0 {
        url.push_str(&format!("&duration={duration_sec}"));
    }
    if let Ok(resp) = client.get(&url).header("User-Agent", "Sonora/0.0.22").send().await {
        if resp.status().is_success() {
            if let Ok(parsed) = resp.json::<LrcLibResponse>().await {
                if parsed.synced_lyrics.is_some() || parsed.plain_lyrics.is_some() {
                    return Some((parsed.synced_lyrics, parsed.plain_lyrics));
                }
            }
        }
    }

    // 2. LRCLIB search fallback
    let q = format!("{clean_title} {clean_artist}");
    let search_url = format!("https://lrclib.net/api/search?q={}", urlencoding::encode(&q));
    if let Ok(resp) = client
        .get(&search_url)
        .header("User-Agent", "Sonora/0.0.22")
        .send()
        .await
    {
        if resp.status().is_success() {
            if let Ok(items) = resp.json::<Vec<LrcLibResponse>>().await {
                if let Some(best) = items
                    .iter()
                    .find(|i| i.synced_lyrics.is_some())
                    .or_else(|| items.iter().find(|i| i.plain_lyrics.is_some()))
                {
                    return Some((best.synced_lyrics.clone(), best.plain_lyrics.clone()));
                }
            }
        }
    }

    // 3. Official YouTube Music MPLYt_ fallback
    if let Some(vid) = video_id {
        if let Some(plain) = youtube::fetch_official_lyrics(client, vid).await {
            return Some((None, Some(plain)));
        }
    }

    None
}

fn clean_query_title(raw: &str) -> String {
    let mut out = raw.to_string();
    let lower_noise = [
        "(official video)",
        "(official audio)",
        "(official music video)",
        "(official lyric video)",
        "(lyrics)",
        "(lyric video)",
        "(lirik)",
        "(audio)",
        "(mv)",
        "[official video]",
        "[official audio]",
        "[official music video]",
        "[lyrics]",
        "[mv]",
    ];
    loop {
        let lower = out.to_ascii_lowercase();
        let mut changed = false;
        for noise in lower_noise {
            if let Some(pos) = lower.find(noise) {
                out.replace_range(pos..pos + noise.len(), "");
                changed = true;
                break;
            }
        }
        if !changed {
            break;
        }
    }
    out.trim().to_string()
}
