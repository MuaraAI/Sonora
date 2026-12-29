use crate::domain::artwork::{crop_letterbox_4x3_rgba, is_letterbox_candidate_ytimg_url};
use futures_util::StreamExt;
use sha2::{Digest, Sha256};
use std::path::{Path, PathBuf};
use tokio::io::AsyncWriteExt;

const MAX_CACHE_BYTES: u64 = 256 * 1024 * 1024;
const MAX_IMAGE_CACHE_BYTES: u64 = 64 * 1024 * 1024;
const MAX_IMAGE_BYTES: usize = 8 * 1024 * 1024;
const MAX_PLAYLIST_BYTES: usize = 1024 * 1024;
const MAX_SINGLE_FILE_BYTES: u64 = 120 * 1024 * 1024;

pub fn cache_root() -> PathBuf {
    dirs::cache_dir()
        .unwrap_or_else(std::env::temp_dir)
        .join("sonora")
}

pub fn stream_cache_dir() -> PathBuf {
    cache_root().join("stream_cache")
}

pub fn downloads_dir() -> PathBuf {
    dirs::data_local_dir()
        .unwrap_or_else(std::env::temp_dir)
        .join("sonora")
        .join("downloads")
}

pub fn downloads_size_bytes() -> u64 {
    let dir = downloads_dir();
    let Ok(entries) = std::fs::read_dir(dir) else {
        return 0;
    };
    entries
        .flatten()
        .filter_map(|e| e.metadata().ok())
        .filter(|m| m.is_file())
        .map(|m| m.len())
        .sum()
}

pub fn clear_all_downloads() {
    let _ = std::fs::remove_dir_all(downloads_dir());
}

pub fn save_offline_copy(src: &Path, track_id: &str) -> Result<PathBuf, String> {
    let dir = downloads_dir();
    std::fs::create_dir_all(&dir).map_err(|e| format!("Downloads dir error: {e}"))?;
    let ext = src.extension().and_then(|e| e.to_str()).unwrap_or("m4a");
    let dest = dir.join(format!("{}.{ext}", cache_key(track_id)));
    std::fs::copy(src, &dest).map_err(|e| format!("Copy error: {e}"))?;
    Ok(dest)
}

pub fn image_cache_dir() -> PathBuf {
    cache_root().join("image_cache")
}

pub fn is_managed_artwork_file(url: &str) -> bool {
    let Some(raw_path) = url.strip_prefix("file://") else {
        return false;
    };
    let Ok(canon) = Path::new(raw_path).canonicalize() else {
        return false;
    };
    let artworks_dir = cache_root().join("artworks").canonicalize().ok();
    let images_dir = dirs::data_local_dir()
        .unwrap_or_else(std::env::temp_dir)
        .join("sonora")
        .join("images")
        .canonicalize()
        .ok();
    artworks_dir.as_ref().is_some_and(|d| canon.starts_with(d))
        || images_dir.as_ref().is_some_and(|d| canon.starts_with(d))
}

pub fn stream_cache_size_bytes() -> u64 {
    let dir = stream_cache_dir();
    let Ok(entries) = std::fs::read_dir(dir) else {
        return 0;
    };
    entries
        .flatten()
        .filter(|e| e.path().extension().and_then(|x| x.to_str()) != Some("part"))
        .filter_map(|e| e.metadata().ok())
        .filter(|m| m.is_file())
        .map(|m| m.len())
        .sum()
}

pub fn cleanup_stale_part_files() {
    let dir = stream_cache_dir();
    let Ok(entries) = std::fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let path = entry.path();
        if path.extension().and_then(|x| x.to_str()) == Some("part") {
            let _ = std::fs::remove_file(path);
        }
    }
}

pub fn clear_stream_cache() {
    let _ = std::fs::remove_dir_all(stream_cache_dir());
    let _ = std::fs::remove_dir_all(image_cache_dir());
}

fn cache_key(raw: &str) -> String {
    let digest = Sha256::digest(raw.as_bytes());
    digest.iter().take(12).map(|b| format!("{b:02x}")).collect()
}

