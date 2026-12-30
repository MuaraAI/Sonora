use crate::db::Database;
use crate::domain::artwork::normalize_artwork_uri;
use crate::domain::models::{Track, TrackSource};
use crate::remote::youtube;
use flate2::read::DeflateDecoder;
use rusqlite::{Connection, OpenFlags};
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};
use std::io::Read;
use std::path::Path;

const MAX_IMPORT_FILE_BYTES: u64 = 64 * 1024 * 1024;
const MAX_ZIP_ENTRY_BYTES: usize = 64 * 1024 * 1024;
const MAX_PLAYLIST_TRACKS: usize = 500;
const MAX_CSV_ROWS: usize = MAX_PLAYLIST_TRACKS + 1;
const YTM_CLIENT_VERSION: &str = "1.20250101.01.00";
const WEB_USER_AGENT: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

#[derive(Debug, Clone)]
pub enum ImportItem {
    Resolved(Track),
    NeedsSearch {
        title: String,
        artist: String,
        #[allow(dead_code)]
        album: Option<String>,
        #[allow(dead_code)]
        duration_ms: u64,
    },
}

#[derive(Debug, Clone)]
pub struct ImportedPlaylist {
    pub name: String,
    pub items: Vec<ImportItem>,
    pub liked: bool,
}

#[derive(Debug, Clone, Default)]
pub struct ImportSummary {
    pub playlists_created: usize,
    pub tracks_added: usize,
    pub unresolved_skipped: usize,
}

/// Extracts a validated YouTube / YouTube Music playlist ID from a URL or bare ID.
pub fn extract_playlist_id(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    if let Some(id) = extract_query_param(trimmed, "list") {
        if is_valid_playlist_id(&id) {
            return Some(id);
        }
        return None;
    }
    if is_valid_playlist_id(trimmed)
        && (trimmed.starts_with("PL")
            || trimmed.starts_with("OLAK5uy_")
            || trimmed.starts_with("RDCLAK5uy_")
            || trimmed.starts_with("UU")
            || trimmed.starts_with("FL")
            || trimmed.starts_with("LL"))
    {
        return Some(trimmed.to_string());
    }
    None
}

fn is_valid_playlist_id(id: &str) -> bool {
    (8..=128).contains(&id.len())
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-')
}

fn extract_video_id_from_str(raw: &str) -> Option<String> {
    let s = raw.trim();
    if let Some(v) = extract_query_param(s, "v") {
        if is_valid_video_id(&v) {
            return Some(v);
        }
    }
    if let Some(rest) = s
        .strip_prefix("https://youtu.be/")
        .or_else(|| s.strip_prefix("http://youtu.be/"))
    {
        let id = rest.split(['?', '&', '#', '/']).next().unwrap_or("");
        if is_valid_video_id(id) {
            return Some(id.to_string());
        }
    }
    if is_valid_video_id(s) {
        return Some(s.to_string());
    }
    None
}

fn is_valid_video_id(id: &str) -> bool {
    id.len() == 11
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-')
}

fn extract_query_param(raw: &str, key: &str) -> Option<String> {
    let query = raw.split('?').nth(1)?.split('#').next()?;
    for pair in query.split('&') {
        let (k, v) = pair.split_once('=')?;
        if k == key {
            return Some(v.to_string());
        }
    }
    None
}

/// Fetches a public YouTube or YouTube Music playlist without OAuth or login.
pub async fn fetch_youtube_playlist(
    client: &reqwest::Client,
    playlist_id: &str,
) -> Result<ImportedPlaylist, String> {
    if !is_valid_playlist_id(playlist_id) {
        return Err("Invalid playlist ID or URL".to_string());
    }
    let browse_id = if playlist_id.starts_with("VL") {
        playlist_id.to_string()
    } else {
        format!("VL{playlist_id}")
    };
    let body = json!({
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
    if let Ok(resp_text) = youtube::post_web_remix(
        client,
        "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
        &body,
    )
    .await
    {
        let parsed = parse_youtube_playlist_json(&resp_text, "YouTube Music Playlist");
        if !parsed.items.is_empty() {
            return Ok(parsed);
        }
    }

    // Fallback: public YouTube HTML page containing ytInitialData
    let url = format!(
        "https://www.youtube.com/playlist?list={}",
        urlencoding::encode(playlist_id)
    );
    let resp = client
        .get(url)
        .header("User-Agent", WEB_USER_AGENT)
        .send()
        .await
        .map_err(|e| youtube::friendly_playback_error(&format!("Network error: {e}")))?;
    if !resp.status().is_success() {
        return Err(format!(
            "Could not load playlist (HTTP {}). Make sure it is Public or Unlisted.",
            resp.status().as_u16()
        ));
    }
    let html = youtube::read_text_capped(resp, 4 * 1024 * 1024).await?;
    let json_text = extract_yt_initial_data(&html)
        .ok_or_else(|| "Playlist data not found (make sure it is Public or Unlisted)".to_string())?;
    let parsed = parse_youtube_playlist_json(&json_text, "YouTube Playlist");
    if parsed.items.is_empty() {
        return Err("No playable tracks found in playlist".to_string());
    }
    Ok(parsed)
}

fn extract_yt_initial_data(html: &str) -> Option<String> {
    let marker = "var ytInitialData = ";
    let start = html.find(marker)? + marker.len();
    let rest = &html[start..];
    let bytes = rest.as_bytes();
    let mut depth = 0i32;
    let mut in_str = false;
    let mut escape = false;
    let mut started = false;
    for (i, &b) in bytes.iter().enumerate() {
        if in_str {
            if escape {
                escape = false;
            } else if b == b'\\' {
                escape = true;
            } else if b == b'"' {
                in_str = false;
            }
            continue;
        }
        match b {
            b'"' => in_str = true,
            b'{' => {
                depth += 1;
                started = true;
            }
            b'}' => {
                depth -= 1;
                if started && depth == 0 {
                    return Some(rest[..=i].to_string());
                }
            }
            _ => {}
        }
    }
    None
}

/// Parses InnerTube WEB_REMIX browse JSON or YouTube `ytInitialData` playlist JSON.
pub fn parse_youtube_playlist_json(raw: &str, fallback_name: &str) -> ImportedPlaylist {
    let Ok(val) = serde_json::from_str::<Value>(raw) else {
        return ImportedPlaylist {
            name: fallback_name.to_string(),
            items: Vec::new(),
            liked: false,
        };
    };
    let title = extract_playlist_title(&val).unwrap_or_else(|| fallback_name.to_string());
    let mut tracks = Vec::new();
    let mut seen = HashSet::new();
    collect_playlist_tracks(&val, &mut tracks, &mut seen);
    ImportedPlaylist {
        name: title,
        items: tracks.into_iter().map(ImportItem::Resolved).collect(),
        liked: false,
    }
}

fn extract_playlist_title(val: &Value) -> Option<String> {
    val.pointer("/metadata/playlistMetadataRenderer/title")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToString::to_string)
        .or_else(|| {
            val.pointer("/header/musicDetailHeaderRenderer/title/runs/0/text")
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToString::to_string)
        })
        .or_else(|| {
            val.pointer("/header/musicEditablePlaylistDetailHeaderRenderer/header/musicDetailHeaderRenderer/title/runs/0/text")
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToString::to_string)
        })
}

