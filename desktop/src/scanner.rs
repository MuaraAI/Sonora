use crate::domain::models::{Track, TrackSource};
use lofty::file::{AudioFile, TaggedFileExt};
use lofty::read_from_path;
use lofty::tag::Accessor;
use sha2::{Digest, Sha256};
use std::path::Path;
use std::process::Command;
use walkdir::WalkDir;

pub const ALLOWED_EXTS: &[&str] = &["mp3", "m4a", "flac", "wav", "ogg", "aac"];
const MAX_EMBEDDED_ART_BYTES: usize = 2 * 1024 * 1024;
const MAX_SCAN_DEPTH: usize = 6;
const MAX_SCAN_FILES: usize = 5000;
const DEFAULT_NON_MUSIC_SEGMENTS: &[&str] = &[
    "whatsapp voice notes",
    "whatsapp audio",
    "notifications",
    "ringtones",
    "alarms",
    "call recordings",
    "voice recorder",
    ".thumbnails",
];

pub fn should_skip_path(path: &str, excluded_tokens: &[String]) -> bool {
    let norm = format!("/{}/", path.replace('\\', "/").to_ascii_lowercase().trim_matches('/'));
    if DEFAULT_NON_MUSIC_SEGMENTS
        .iter()
        .any(|seg| norm.contains(&format!("/{seg}/")))
    {
        return true;
    }
    excluded_tokens.iter().any(|tok| {
        let t = tok.trim().trim_matches('/').to_ascii_lowercase();
        !t.is_empty() && norm.contains(&format!("/{t}/"))
    })
}

pub fn scan_folders(
    folders: &[String],
    min_size_kb: u64,
    min_duration_sec: u64,
    excluded_folders: &[String],
) -> Vec<Track> {
    let min_bytes = min_size_kb.saturating_mul(1024);
    let min_dur_ms = min_duration_sec.saturating_mul(1000);
    let excluded_norm: Vec<String> = excluded_folders
        .iter()
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty())
        .collect();
    let artwork_dir = dirs::cache_dir()
        .unwrap_or_else(std::env::temp_dir)
        .join("sonora")
        .join("artworks");
    let _ = std::fs::create_dir_all(&artwork_dir);

    let mut tracks = Vec::new();
    for folder in folders {
        let root = Path::new(folder.trim());
        if !root.exists() || !root.is_dir() {
            continue;
        }
        for entry in WalkDir::new(root)
            .max_depth(MAX_SCAN_DEPTH)
            .follow_links(false)
            .into_iter()
            .flatten()
        {
            if tracks.len() >= MAX_SCAN_FILES {
                break;
            }
            let path = entry.path();
            if !path.is_file() {
                continue;
            }
            let Some(ext) = path.extension().and_then(|e| e.to_str()) else {
                continue;
            };
            if !ALLOWED_EXTS
                .iter()
                .any(|allowed| allowed.eq_ignore_ascii_case(ext))
            {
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
            if should_skip_path(&path_str, &excluded_norm) {
                continue;
            }
            let stem = path
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("Unknown")
                .trim();
            let (mut artist, mut title) = split_artist_title(stem);
            let mut album = path
                .parent()
                .and_then(|p| p.file_name())
                .and_then(|n| n.to_str())
                .map(String::from);
            let mut duration_ms = 0u64;
            let digest = Sha256::digest(path_str.as_bytes());
            let id_hex: String = digest.iter().take(8).map(|b| format!("{b:02x}")).collect();
            let mut artwork_uri: Option<String> = None;

            if let Ok(tagged) = read_from_path(&canonical) {
                duration_ms = tagged.properties().duration().as_millis() as u64;
                if let Some(tag) = tagged.primary_tag().or_else(|| tagged.first_tag()) {
                    if let Some(t) = tag.title().filter(|s| !s.trim().is_empty()) {
                        title = t.trim().to_string();
                    }
                    if let Some(a) = tag.artist().filter(|s| !s.trim().is_empty()) {
                        artist = a.trim().to_string();
                    }
                    if let Some(al) = tag.album().filter(|s| !s.trim().is_empty()) {
                        album = Some(al.trim().to_string());
                    }
                    if let Some(pic) = tag.pictures().first() {
                        let data = pic.data();
                        if !data.is_empty() && data.len() <= MAX_EMBEDDED_ART_BYTES {
                            let art_path = artwork_dir.join(format!("{id_hex}.img"));
                            if art_path.exists() || std::fs::write(&art_path, data).is_ok() {
                                artwork_uri = Some(format!("file://{}", art_path.to_string_lossy()));
                            }
                        }
                    }
                }
            }

            if min_dur_ms > 0 && duration_ms > 0 && duration_ms < min_dur_ms {
                continue;
            }

            tracks.push(Track {
                id: format!("local:{id_hex}"),
                source: TrackSource::Local,
                title,
                artist,
                album,
                duration_ms,
                artwork_uri,
                local_path: Some(path_str),
                is_liked: false,
                liked_at: None,
            });
        }
    }
    tracks
}

