use crate::domain::models::{Track, TrackSource};
use sha2::{Digest, Sha256};
use std::path::Path;
use walkdir::WalkDir;

const ALLOWED_EXTS: &[&str] = &["mp3", "m4a", "flac", "wav", "ogg", "aac"];
const MIN_FILE_BYTES: u64 = 100 * 1024;

pub fn scan_folders(folders: &[String]) -> Vec<Track> {
    let mut tracks = Vec::new();
    for folder in folders {
        let root = Path::new(folder.trim());
        if !root.exists() || !root.is_dir() {
            continue;
        }
        for entry in WalkDir::new(root).follow_links(false).into_iter().flatten() {
            let path = entry.path();
            if !path.is_file() {
                continue;
            }
            let Some(ext) = path.extension().and_then(|e| e.to_str()) else {
                continue;
            };
            if !ALLOWED_EXTS.iter().any(|allowed| allowed.eq_ignore_ascii_case(ext)) {
                continue;
            }
            let Ok(meta) = entry.metadata() else {
                continue;
            };
            if meta.len() < MIN_FILE_BYTES {
                continue;
            }
            let canonical = path.canonicalize().unwrap_or_else(|_| path.to_path_buf());
            let path_str = canonical.to_string_lossy().to_string();
            let stem = path
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("Unknown")
                .trim();
            let (artist, title) = split_artist_title(stem);
            let digest = Sha256::digest(path_str.as_bytes());
            let id_hex: String = digest.iter().take(8).map(|b| format!("{b:02x}")).collect();
            tracks.push(Track {
                id: format!("local:{id_hex}"),
                source: TrackSource::Local,
                title,
                artist,
                album: path
                    .parent()
                    .and_then(|p| p.file_name())
                    .and_then(|n| n.to_str())
                    .map(String::from),
                duration_ms: 0,
                artwork_uri: None,
                local_path: Some(path_str),
                is_liked: false,
                liked_at: None,
            });
        }
    }
    tracks
}

fn split_artist_title(stem: &str) -> (String, String) {
    if let Some((a, t)) = stem.split_once(" - ") {
        let artist = a.trim();
        let title = t.trim();
        if !artist.is_empty() && !title.is_empty() {
            return (artist.to_string(), title.to_string());
        }
    }
    ("Local Audio".to_string(), stem.to_string())
}