fn collect_playlist_tracks(val: &Value, out: &mut Vec<Track>, seen: &mut HashSet<String>) {
    if out.len() >= MAX_PLAYLIST_TRACKS {
        return;
    }
    match val {
        Value::Object(map) => {
            if let Some(item) = map.get("musicResponsiveListItemRenderer") {
                if let Some(t) = parse_responsive_track(item) {
                    if seen.insert(t.id.clone()) {
                        out.push(t);
                    }
                }
            }
            if let Some(item) = map.get("playlistVideoRenderer") {
                if let Some(t) = parse_video_renderer_track(item) {
                    if seen.insert(t.id.clone()) {
                        out.push(t);
                    }
                }
            }
            for v in map.values() {
                if out.len() >= MAX_PLAYLIST_TRACKS {
                    return;
                }
                collect_playlist_tracks(v, out, seen);
            }
        }
        Value::Array(arr) => {
            for v in arr {
                if out.len() >= MAX_PLAYLIST_TRACKS {
                    return;
                }
                collect_playlist_tracks(v, out, seen);
            }
        }
        _ => {}
    }
}

fn parse_responsive_track(item: &Value) -> Option<Track> {
    let vid = item
        .pointer("/playlistItemData/videoId")
        .and_then(Value::as_str)
        .or_else(|| {
            item.pointer("/overlay/musicItemThumbnailOverlayRenderer/content/musicPlayButtonRenderer/playNavigationEndpoint/watchEndpoint/videoId")
                .and_then(Value::as_str)
        })?;
    if !is_valid_video_id(vid) {
        return None;
    }
    let title = item
        .pointer("/flexColumns/0/musicResponsiveListItemFlexColumnRenderer/text/runs/0/text")
        .and_then(Value::as_str)?
        .trim()
        .to_string();
    if title.is_empty() {
        return None;
    }
    let artist = item
        .pointer("/flexColumns/1/musicResponsiveListItemFlexColumnRenderer/text/runs/0/text")
        .and_then(Value::as_str)
        .map(clean_artist)
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "YouTube".to_string());
    let duration_ms = item
        .pointer("/fixedColumns/0/musicResponsiveListItemFixedColumnRenderer/text/runs/0/text")
        .and_then(Value::as_str)
        .map(parse_clock_ms)
        .unwrap_or(0);
    let artwork = item
        .pointer("/thumbnail/musicThumbnailRenderer/thumbnail/thumbnails")
        .and_then(Value::as_array)
        .and_then(|arr| arr.last())
        .and_then(|t| t.get("url"))
        .and_then(Value::as_str)
        .filter(|u| youtube::is_allowed_artwork_url(u))
        .map(normalize_artwork_uri)
        .unwrap_or_else(|| format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg"));

    Some(Track {
        id: format!("yt:{vid}"),
        source: TrackSource::YouTube,
        title,
        artist,
        album: None,
        duration_ms,
        artwork_uri: Some(artwork),
        local_path: None,
        is_liked: false,
        liked_at: None,
    })
}

fn parse_video_renderer_track(item: &Value) -> Option<Track> {
    let vid = item.get("videoId").and_then(Value::as_str)?;
    if !is_valid_video_id(vid) {
        return None;
    }
    let title = item
        .pointer("/title/runs/0/text")
        .or_else(|| item.pointer("/title/simpleText"))
        .and_then(Value::as_str)?
        .trim()
        .to_string();
    if title.is_empty() {
        return None;
    }
    let artist = item
        .pointer("/shortBylineText/runs/0/text")
        .and_then(Value::as_str)
        .map(clean_artist)
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "YouTube".to_string());
    let duration_ms = item
        .get("lengthSeconds")
        .and_then(Value::as_str)
        .and_then(|s| s.parse::<u64>().ok())
        .map(|s| s * 1000)
        .unwrap_or(0);
    let artwork = item
        .pointer("/thumbnail/thumbnails")
        .and_then(Value::as_array)
        .and_then(|arr| arr.last())
        .and_then(|t| t.get("url"))
        .and_then(Value::as_str)
        .filter(|u| youtube::is_allowed_artwork_url(u))
        .map(normalize_artwork_uri)
        .unwrap_or_else(|| format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg"));

    Some(Track {
        id: format!("yt:{vid}"),
        source: TrackSource::YouTube,
        title,
        artist,
        album: None,
        duration_ms,
        artwork_uri: Some(artwork),
        local_path: None,
        is_liked: false,
        liked_at: None,
    })
}