/// Opens a native OS image file picker (PNG/JPG/WebP) without extra C/GTK deps.
pub fn pick_image_native() -> Option<String> {
    #[cfg(target_os = "linux")]
    {
        if let Ok(out) = Command::new("zenity")
            .args([
                "--file-selection",
                "--title=Select image",
                "--file-filter=Images | *.png *.jpg *.jpeg *.webp",
            ])
            .output()
        {
            if out.status.success() {
                let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if !p.is_empty() {
                    return Some(p);
                }
            }
        }
        if let Ok(out) = Command::new("kdialog")
            .args(["--getopenfilename", ".", "*.png *.jpg *.jpeg *.webp"])
            .output()
        {
            if out.status.success() {
                let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if !p.is_empty() {
                    return Some(p);
                }
            }
        }
        None
    }
    #[cfg(target_os = "macos")]
    {
        let out = Command::new("osascript")
            .args([
                "-e",
                "POSIX path of (choose file of type {\"public.image\"} with prompt \"Select image\")",
            ])
            .output()
            .ok()?;
        if out.status.success() {
            let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return (!p.is_empty()).then_some(p);
        }
        None
    }
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        let script = "Add-Type -AssemblyName System.Windows.Forms; $d = New-Object System.Windows.Forms.OpenFileDialog; $d.Filter = 'Images|*.png;*.jpg;*.jpeg;*.webp'; if ($d.ShowDialog() -eq 'OK') { Write-Output $d.FileName }";
        let out = Command::new("powershell")
            .args(["-NoProfile", "-Command", script])
            .creation_flags(0x0800_0000)
            .output()
            .ok()?;
        if out.status.success() {
            let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return (!p.is_empty()).then_some(p);
        }
        None
    }
}

/// Opens a native OS file picker for playlist/backup imports (Metrolist, CSV, M3U).
pub fn pick_import_file_native() -> Option<String> {
    #[cfg(target_os = "linux")]
    {
        if let Ok(out) = Command::new("zenity")
            .args([
                "--file-selection",
                "--title=Import playlist or Metrolist backup",
                "--file-filter=Playlists & Backups | *.backup *.zip *.db *.csv *.m3u *.m3u8",
                "--file-filter=All files | *",
            ])
            .output()
        {
            if out.status.success() {
                let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if !p.is_empty() {
                    return Some(p);
                }
            }
        }
        if let Ok(out) = Command::new("kdialog")
            .args([
                "--getopenfilename",
                ".",
                "*.backup *.zip *.db *.csv *.m3u *.m3u8",
            ])
            .output()
        {
            if out.status.success() {
                let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if !p.is_empty() {
                    return Some(p);
                }
            }
        }
        None
    }
    #[cfg(target_os = "macos")]
    {
        let out = Command::new("osascript")
            .args([
                "-e",
                "POSIX path of (choose file with prompt \"Import playlist or Metrolist backup\")",
            ])
            .output()
            .ok()?;
        if out.status.success() {
            let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return (!p.is_empty()).then_some(p);
        }
        None
    }
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        let script = "Add-Type -AssemblyName System.Windows.Forms; $d = New-Object System.Windows.Forms.OpenFileDialog; $d.Filter = 'Playlists & Backups|*.backup;*.zip;*.db;*.csv;*.m3u;*.m3u8|All files|*.*'; if ($d.ShowDialog() -eq 'OK') { Write-Output $d.FileName }";
        let out = Command::new("powershell")
            .args(["-NoProfile", "-Command", script])
            .creation_flags(0x0800_0000)
            .output()
            .ok()?;
        if out.status.success() {
            let p = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return (!p.is_empty()).then_some(p);
        }
        None
    }
}