pub async fn download_stream_cached(
    client: &reqwest::Client,
    cache_id: &str,
    url: &str,
    user_agent: &str,
    ext: &str,
) -> Result<PathBuf, String> {
    let dir = stream_cache_dir();
    std::fs::create_dir_all(&dir).map_err(|e| format!("Cache dir error: {e}"))?;
    let safe_ext = if ext.eq_ignore_ascii_case("webm") {
        "webm"
    } else if ext.eq_ignore_ascii_case("ogg") {
        "ogg"
    } else {
        "m4a"
    };
    let final_path = dir.join(format!("{}.{safe_ext}", cache_key(cache_id)));
    if final_path.exists() {
        let len = std::fs::metadata(&final_path).map(|m| m.len()).unwrap_or(0);
        if len > 16 * 1024 {
            return Ok(final_path);
        }
    }

    let part_path = dir.join(format!("{}.part", cache_key(cache_id)));
    let _ = tokio::fs::remove_file(&part_path).await;
    let mut file = tokio::fs::File::create(&part_path)
        .await
        .map_err(|e| format!("Write error: {e}"))?;

    // Download in 512 KiB HTTP byte-range chunks (matches ExoPlayer/browser behavior
    // and avoids single-GET timeouts or mid-body drops).
    const CHUNK_BYTES: u64 = 512 * 1024;
    let mut offset: u64 = 0;
    let mut total_expected: Option<u64> = None;

    loop {
        if offset >= MAX_SINGLE_FILE_BYTES {
            drop(file);
            let _ = tokio::fs::remove_file(&part_path).await;
            return Err("Stream exceeds size limit".to_string());
        }
        let end = match total_expected {
            Some(tot) => (offset + CHUNK_BYTES - 1).min(tot.saturating_sub(1)),
            None => offset + CHUNK_BYTES - 1,
        };
        let range_hdr = format!("bytes={offset}-{end}");
        let mut resp_opt = None;
        let mut last_err = String::new();
        for attempt in 0..3u32 {
            match client
                .get(url)
                .header("User-Agent", user_agent)
                .header("Range", &range_hdr)
                .send()
                .await
            {
                Ok(r) if r.status().is_success() || r.status().as_u16() == 206 => {
                    resp_opt = Some(r);
                    break;
                }
                Ok(r) => {
                    let code = r.status().as_u16();
                    last_err = format!("HTTP {code}");
                    if code == 403 || code == 404 || code == 410 {
                        break;
                    }
                }
                Err(e) => {
                    last_err = format!("Network error: {e}");
                }
            }
            tokio::time::sleep(std::time::Duration::from_millis(250 * (attempt + 1) as u64)).await;
        }
        let resp = match resp_opt {
            Some(r) => r,
            None => {
                drop(file);
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err(last_err);
            }
        };

        let status = resp.status().as_u16();
        if total_expected.is_none() {
            if let Some(cr) = resp.headers().get("content-range").and_then(|v| v.to_str().ok()) {
                if let Some((_, tot_str)) = cr.rsplit_once('/') {
                    if let Ok(tot) = tot_str.trim().parse::<u64>() {
                        total_expected = Some(tot);
                    }
                }
            } else if status == 200 {
                total_expected = resp.content_length();
            }
        }

        let mut chunk_bytes_read: u64 = 0;
        let mut stream = resp.bytes_stream();
        while let Some(chunk) = stream.next().await {
            let data = match chunk {
                Ok(d) => d,
                Err(e) => {
                    drop(file);
                    let _ = tokio::fs::remove_file(&part_path).await;
                    return Err(format!("Stream interrupted: {e}"));
                }
            };
            chunk_bytes_read += data.len() as u64;
            if offset + chunk_bytes_read > MAX_SINGLE_FILE_BYTES {
                drop(file);
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err("Stream exceeds size limit".to_string());
            }
            file.write_all(&data)
                .await
                .map_err(|e| format!("Write error: {e}"))?;
        }

        offset += chunk_bytes_read;
        if status == 200 || chunk_bytes_read == 0 {
            break;
        }
        if let Some(tot) = total_expected {
            if offset >= tot {
                break;
            }
        } else if chunk_bytes_read < CHUNK_BYTES {
            break;
        }
    }

    if offset < 16 * 1024 {
        drop(file);
        let _ = tokio::fs::remove_file(&part_path).await;
        return Err("Empty audio stream".to_string());
    }

    file.flush()
        .await
        .map_err(|e| format!("Flush error: {e}"))?;
    drop(file);

    std::fs::rename(&part_path, &final_path).map_err(|e| format!("Rename error: {e}"))?;
    evict_lru_if_needed(&dir, MAX_CACHE_BYTES);
    Ok(final_path)
}