fn clean_artist(raw: &str) -> String {
    let trimmed = raw.trim();
    let trimmed = trimmed.strip_suffix(" - Topic").unwrap_or(trimmed);
    if let Some(pos) = trimmed.find(" and ") {
        if trimmed[pos + 5..].ends_with(" more") {
            return trimmed[..pos].trim().to_string();
        }
    }
    trimmed.to_string()
}

fn parse_clock_ms(s: &str) -> u64 {
    let parts: Vec<u64> = s
        .trim()
        .split(':')
        .filter_map(|p| p.parse::<u64>().ok())
        .collect();
    match parts.as_slice() {
        [m, sec] => (m * 60 + sec) * 1000,
        [h, m, sec] => (h * 3600 + m * 60 + sec) * 1000,
        _ => 0,
    }
}

/// Parses `.m3u` / `.m3u8` playlists supporting `#PLAYLIST:`, `#EXTINF:`, YouTube URLs, and local paths.
pub fn parse_m3u(content: &str, default_name: &str) -> ImportedPlaylist {
    let mut name = default_name.trim().to_string();
    if name.is_empty() {
        name = "Imported M3U".to_string();
    }
    let mut items = Vec::new();
    let mut pending_meta: Option<(String, String, u64)> = None;

    for raw_line in content.lines() {
        let line = raw_line.trim().trim_start_matches('\u{feff}');
        if line.is_empty() {
            continue;
        }
        if let Some(pl) = line.strip_prefix("#PLAYLIST:") {
            let trimmed = pl.trim();
            if !trimmed.is_empty() {
                name = trimmed.to_string();
            }
            continue;
        }
        if let Some(info) = line.strip_prefix("#EXTINF:") {
            let (dur_str, rest) = info.split_once(',').unwrap_or(("0", info));
            let dur_sec = dur_str.trim().parse::<i64>().ok().unwrap_or(0).max(0) as u64;
            let (artist, title) = split_artist_title(rest.trim());
            pending_meta = Some((artist, title, dur_sec * 1000));
            continue;
        }
        if line.starts_with('#') {
            continue;
        }

        let (meta_artist, meta_title, meta_dur) = pending_meta.take().unwrap_or_else(|| {
            let stem = Path::new(line)
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("Unknown Track");
            let (a, t) = split_artist_title(stem);
            (a, t, 0)
        });

        if let Some(vid) = extract_video_id_from_str(line) {
            items.push(ImportItem::Resolved(Track {
                id: format!("yt:{vid}"),
                source: TrackSource::YouTube,
                title: meta_title,
                artist: meta_artist,
                album: None,
                duration_ms: meta_dur,
                artwork_uri: Some(format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg")),
                local_path: None,
                is_liked: false,
                liked_at: None,
            }));
        } else if is_safe_local_audio_path(line) {
            let id = format!("local:{}", line);
            items.push(ImportItem::Resolved(Track {
                id,
                source: TrackSource::Local,
                title: meta_title,
                artist: meta_artist,
                album: None,
                duration_ms: meta_dur,
                artwork_uri: None,
                local_path: Some(line.to_string()),
                is_liked: false,
                liked_at: None,
            }));
        } else if !meta_title.is_empty() {
            items.push(ImportItem::NeedsSearch {
                title: meta_title,
                artist: meta_artist,
                album: None,
                duration_ms: meta_dur,
            });
        }
        if items.len() >= MAX_PLAYLIST_TRACKS {
            break;
        }
    }

    ImportedPlaylist {
        name,
        items,
        liked: false,
    }
}

fn is_safe_local_audio_path(line: &str) -> bool {
    // Reject UNC / network paths that could hang or leak NTLM credentials on Windows.
    if line.starts_with("\\\\") || line.starts_with("//") {
        return false;
    }
    let path = Path::new(line);
    let Some(ext) = path.extension().and_then(|e| e.to_str()) else {
        return false;
    };
    let ok_ext = matches!(
        ext.to_ascii_lowercase().as_str(),
        "mp3" | "m4a" | "flac" | "ogg" | "wav" | "opus" | "aac"
    );
    ok_ext && path.is_file()
}

fn split_artist_title(s: &str) -> (String, String) {
    if let Some((a, t)) = s.split_once(" - ") {
        let a = a.trim();
        let t = t.trim();
        if !a.is_empty() && !t.is_empty() {
            return (a.to_string(), t.to_string());
        }
    }
    ("Unknown Artist".to_string(), s.trim().to_string())
}

/// Parses CSV playlist exports (Spotify / Exportify / TuneMyMusic / generic title+artist CSV).
pub fn parse_csv(content: &str, default_name: &str) -> ImportedPlaylist {
    let name = if default_name.trim().is_empty() {
        "Imported CSV".to_string()
    } else {
        default_name.trim().to_string()
    };
    let rows = parse_csv_rows(content);
    let Some(header) = rows.first() else {
        return ImportedPlaylist {
            name,
            items: Vec::new(),
            liked: false,
        };
    };

    let headers_norm: Vec<String> = header
        .iter()
        .map(|h| h.trim().trim_start_matches('\u{feff}').to_ascii_lowercase())
        .collect();
    let find_col = |candidates: &[&str]| -> Option<usize> {
        for cand in candidates {
            if let Some(pos) = headers_norm.iter().position(|h| h == cand) {
                return Some(pos);
            }
        }
        for cand in candidates {
            if let Some(pos) = headers_norm.iter().position(|h| h.contains(cand)) {
                return Some(pos);
            }
        }
        None
    };

    let title_col = find_col(&["track name", "song title", "song name", "title", "track"]);
    let artist_col = find_col(&["artist name(s)", "artist name", "artists", "artist"]);
    let album_col = find_col(&["album name", "album"]);
    let dur_ms_col = find_col(&["duration (ms)", "duration_ms"]);
    let dur_sec_col = find_col(&["duration (sec)", "duration_s"]);
    let url_col = find_col(&["youtube url", "youtube", "video id", "url", "uri"]);
    let playlist_col = find_col(&["playlist name", "playlist"]);

    let Some(title_col) = title_col else {
        return ImportedPlaylist {
            name,
            items: Vec::new(),
            liked: false,
        };
    };

    let mut out_name = name;
    let mut items = Vec::new();
    for row in rows.iter().skip(1) {
        let title = row
            .get(title_col)
            .map(|s| s.trim())
            .unwrap_or("")
            .to_string();
        if title.is_empty() {
            continue;
        }
        let artist = artist_col
            .and_then(|i| row.get(i))
            .map(|s| s.replace(';', ", ").trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "Unknown Artist".to_string());
        let album = album_col
            .and_then(|i| row.get(i))
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        let duration_ms = dur_ms_col
            .and_then(|i| row.get(i))
            .and_then(|s| s.trim().parse::<u64>().ok())
            .or_else(|| {
                dur_sec_col
                    .and_then(|i| row.get(i))
                    .and_then(|s| s.trim().parse::<u64>().ok())
                    .map(|s| s * 1000)
            })
            .unwrap_or(0);
        if items.is_empty() {
            if let Some(p) = playlist_col
                .and_then(|i| row.get(i))
                .map(|s| s.trim())
                .filter(|s| !s.is_empty())
            {
                out_name = p.to_string();
            }
        }
        let yt_id = url_col
            .and_then(|i| row.get(i))
            .and_then(|s| extract_video_id_from_str(s));

        if let Some(vid) = yt_id {
            items.push(ImportItem::Resolved(Track {
                id: format!("yt:{vid}"),
                source: TrackSource::YouTube,
                title,
                artist,
                album,
                duration_ms,
                artwork_uri: Some(format!("https://i.ytimg.com/vi/{vid}/sddefault.jpg")),
                local_path: None,
                is_liked: false,
                liked_at: None,
            }));
        } else {
            items.push(ImportItem::NeedsSearch {
                title,
                artist,
                album,
                duration_ms,
            });
        }
        if items.len() >= MAX_PLAYLIST_TRACKS {
            break;
        }
    }

    ImportedPlaylist {
        name: out_name,
        items,
        liked: false,
    }
}

fn parse_csv_rows(content: &str) -> Vec<Vec<String>> {
    let mut rows = Vec::new();
    let mut row = Vec::new();
    let mut field = String::new();
    let mut in_quotes = false;
    let mut chars = content.chars().peekable();

    while let Some(c) = chars.next() {
        if in_quotes {
            if c == '"' {
                if chars.peek() == Some(&'"') {
                    field.push('"');
                    chars.next();
                } else {
                    in_quotes = false;
                }
            } else {
                field.push(c);
            }
            continue;
        }
        match c {
            '"' => in_quotes = true,
            ',' => {
                row.push(std::mem::take(&mut field));
            }
            '\r' => {
                if chars.peek() == Some(&'\n') {
                    chars.next();
                }
                row.push(std::mem::take(&mut field));
                if row.iter().any(|s| !s.trim().is_empty()) {
                    rows.push(std::mem::take(&mut row));
                    if rows.len() >= MAX_CSV_ROWS {
                        return rows;
                    }
                } else {
                    row.clear();
                }
            }
            '\n' => {
                row.push(std::mem::take(&mut field));
                if row.iter().any(|s| !s.trim().is_empty()) {
                    rows.push(std::mem::take(&mut row));
                    if rows.len() >= MAX_CSV_ROWS {
                        return rows;
                    }
                } else {
                    row.clear();
                }
            }
            _ => field.push(c),
        }
    }
    if !field.is_empty() || !row.is_empty() {
        row.push(field);
        if row.iter().any(|s| !s.trim().is_empty()) {
            rows.push(row);
        }
    }
    rows
}

/// Imports a playlist or backup file (`.backup`, `.zip`, `.db`, `.csv`, `.m3u`, `.m3u8`).
pub fn parse_import_file(path: &Path) -> Result<Vec<ImportedPlaylist>, String> {
    let meta = std::fs::metadata(path).map_err(|e| format!("Cannot read file: {e}"))?;
    if meta.len() > MAX_IMPORT_FILE_BYTES {
        return Err("File exceeds 64 MB import limit".to_string());
    }
    let ext = path
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let stem = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Imported Playlist");

    match ext.as_str() {
        "m3u" | "m3u8" => {
            let text =
                std::fs::read_to_string(path).map_err(|e| format!("Invalid UTF-8 playlist: {e}"))?;
            Ok(vec![parse_m3u(&text, stem)])
        }
        "csv" => {
            let text =
                std::fs::read_to_string(path).map_err(|e| format!("Invalid UTF-8 CSV: {e}"))?;
            Ok(vec![parse_csv(&text, stem)])
        }
        "db" => parse_metrolist_sqlite_file(path),
        "backup" | "zip" => {
            let bytes = std::fs::read(path).map_err(|e| format!("Cannot read archive: {e}"))?;
            let db_bytes = extract_zip_entry(&bytes, "song.db")
                .or_else(|| extract_zip_entry(&bytes, "music.db"))
                .ok_or_else(|| "No song.db found inside Metrolist backup archive".to_string())?;
            // Release raw archive buffer immediately to halve peak RAM during SQLite parsing.
            drop(bytes);
            let tmp_path = std::env::temp_dir().join(format!(
                "sonora_metrolist_import_{}_{}.db",
                std::process::id(),
                std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .map(|d| d.as_nanos())
                    .unwrap_or(0)
            ));
            struct TempFileGuard(std::path::PathBuf);
            impl Drop for TempFileGuard {
                fn drop(&mut self) {
                    let _ = std::fs::remove_file(&self.0);
                }
            }
            let _guard = TempFileGuard(tmp_path.clone());
            {
                use std::io::Write;
                let mut opts = std::fs::OpenOptions::new();
                opts.write(true).create_new(true);
                #[cfg(unix)]
                {
                    use std::os::unix::fs::OpenOptionsExt;
                    opts.mode(0o600);
                }
                let mut f = opts
                    .open(&tmp_path)
                    .map_err(|e| format!("Cannot create temp database: {e}"))?;
                f.write_all(&db_bytes)
                    .map_err(|e| format!("Cannot write temp database: {e}"))?;
            }
            drop(db_bytes);
            parse_metrolist_sqlite_file(&tmp_path)
        }
        _ => Err(format!("Unsupported import format: .{ext}")),
    }
}

/// Pure-Rust single-entry ZIP extractor (supports Stored 0 & Deflate 8, zip-bomb & traversal safe).
pub fn extract_zip_entry(zip_bytes: &[u8], target_basename: &str) -> Option<Vec<u8>> {
    let target_lower = target_basename.to_ascii_lowercase();
    let mut off = 0usize;
    while off + 30 <= zip_bytes.len() {
        let sig = u32::from_le_bytes(zip_bytes[off..off + 4].try_into().ok()?);
        if sig != 0x0403_4b50 {
            break;
        }
        let flags = u16::from_le_bytes(zip_bytes[off + 6..off + 8].try_into().ok()?);
        let method = u16::from_le_bytes(zip_bytes[off + 8..off + 10].try_into().ok()?);
        let comp_size = u32::from_le_bytes(zip_bytes[off + 18..off + 22].try_into().ok()?) as usize;
        let uncomp_size =
            u32::from_le_bytes(zip_bytes[off + 22..off + 26].try_into().ok()?) as usize;
        let name_len = u16::from_le_bytes(zip_bytes[off + 26..off + 28].try_into().ok()?) as usize;
        let extra_len = u16::from_le_bytes(zip_bytes[off + 28..off + 30].try_into().ok()?) as usize;

        let name_start = off + 30;
        let data_start = name_start.checked_add(name_len)?.checked_add(extra_len)?;
        if data_start > zip_bytes.len() {
            return None;
        }
        let name = std::str::from_utf8(&zip_bytes[name_start..name_start + name_len]).ok()?;
        let data_size = if (flags & 0x0008) != 0 && comp_size == 0 {
            // Data descriptor fallback unsupported for local scan; use central dir instead.
            return extract_zip_entry_central(zip_bytes, &target_lower);
        } else {
            comp_size
        };
        let data_end = data_start.checked_add(data_size)?;
        if data_end > zip_bytes.len() {
            return None;
        }

        let safe_name = !name.contains("..") && !name.starts_with('/');
        let base = name
            .rsplit(['/', '\\'])
            .next()
            .unwrap_or(name)
            .to_ascii_lowercase();
        if safe_name && base == target_lower {
            if uncomp_size > MAX_ZIP_ENTRY_BYTES {
                return None;
            }
            return decompress_entry(&zip_bytes[data_start..data_end], method);
        }
        off = data_end;
    }
    extract_zip_entry_central(zip_bytes, &target_lower)
}

fn extract_zip_entry_central(zip_bytes: &[u8], target_lower: &str) -> Option<Vec<u8>> {
    // Locate EOCD signature within the last 65557 bytes verifying comment length matches EOF.
    let search_start = zip_bytes.len().saturating_sub(65557);
    let eocd_pos = (search_start..=zip_bytes.len().checked_sub(22)?)
        .rev()
        .find(|&i| {
            if &zip_bytes[i..i + 4] != b"PK\x05\x06" {
                return false;
            }
            let cmt_len =
                u16::from_le_bytes([zip_bytes[i + 20], zip_bytes[i + 21]]) as usize;
            i.checked_add(22)
                .and_then(|n| n.checked_add(cmt_len))
                == Some(zip_bytes.len())
        })?;
    let cd_size = u32::from_le_bytes(zip_bytes[eocd_pos + 12..eocd_pos + 16].try_into().ok()?) as usize;
    let cd_off = u32::from_le_bytes(zip_bytes[eocd_pos + 16..eocd_pos + 20].try_into().ok()?) as usize;
    let mut off = cd_off;
    let cd_end = cd_off.checked_add(cd_size)?.min(zip_bytes.len());

    while off + 46 <= cd_end {
        if &zip_bytes[off..off + 4] != b"PK\x01\x02" {
            break;
        }
        let method = u16::from_le_bytes(zip_bytes[off + 10..off + 12].try_into().ok()?);
        let comp_size = u32::from_le_bytes(zip_bytes[off + 20..off + 24].try_into().ok()?) as usize;
        let uncomp_size =
            u32::from_le_bytes(zip_bytes[off + 24..off + 28].try_into().ok()?) as usize;
        let name_len = u16::from_le_bytes(zip_bytes[off + 28..off + 30].try_into().ok()?) as usize;
        let extra_len = u16::from_le_bytes(zip_bytes[off + 30..off + 32].try_into().ok()?) as usize;
        let comment_len =
            u16::from_le_bytes(zip_bytes[off + 32..off + 34].try_into().ok()?) as usize;
        let local_off = u32::from_le_bytes(zip_bytes[off + 42..off + 46].try_into().ok()?) as usize;
        let name_start = off + 46;
        let name_end = name_start.checked_add(name_len)?;
        if name_end > cd_end {
            return None;
        }
        let name = std::str::from_utf8(&zip_bytes[name_start..name_end]).ok()?;
        let safe_name = !name.contains("..") && !name.starts_with('/');
        let base = name
            .rsplit(['/', '\\'])
            .next()
            .unwrap_or(name)
            .to_ascii_lowercase();
        if safe_name && base == target_lower {
            let local_hdr_end = local_off.checked_add(30)?;
            if uncomp_size > MAX_ZIP_ENTRY_BYTES || local_hdr_end > zip_bytes.len() {
                return None;
            }
            if &zip_bytes[local_off..local_off + 4] != b"PK\x03\x04" {
                return None;
            }
            let l_name_len =
                u16::from_le_bytes(zip_bytes[local_off + 26..local_off + 28].try_into().ok()?)
                    as usize;
            let l_extra_len =
                u16::from_le_bytes(zip_bytes[local_off + 28..local_off + 30].try_into().ok()?)
                    as usize;
            let data_start = local_hdr_end.checked_add(l_name_len)?.checked_add(l_extra_len)?;
            let data_end = data_start.checked_add(comp_size)?;
            if data_end > zip_bytes.len() {
                return None;
            }
            return decompress_entry(&zip_bytes[data_start..data_end], method);
        }
        off = name_end.checked_add(extra_len)?.checked_add(comment_len)?;
    }
    None
}

fn decompress_entry(raw: &[u8], method: u16) -> Option<Vec<u8>> {
    match method {
        0 => (raw.len() <= MAX_ZIP_ENTRY_BYTES).then(|| raw.to_vec()),
        8 => {
            let mut dec = DeflateDecoder::new(raw).take((MAX_ZIP_ENTRY_BYTES + 1) as u64);
            let mut out = Vec::new();
            dec.read_to_end(&mut out).ok()?;
            if out.len() > MAX_ZIP_ENTRY_BYTES {
                return None;
            }
            Some(out)
        }
        _ => None,
    }
}

fn table_columns(conn: &Connection, table: &str) -> HashSet<String> {
    let mut cols = HashSet::new();
    let sql = format!("PRAGMA table_info(\"{table}\")");
    if let Ok(mut stmt) = conn.prepare(&sql) {
        if let Ok(rows) = stmt.query_map([], |r| r.get::<_, String>(1)) {
            for c in rows.flatten() {
                cols.insert(c);
            }
        }
    }
    cols
}

/// Parses a Metrolist / InnerTune / OuterTune Room SQLite database read-only.
pub fn parse_metrolist_sqlite_file(db_path: &Path) -> Result<Vec<ImportedPlaylist>, String> {
    let conn = Connection::open_with_flags(db_path, OpenFlags::SQLITE_OPEN_READ_ONLY)
        .map_err(|e| format!("Invalid SQLite backup: {e}"))?;
    let _ = conn.execute_batch("PRAGMA trusted_schema = OFF; PRAGMA query_only = ON;");

    let song_is_table: i64 = conn
        .query_row(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'song'",
            [],
            |r| r.get(0),
        )
        .unwrap_or(0);
    if song_is_table == 0 {
        return Err("Database does not look like a Metrolist backup (missing song table)".to_string());
    }

    let song_cols = table_columns(&conn, "song");
    if !song_cols.contains("id") || !song_cols.contains("title") {
        return Err("Database does not look like a Metrolist backup (missing song table)".to_string());
    }

    let artist_cols = table_columns(&conn, "artist");
    let map_cols = table_columns(&conn, "song_artist_map");
    let mut artists_by_song: HashMap<String, Vec<String>> = HashMap::new();
    if artist_cols.contains("id")
        && artist_cols.contains("name")
        && map_cols.contains("songId")
        && map_cols.contains("artistId")
    {
        let order = if map_cols.contains("position") {
            "ORDER BY sam.position ASC"
        } else {
            ""
        };
        let q = format!(
            "SELECT sam.songId, a.name FROM song_artist_map sam \
             INNER JOIN artist a ON a.id = sam.artistId {order} LIMIT 50000"
        );
        if let Ok(mut stmt) = conn.prepare(&q) {
            if let Ok(rows) = stmt.query_map([], |r| {
                Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?))
            }) {
                for pair in rows.flatten() {
                    artists_by_song.entry(pair.0).or_default().push(pair.1);
                }
            }
        }
    }

    let dur_expr = if song_cols.contains("duration") {
        "COALESCE(duration, 0)"
    } else {
        "0"
    };
    let thumb_expr = if song_cols.contains("thumbnailUrl") {
        "thumbnailUrl"
    } else {
        "NULL"
    };
    let liked_expr = if song_cols.contains("liked") {
        "COALESCE(liked, 0)"
    } else {
        "0"
    };

    let mut songs: HashMap<String, Track> = HashMap::new();
    let mut liked_ids: Vec<String> = Vec::new();
    let song_sql = format!(
        "SELECT id, substr(title, 1, 256), {dur_expr}, {thumb_expr}, {liked_expr} FROM song LIMIT 10000"
    );
    if let Ok(mut stmt) = conn.prepare(&song_sql) {
        let rows = stmt
            .query_map([], |r| {
                Ok((
                    r.get::<_, String>(0)?,
                    r.get::<_, String>(1)?,
                    r.get::<_, i64>(2)?,
                    r.get::<_, Option<String>>(3)?,
                    r.get::<_, i64>(4)?,
                ))
            })
            .map_err(|e| format!("Failed reading song table: {e}"))?;
        for row in rows.flatten() {
            let (id, title, dur_sec, thumb, liked) = row;
            if !is_valid_video_id(&id) || title.trim().is_empty() {
                continue;
            }
            let artist = artists_by_song
                .get(&id)
                .map(|v| v.join(", "))
                .filter(|s| !s.trim().is_empty())
                .unwrap_or_else(|| "YouTube".to_string());
            let artwork = thumb
                .as_deref()
                .filter(|u| youtube::is_allowed_artwork_url(u))
                .map(normalize_artwork_uri)
                .unwrap_or_else(|| format!("https://i.ytimg.com/vi/{id}/sddefault.jpg"));
            if liked != 0 {
                liked_ids.push(id.clone());
            }
            songs.insert(
                id.clone(),
                Track {
                    id: format!("yt:{id}"),
                    source: TrackSource::YouTube,
                    title: title.trim().to_string(),
                    artist,
                    album: None,
                    duration_ms: (dur_sec.max(0) as u64) * 1000,
                    artwork_uri: Some(artwork),
                    local_path: None,
                    is_liked: liked != 0,
                    liked_at: None,
                },
            );
        }
    }

    let mut out = Vec::new();
    let pl_cols = table_columns(&conn, "playlist");
    let pl_map_cols = table_columns(&conn, "playlist_song_map");
    if pl_cols.contains("id")
        && pl_cols.contains("name")
        && pl_map_cols.contains("playlistId")
        && pl_map_cols.contains("songId")
    {
        let order = if pl_map_cols.contains("position") {
            "ORDER BY p.name ASC, m.position ASC"
        } else {
            "ORDER BY p.name ASC"
        };
        let q = format!(
            "SELECT p.id, p.name, m.songId FROM playlist p \
             INNER JOIN playlist_song_map m ON m.playlistId = p.id {order}"
        );
        let mut by_pl: Vec<(String, String, Vec<ImportItem>)> = Vec::new();
        let mut idx_map: HashMap<String, usize> = HashMap::new();
        if let Ok(mut stmt) = conn.prepare(&q) {
            if let Ok(rows) = stmt.query_map([], |r| {
                let pid = match r.get_ref(0)? {
                    rusqlite::types::ValueRef::Integer(i) => i.to_string(),
                    rusqlite::types::ValueRef::Text(b) => {
                        String::from_utf8_lossy(b).to_string()
                    }
                    _ => String::new(),
                };
                Ok((pid, r.get::<_, String>(1)?, r.get::<_, String>(2)?))
            }) {
                for row in rows.flatten() {
                    let (pid, pname, sid) = row;
                    let Some(track) = songs.get(&sid) else {
                        continue;
                    };
                    let idx = *idx_map.entry(pid.clone()).or_insert_with(|| {
                        let i = by_pl.len();
                        by_pl.push((pid, pname.trim().to_string(), Vec::new()));
                        i
                    });
                    if by_pl[idx].2.len() < MAX_PLAYLIST_TRACKS {
                        by_pl[idx].2.push(ImportItem::Resolved(track.clone()));
                    }
                }
            }
        }
        for (_, pname, items) in by_pl {
            if !pname.is_empty() && !items.is_empty() {
                out.push(ImportedPlaylist {
                    name: pname,
                    items,
                    liked: false,
                });
            }
        }
    }

    if !liked_ids.is_empty() {
        let items: Vec<ImportItem> = liked_ids
            .into_iter()
            .take(MAX_PLAYLIST_TRACKS)
            .filter_map(|id| songs.get(&id).cloned().map(ImportItem::Resolved))
            .collect();
        if !items.is_empty() {
            out.push(ImportedPlaylist {
                name: "Liked (Metrolist)".to_string(),
                items,
                liked: true,
            });
        }
    }

    if out.is_empty() {
        return Err("No playlists or liked songs found in Metrolist backup".to_string());
    }
    Ok(out)
}