/// Center-crops any local image to a 512×512 PNG stored inside Sonora's managed folder.
pub fn save_square_image(src_path: &str, name: &str) -> Result<String, String> {
    let meta = std::fs::metadata(src_path).map_err(|e| format!("Image error: {e}"))?;
    if meta.len() > 12 * 1024 * 1024 {
        return Err("Image exceeds 12 MB limit".to_string());
    }
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(4096);
    limits.max_image_height = Some(4096);
    limits.max_alloc = Some(64 * 1024 * 1024);
    let mut reader = image::ImageReader::open(src_path)
        .map_err(|e| format!("Image error: {e}"))?
        .with_guessed_format()
        .map_err(|_| "Unsupported image format".to_string())?;
    reader.limits(limits);
    let decoded = reader
        .decode()
        .map_err(|_| "Unsupported or oversized image".to_string())?;
    let (w, h) = (decoded.width(), decoded.height());
    let side = w.min(h);
    let x = (w - side) / 2;
    let y = (h - side) / 2;
    let cropped = decoded.crop_imm(x, y, side, side).resize_exact(
        512,
        512,
        image::imageops::FilterType::CatmullRom,
    );
    let dir = dirs::data_local_dir()
        .unwrap_or_else(std::env::temp_dir)
        .join("sonora")
        .join("images");
    std::fs::create_dir_all(&dir).map_err(|e| format!("Dir error: {e}"))?;
    let safe: String = name
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .collect();
    let dest = dir.join(format!("{safe}.png"));
    let tmp = dir.join(format!("{safe}.{}.tmp", std::process::id()));
    cropped
        .save_with_format(&tmp, image::ImageFormat::Png)
        .map_err(|e| format!("Save image error: {e}"))?;
    std::fs::rename(&tmp, &dest).map_err(|e| format!("Save image error: {e}"))?;
    Ok(format!("file://{}", dest.to_string_lossy()))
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
        use std::os::windows::process::CommandExt;
        let script = "Add-Type -AssemblyName System.Windows.Forms; $d = New-Object System.Windows.Forms.FolderBrowserDialog; if ($d.ShowDialog() -eq 'OK') { Write-Output $d.SelectedPath }";
        let out = Command::new("powershell")
            .args(["-NoProfile", "-Command", script])
            .creation_flags(0x0800_0000)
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

#[cfg(test)]
mod tests {
    use super::should_skip_path;

    #[test]
    fn skips_default_and_exact_segment_excluded_folders() {
        let ex = vec!["podcasts".to_string()];
        assert!(should_skip_path("/home/user/Music/Ringtones/tone.mp3", &ex));
        assert!(should_skip_path("/home/user/WhatsApp Audio/msg.opus", &ex));
        assert!(should_skip_path("/home/user/Podcasts/ep1.mp3", &ex));
        // Exact segment match must NOT skip a song whose filename merely contains "ringtones" or "podcasts"
        assert!(!should_skip_path("/home/user/Music/Rock/podcasts_anthem.mp3", &ex));
        assert!(!should_skip_path("/home/user/Music/Pop/ringtones_remix.mp3", &ex));
    }
}
