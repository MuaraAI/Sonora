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
    let resp = client
        .get(url)
        .header("User-Agent", user_agent)
        .send()
        .await
        .map_err(|e| format!("Network error: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status().as_u16()));
    }

    let mut file = tokio::fs::File::create(&part_path)
        .await
        .map_err(|e| format!("Write error: {e}"))?;
    let mut total: u64 = 0;
    let mut stream = resp.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let data = chunk.map_err(|e| format!("Stream interrupted: {e}"))?;
        total += data.len() as u64;
        if total > MAX_SINGLE_FILE_BYTES {
            let _ = tokio::fs::remove_file(&part_path).await;
            return Err("Stream exceeds size limit".to_string());
        }
        file.write_all(&data)
            .await
            .map_err(|e| format!("Write error: {e}"))?;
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