/// Inserts resolved playlists and tracks into Sonora's SQLite database.
pub fn apply_import_to_db(db: &Database, playlists: &[ImportedPlaylist]) -> ImportSummary {
    let mut summary = ImportSummary::default();
    let now = chrono::Utc::now().timestamp_millis();

    for pl in playlists {
        let mut resolved = Vec::new();
        for item in &pl.items {
            match item {
                ImportItem::Resolved(t) => resolved.push(t.clone()),
                ImportItem::NeedsSearch { .. } => summary.unresolved_skipped += 1,
            }
        }
        if resolved.is_empty() {
            continue;
        }
        let Ok(pl_id) = db.create_playlist(&pl.name) else {
            continue;
        };
        summary.playlists_created += 1;
        for track in resolved {
            let _ = db.upsert_track(&track);
            if pl.liked || track.is_liked {
                let _ = db.set_liked(&track.id, true, Some(now));
            }
            if db.add_track_to_playlist(pl_id, &track).unwrap_or(false) {
                summary.tracks_added += 1;
            }
        }
    }
    summary
}

#[cfg(test)]
mod tests {
    use super::*;
    use flate2::write::DeflateEncoder;
    use flate2::Compression;
    use std::io::Write;

    fn build_minimal_zip(name: &str, data: &[u8], deflate: bool) -> Vec<u8> {
        let (method, payload) = if deflate {
            let mut enc = DeflateEncoder::new(Vec::new(), Compression::default());
            enc.write_all(data).unwrap();
            (8u16, enc.finish().unwrap())
        } else {
            (0u16, data.to_vec())
        };
        let mut out = Vec::new();
        out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
        out.extend_from_slice(&20u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&method.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
        out.extend_from_slice(&(data.len() as u32).to_le_bytes());
        out.extend_from_slice(&(name.len() as u16).to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(name.as_bytes());
        out.extend_from_slice(&payload);
        out
    }

    #[test]
    fn extracts_valid_youtube_playlist_ids_only() {
        assert_eq!(
            extract_playlist_id("https://music.youtube.com/playlist?list=PL1234567890abcdef"),
            Some("PL1234567890abcdef".to_string())
        );
        assert_eq!(
            extract_playlist_id("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=OLAK5uy_abc12345"),
            Some("OLAK5uy_abc12345".to_string())
        );
        assert_eq!(
            extract_playlist_id("PLabcdefghijklmnop"),
            Some("PLabcdefghijklmnop".to_string())
        );
        assert_eq!(extract_playlist_id("javascript:alert(1)"), None);
        assert_eq!(extract_playlist_id("short"), None);
    }

    #[test]
    fn parses_web_remix_playlist_json() {
        let sample = r#"{
            "header": { "musicDetailHeaderRenderer": { "title": { "runs": [{ "text": "Late Night" }] } } },
            "contents": {
                "items": [
                    {
                        "musicResponsiveListItemRenderer": {
                            "playlistItemData": { "videoId": "dQw4w9WgXcQ" },
                            "flexColumns": [
                                { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Song One" }] } } },
                                { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Artist A - Topic" }] } } }
                            ],
                            "fixedColumns": [
                                { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "3:12" }] } } }
                            ]
                        }
                    }
                ]
            }
        }"#;
        let parsed = parse_youtube_playlist_json(sample, "Fallback");
        assert_eq!(parsed.name, "Late Night");
        assert_eq!(parsed.items.len(), 1);
        match &parsed.items[0] {
            ImportItem::Resolved(t) => {
                assert_eq!(t.id, "yt:dQw4w9WgXcQ");
                assert_eq!(t.title, "Song One");
                assert_eq!(t.artist, "Artist A");
                assert_eq!(t.duration_ms, 192_000);
            }
            _ => panic!("expected resolved track"),
        }
    }

    #[test]
    fn parses_m3u_with_youtube_and_search_fallback() {
        let m3u = "#EXTM3U\n#PLAYLIST:Chill Mix\n#EXTINF:215,Hindia - Nina\nhttps://www.youtube.com/watch?v=abcDEF12345\n#EXTINF:180,Bernadya - Satu Bulan\nmissing_local.mp3\n";
        let pl = parse_m3u(m3u, "Fallback");
        assert_eq!(pl.name, "Chill Mix");
        assert_eq!(pl.items.len(), 2);
        assert!(matches!(&pl.items[0], ImportItem::Resolved(t) if t.id == "yt:abcDEF12345"));
        assert!(matches!(&pl.items[1], ImportItem::NeedsSearch { artist, title, duration_ms: 180_000, .. } if artist == "Bernadya" && title == "Satu Bulan"));
    }

    #[test]
    fn parses_exportify_csv_with_quoted_commas() {
        let csv = "Track URI,Track Name,Artist Name(s),Album Name,Duration (ms)\nspotify:track:123,\"Hello, World\",\"Artist A;Artist B\",My Album,195000\nhttps://youtu.be/dQw4w9WgXcQ,\"Love Options\",BESTie,Single,192000\n";
        let pl = parse_csv(csv, "Spotify Export");
        assert_eq!(pl.name, "Spotify Export");
        assert_eq!(pl.items.len(), 2);
        assert!(matches!(&pl.items[0], ImportItem::NeedsSearch { title, artist, .. } if title == "Hello, World" && artist == "Artist A, Artist B"));
        assert!(matches!(&pl.items[1], ImportItem::Resolved(t) if t.id == "yt:dQw4w9WgXcQ"));
    }

    #[test]
    fn extracts_stored_and_deflated_zip_entries_safely() {
        let payload = b"hello metrolist song db payload";
        let z_stored = build_minimal_zip("song.db", payload, false);
        assert_eq!(extract_zip_entry(&z_stored, "song.db").as_deref(), Some(&payload[..]));

        let z_deflate = build_minimal_zip("nested/song.db", payload, true);
        assert_eq!(extract_zip_entry(&z_deflate, "song.db").as_deref(), Some(&payload[..]));

        let z_traversal = build_minimal_zip("../song.db", payload, false);
        assert_eq!(extract_zip_entry(&z_traversal, "song.db"), None);
    }

    #[test]
    fn parses_metrolist_sqlite_playlists_and_likes() {
        let tmp = std::env::temp_dir().join(format!("sonora_test_ml_{}.db", std::process::id()));
        let _ = std::fs::remove_file(&tmp);
        {
            let conn = Connection::open(&tmp).unwrap();
            conn.execute_batch(
                "CREATE TABLE song (id TEXT PRIMARY KEY, title TEXT, duration INTEGER, thumbnailUrl TEXT, liked INTEGER);
                 CREATE TABLE artist (id TEXT PRIMARY KEY, name TEXT);
                 CREATE TABLE song_artist_map (songId TEXT, artistId TEXT, position INTEGER);
                 CREATE TABLE playlist (id TEXT PRIMARY KEY, name TEXT);
                 CREATE TABLE playlist_song_map (playlistId TEXT, songId TEXT, position INTEGER);
                 INSERT INTO song VALUES ('abcDEF12345', 'Nina', 277, 'https://i.ytimg.com/vi/abcDEF12345/hqdefault.jpg', 1);
                 INSERT INTO song VALUES ('xyz12345678', 'Satu Bulan', 200, NULL, 0);
                 INSERT INTO artist VALUES ('a1', '.Feast');
                 INSERT INTO artist VALUES ('a2', 'Bernadya');
                 INSERT INTO song_artist_map VALUES ('abcDEF12345', 'a1', 0);
                 INSERT INTO song_artist_map VALUES ('xyz12345678', 'a2', 0);
                 INSERT INTO playlist VALUES ('p1', 'Favorit Indo');
                 INSERT INTO playlist_song_map VALUES ('p1', 'abcDEF12345', 0);
                 INSERT INTO playlist_song_map VALUES ('p1', 'xyz12345678', 1);",
            )
            .unwrap();
        }
        let pls = parse_metrolist_sqlite_file(&tmp).unwrap();
        let _ = std::fs::remove_file(&tmp);
        assert_eq!(pls.len(), 2);
        assert_eq!(pls[0].name, "Favorit Indo");
        assert_eq!(pls[0].items.len(), 2);
        assert_eq!(pls[1].name, "Liked (Metrolist)");
        assert!(pls[1].liked);

        let db = Database::open_in_memory().unwrap();
        let summary = apply_import_to_db(&db, &pls);
        assert_eq!(summary.playlists_created, 2);
        assert_eq!(summary.tracks_added, 3);
    }
}