pub fn pick_m3u8_media_playlist(master: &str) -> Option<String> {
    let mut best_url: Option<String> = None;
    let mut best_bw: u64 = 0;
    let mut next_is_media = false;
    let mut next_bw: u64 = 0;
    for raw_line in master.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            continue;
        }
        if line.starts_with("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO") {
            if let Some(uri_part) = line.split("URI=\"").nth(1) {
                if let Some(uri) = uri_part.split('"').next() {
                    if crate::remote::youtube::is_allowed_stream_url(uri) {
                        return Some(uri.to_string());
                    }
                }
            }
        }
        if line.starts_with("#EXT-X-STREAM-INF:") {
            next_is_media = true;
            next_bw = line
                .split("BANDWIDTH=")
                .nth(1)
                .and_then(|s| s.split(',').next())
                .and_then(|n| n.trim().parse::<u64>().ok())
                .unwrap_or(0);
            continue;
        }
        if next_is_media && !line.starts_with('#') {
            next_is_media = false;
            if crate::remote::youtube::is_allowed_stream_url(line)
                && (best_url.is_none() || (next_bw > 0 && next_bw < best_bw) || best_bw == 0)
            {
                best_bw = next_bw;
                best_url = Some(line.to_string());
            }
        }
    }
    best_url
}

pub fn parse_m3u8_segments(playlist: &str) -> Vec<String> {
    let mut out = Vec::new();
    for raw in playlist.lines() {
        let line = raw.trim();
        if line.starts_with("#EXT-X-MAP:") {
            if let Some(uri_part) = line.split("URI=\"").nth(1) {
                if let Some(uri) = uri_part.split('"').next() {
                    if crate::remote::youtube::is_allowed_stream_url(uri) {
                        out.push(uri.to_string());
                    }
                }
            }
            continue;
        }
        if !line.is_empty() && !line.starts_with('#') && crate::remote::youtube::is_allowed_stream_url(line) {
            out.push(line.to_string());
        }
    }
    out
}

pub async fn download_hls_cached(
    client: &reqwest::Client,
    cache_id: &str,
    hls_url: &str,
    user_agent: &str,
) -> Result<PathBuf, String> {
    let dir = stream_cache_dir();
    std::fs::create_dir_all(&dir).map_err(|e| format!("Cache dir error: {e}"))?;
    let final_path = dir.join(format!("{}.m4a", cache_key(&format!("{cache_id}|hls"))));
    if final_path.exists() {
        let len = std::fs::metadata(&final_path).map(|m| m.len()).unwrap_or(0);
        if len > 16 * 1024 {
            return Ok(final_path);
        }
    }

    if !crate::remote::youtube::is_allowed_stream_url(hls_url) {
        return Err("Disallowed HLS URL".to_string());
    }
    let master_resp = client
        .get(hls_url)
        .header("User-Agent", user_agent)
        .send()
        .await
        .map_err(|e| format!("HLS network error: {e}"))?;
    let master = read_text_capped(master_resp, MAX_PLAYLIST_BYTES).await?;

    let media_text = if let Some(media_url) = pick_m3u8_media_playlist(&master) {
        let resp = client
            .get(&media_url)
            .header("User-Agent", user_agent)
            .send()
            .await
            .map_err(|e| format!("HLS playlist error: {e}"))?;
        read_text_capped(resp, MAX_PLAYLIST_BYTES).await?
    } else {
        master
    };

    let segments = parse_m3u8_segments(&media_text);
    if segments.is_empty() {
        return Err("Empty HLS playlist".to_string());
    }

    let part_path = dir.join(format!("{}.hls.part", cache_key(cache_id)));
    let _ = tokio::fs::remove_file(&part_path).await;
    let mut file = tokio::fs::File::create(&part_path)
        .await
        .map_err(|e| format!("Write error: {e}"))?;
    let mut total: u64 = 0;

    for seg_url in segments.into_iter().take(400) {
        let resp = match client
            .get(&seg_url)
            .header("User-Agent", user_agent)
            .send()
            .await
        {
            Ok(r) if r.status().is_success() => r,
            Ok(r) => {
                drop(file);
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err(format!("HLS segment HTTP {}", r.status().as_u16()));
            }
            Err(e) => {
                drop(file);
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err(format!("HLS segment error: {e}"));
            }
        };
        let mut stream = resp.bytes_stream();
        while let Some(chunk) = stream.next().await {
            let data = match chunk {
                Ok(d) => d,
                Err(e) => {
                    drop(file);
                    let _ = tokio::fs::remove_file(&part_path).await;
                    return Err(format!("HLS segment read error: {e}"));
                }
            };
            total += data.len() as u64;
            if total > MAX_SINGLE_FILE_BYTES {
                drop(file);
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err("HLS stream exceeds size limit".to_string());
            }
            file.write_all(&data)
                .await
                .map_err(|e| format!("Write error: {e}"))?;
        }
    }
    file.flush()
        .await
        .map_err(|e| format!("Flush error: {e}"))?;
    drop(file);
    std::fs::rename(&part_path, &final_path).map_err(|e| format!("Rename error: {e}"))?;
    evict_lru_if_needed(&dir, MAX_CACHE_BYTES);
    Ok(final_path)
}

