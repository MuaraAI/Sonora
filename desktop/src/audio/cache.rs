use crate::domain::artwork::{crop_letterbox_4x3_rgba, is_letterbox_candidate_ytimg_url};
use futures_util::StreamExt;
use sha2::{Digest, Sha256};
use std::path::{Path, PathBuf};
use tokio::io::AsyncWriteExt;

const MAX_CACHE_BYTES: u64 = 256 * 1024 * 1024;
const MAX_SINGLE_FILE_BYTES: u64 = 120 * 1024 * 1024;

pub fn cache_root() -> PathBuf {
    dirs::cache_dir()
        .unwrap_or_else(std::env::temp_dir)
        .join("sonora")
}

pub fn stream_cache_dir() -> PathBuf {
    cache_root().join("stream_cache")
}

pub fn image_cache_dir() -> PathBuf {
    cache_root().join("image_cache")
}

pub fn stream_cache_size_bytes() -> u64 {
    let dir = stream_cache_dir();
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

pub fn clear_stream_cache() {
    let _ = std::fs::remove_dir_all(stream_cache_dir());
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
    let safe_ext = if ext.eq_ignore_ascii_case("webm") || ext.eq_ignore_ascii_case("ogg") {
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
    evict_lru_if_needed(&dir);
    Ok(final_path)
}

fn evict_lru_if_needed(dir: &Path) {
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
    if total <= MAX_CACHE_BYTES {
        return;
    }
    files.sort_by_key(|(_, _, modified)| *modified);
    for (path, len, _) in files {
        if total <= MAX_CACHE_BYTES {
            break;
        }
        if std::fs::remove_file(path).is_ok() {
            total = total.saturating_sub(len);
        }
    }
}

/// Fetches a cover image, crops 4:3 YouTube letterbox bars to 16:9,
/// and returns RGBA pixels ready for `iced::widget::image::Handle::from_rgba`.
pub async fn fetch_artwork_rgba(
    client: &reqwest::Client,
    url: &str,
) -> Option<(u32, u32, Vec<u8>)> {
    if !url.starts_with("https://") {
        return None;
    }
    let dir = image_cache_dir();
    let _ = std::fs::create_dir_all(&dir);
    let cached = dir.join(format!("{}.img", cache_key(url)));
    let bytes = if let Ok(existing) = std::fs::read(&cached) {
        existing
    } else {
        let resp = client.get(url).send().await.ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let body = resp.bytes().await.ok()?.to_vec();
        if body.len() > 8 * 1024 * 1024 {
            return None;
        }
        let _ = std::fs::write(&cached, &body);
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
