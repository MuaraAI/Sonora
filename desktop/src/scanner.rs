use crate::domain::models::{Track, TrackSource};
use sha2::{Digest, Sha256};
use std::path::Path;
use std::process::Command;
use walkdir::WalkDir;

const ALLOWED_EXTS: &[&str] = &["mp3", "m4a", "flac", "wav", "ogg", "aac"];

pub fn scan_folders(folders: &[String], min_size_kb: u64, excluded_folders: &[String]) -> Vec<Track> {
    let min_bytes = min_size_kb.saturating_mul(1024);
    let excluded_norm: Vec<String> = excluded_folders
        .iter()
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty())
        .collect();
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
            if meta.len() < min_bytes {
                continue;
            }
            let canonical = path.canonicalize().unwrap_or_else(|_| path.to_path_buf());
            let path_str = canonical.to_string_lossy().to_string();
            let path_lower = path_str.to_ascii_lowercase();
            if excluded_norm.iter().any(|ex| path_lower.contains(ex)) {
                continue;
            }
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

/// Opens a native OS folder picker without extra C/GTK build dependencies.
pub fn pick_folder_native() -> Option<String> {
    #[cfg(target_os = "linux")]
    {
        if let Ok(out) = Command::new("zenity")
            .args(["--file-selection", "--directory", "--title=Select music folder"])
            .output()
        {
            if out.status.success() {
                let path = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if !path.is_empty() {
                    return Some(path);
                }
            }
        }
        if let Ok(out) = Command::new("kdialog")
            .args(["--getexistingdirectory", "."])
            .output()
        {
            if out.status.success() {
                let path = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if !path.is_empty() {
                    return Some(path);
                }
            }
        }
        None
    }
    #[cfg(target_os = "macos")]
    {
        let out = Command::new("osascript")
            .args(["-e", "POSIX path of (choose folder with prompt \"Select music folder\")"])
            .output()
            .ok()?;
        if out.status.success() {
            let path = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return (!path.is_empty()).then_some(path);
        }
        None
    }
    #[cfg(target_os = "windows")]
    {
        let script = "Add-Type -AssemblyName System.Windows.Forms; $d = New-Object System.Windows.Forms.FolderBrowserDialog; if ($d.ShowDialog() -eq 'OK') { Write-Output $d.SelectedPath }";
        let out = Command::new("powershell")
            .args(["-NoProfile", "-Command", script])
            .output()
            .ok()?;
        if out.status.success() {
            let path = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return (!path.is_empty()).then_some(path);
        }
        None
    }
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