fn evict_lru_if_needed(dir: &Path, limit_bytes: u64) {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return;
    };
    let mut files: Vec<(PathBuf, u64, std::time::SystemTime)> = entries
        .flatten()
        .filter_map(|e| {
            let meta = e.metadata().ok()?;
            if !meta.is_file() {
                return None;
            }
            let modified = meta.modified().unwrap_or(std::time::UNIX_EPOCH);
            Some((e.path(), meta.len(), modified))
        })
        .collect();
    let mut total: u64 = files.iter().map(|(_, len, _)| *len).sum();
    if total <= limit_bytes {
        return;
    }
    files.sort_by_key(|(_, _, modified)| *modified);
    for (path, len, _) in files {
        if total <= limit_bytes {
            break;
        }
        if std::fs::remove_file(path).is_ok() {
            total = total.saturating_sub(len);
        }
    }
}

async fn read_text_capped(resp: reqwest::Response, max_bytes: usize) -> Result<String, String> {
    let mut buf = Vec::new();
    let mut stream = resp.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let data = chunk.map_err(|e| format!("Read error: {e}"))?;
        if buf.len() + data.len() > max_bytes {
            return Err("Playlist exceeds size limit".to_string());
        }
        buf.extend_from_slice(&data);
    }
    String::from_utf8(buf).map_err(|_| "Invalid UTF-8 playlist".to_string())
}

/// Fetches a cover image (restricted strictly to Sonora managed `file://` dirs
/// or allowlisted HTTPS YouTube/Google image hosts), crops 4:3 YouTube letterbox
/// bars to 16:9, and returns RGBA pixels.
pub async fn fetch_artwork_rgba(
    client: &reqwest::Client,
    url: &str,
) -> Option<(u32, u32, Vec<u8>)> {
    if let Some(raw_path) = url.strip_prefix("file://") {
        if !is_managed_artwork_file(url) {
            return None;
        }
        let p = Path::new(raw_path);
        let meta = std::fs::metadata(p).ok()?;
        if !meta.is_file() || meta.len() > MAX_IMAGE_BYTES as u64 {
            return None;
        }
        let bytes = std::fs::read(p).ok()?;
        let decoded = image::load_from_memory(&bytes).ok()?;
        let rgba = decoded.to_rgba8();
        let (w, h) = rgba.dimensions();
        return Some((w, h, rgba.into_raw()));
    }
    if !crate::remote::youtube::is_allowed_artwork_url(url) {
        return None;
    }
    let dir = image_cache_dir();
    let _ = std::fs::create_dir_all(&dir);
    let cached = dir.join(format!("{}.img", cache_key(url)));
    let bytes = if let Ok(meta) = std::fs::metadata(&cached) {
        if meta.is_file() && meta.len() <= MAX_IMAGE_BYTES as u64 {
            std::fs::read(&cached).ok()?
        } else {
            return None;
        }
    } else {
        let resp = client.get(url).send().await.ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let mut body = Vec::new();
        let mut stream = resp.bytes_stream();
        while let Some(chunk) = stream.next().await {
            let data = chunk.ok()?;
            if body.len() + data.len() > MAX_IMAGE_BYTES {
                return None;
            }
            body.extend_from_slice(&data);
        }
        let _ = std::fs::write(&cached, &body);
        evict_lru_if_needed(&dir, MAX_IMAGE_CACHE_BYTES);
        body
    };

    let decoded = image::load_from_memory(&bytes).ok()?;
    let mut rgba = decoded.to_rgba8();
    if is_letterbox_candidate_ytimg_url(url) {
        rgba = crop_letterbox_4x3_rgba(rgba);
    }
    let (w, h) = rgba.dimensions();
    Some((w, h, rgba.into_raw()))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_m3u8_master_and_segments_with_host_allowlist() {
        let master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=128000\nhttps://manifest.googlevideo.com/api/manifest/hls_playlist/audio.m3u8\n";
        assert_eq!(
            pick_m3u8_media_playlist(master).as_deref(),
            Some("https://manifest.googlevideo.com/api/manifest/hls_playlist/audio.m3u8")
        );
        let media = "#EXTM3U\n#EXT-X-MAP:URI=\"https://rr1.googlevideo.com/init.mp4\"\n#EXTINF:5.0,\nhttps://rr1.googlevideo.com/seg1\n#EXTINF:5.0,\nhttps://evil.example.com/seg2\n";
        let segs = parse_m3u8_segments(media);
        assert_eq!(
            segs,
            vec![
                "https://rr1.googlevideo.com/init.mp4",
                "https://rr1.googlevideo.com/seg1"
            ]
        );
    }
}
