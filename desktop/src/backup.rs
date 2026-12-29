use crate::db::Database;
use crate::domain::models::{Track, TrackSource};
use aes_gcm::aead::{Aead, KeyInit, Payload};
use aes_gcm::{Aes256Gcm, Nonce};
use hmac::Hmac;
use pbkdf2::pbkdf2;
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha2::Sha256;
use std::path::Path;

const MAGIC: &[u8; 4] = b"SNRA";
const VERSION_V1: u8 = 1;
const VERSION_V2: u8 = 2;
const SALT_LEN: usize = 16;
const IV_LEN: usize = 12;
const HEADER_LEN: usize = 4 + 1 + SALT_LEN + IV_LEN;
const ITERATIONS_V1: u32 = 100_000;
const ITERATIONS_V2: u32 = 210_000;
pub const MIN_PASSPHRASE_LEN: usize = 6;
const MAX_BACKUP_BYTES: u64 = 25 * 1024 * 1024;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BackupTrackDto {
    pub id: String,
    pub source: String,
    pub title: String,
    pub artist: String,
    #[serde(default)]
    pub album: Option<String>,
    #[serde(default)]
    pub duration_ms: i64,
    #[serde(default)]
    pub artwork_uri: Option<String>,
    #[serde(default)]
    pub local_uri: Option<String>,
    #[serde(default)]
    pub mime_type: Option<String>,
    #[serde(default)]
    pub added_at: i64,
    #[serde(default)]
    pub is_liked: bool,
    #[serde(default)]
    pub liked_at: Option<i64>,
    #[serde(default)]
    pub has_custom_metadata: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BackupPlaylistDto {
    pub id: i64,
    pub name: String,
    #[serde(default)]
    pub created_at: i64,
    #[serde(default)]
    pub updated_at: i64,
    #[serde(default)]
    pub track_ids: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BackupHistoryDto {
    pub track_id: String,
    #[serde(default)]
    pub played_at: i64,
    #[serde(default)]
    pub last_position_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BackupListeningEventDto {
    pub track_id: String,
    pub track_title: String,
    pub artist: String,
    pub source: String,
    pub started_at_epoch_ms: i64,
    pub listened_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SonoraBackupPayload {
    #[serde(default = "default_schema_v2")]
    pub schema_version: i32,
    pub exported_at_ms: i64,
    #[serde(default)]
    pub display_name: String,
    #[serde(default)]
    pub user_hash_id: String,
    #[serde(default)]
    pub user_number_id: String,
    #[serde(default)]
    pub timezone_id: String,
    #[serde(default)]
    pub theme_mode: String,
    #[serde(default)]
    pub app_language: String,
    #[serde(default = "default_true")]
    pub autoplay_enabled: bool,
    #[serde(default)]
    pub pinned_playlist_ids: Vec<i64>,
    #[serde(default)]
    pub search_history: Vec<String>,
    #[serde(default)]
    pub min_audio_duration_sec: u64,
    #[serde(default)]
    pub min_audio_size_kb: u64,
    #[serde(default)]
    pub tracks: Vec<BackupTrackDto>,
    #[serde(default)]
    pub playlists: Vec<BackupPlaylistDto>,
    #[serde(default)]
    pub history: Vec<BackupHistoryDto>,
    #[serde(default)]
    pub listening_events: Vec<BackupListeningEventDto>,
}

fn default_schema_v2() -> i32 {
    2
}
fn default_true() -> bool {
    true
}

pub fn encrypt_v2(plaintext: &[u8], passphrase: &str) -> Result<Vec<u8>, String> {
    if passphrase.trim().chars().count() < MIN_PASSPHRASE_LEN {
        return Err(format!(
            "Passphrase must be at least {MIN_PASSPHRASE_LEN} characters"
        ));
    }
    let mut salt = [0u8; SALT_LEN];
    let mut iv = [0u8; IV_LEN];
    rand::rng().fill_bytes(&mut salt);
    rand::rng().fill_bytes(&mut iv);

    let mut header = [0u8; HEADER_LEN];
    header[..4].copy_from_slice(MAGIC);
    header[4] = VERSION_V2;
    header[5..5 + SALT_LEN].copy_from_slice(&salt);
    header[5 + SALT_LEN..HEADER_LEN].copy_from_slice(&iv);

    let mut key = [0u8; 32];
    pbkdf2::<Hmac<Sha256>>(passphrase.as_bytes(), &salt, ITERATIONS_V2, &mut key)
        .map_err(|e| format!("KDF error: {e}"))?;
    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|e| format!("Cipher error: {e}"))?;
    key.fill(0);

    let ct = cipher
        .encrypt(
            Nonce::from_slice(&iv),
            Payload {
                msg: plaintext,
                aad: &header,
            },
        )
        .map_err(|_| "Encryption failed".to_string())?;

    let mut blob = Vec::with_capacity(HEADER_LEN + ct.len());
    blob.extend_from_slice(&header);
    blob.extend_from_slice(&ct);
    Ok(blob)
}

pub fn decrypt(blob: &[u8], passphrase: &str) -> Result<Vec<u8>, String> {
    if passphrase.trim().is_empty() {
        return Err("Passphrase must not be blank".to_string());
    }
    if blob.len() < HEADER_LEN + 16 {
        return Err("Invalid backup file".to_string());
    }
    if &blob[..4] != MAGIC {
        return Err("Not a Sonora backup file".to_string());
    }
    let version = blob[4];
    let iterations = match version {
        VERSION_V2 => ITERATIONS_V2,
        VERSION_V1 => ITERATIONS_V1,
        _ => return Err(format!("Unsupported backup version: {version}")),
    };
    let salt = &blob[5..5 + SALT_LEN];
    let iv = &blob[5 + SALT_LEN..HEADER_LEN];
    let ct = &blob[HEADER_LEN..];

    let mut key = [0u8; 32];
    pbkdf2::<Hmac<Sha256>>(passphrase.as_bytes(), salt, iterations, &mut key)
        .map_err(|e| format!("KDF error: {e}"))?;
    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|e| format!("Cipher error: {e}"))?;
    key.fill(0);

    let payload = if version == VERSION_V2 {
        Payload {
            msg: ct,
            aad: &blob[..HEADER_LEN],
        }
    } else {
        Payload { msg: ct, aad: &[] }
    };
    cipher
        .decrypt(Nonce::from_slice(iv), payload)
        .map_err(|_| "Wrong passphrase or corrupted backup".to_string())
}

pub fn export_to_file(db: &Database, path: &Path, passphrase: &str) -> Result<usize, String> {
    let prefs = db.load_prefs();
    let tracks = db.list_tracks(None, false).map_err(|e| e.to_string())?;
    let playlists = db.list_playlists().map_err(|e| e.to_string())?;
    let mut pl_dtos = Vec::with_capacity(playlists.len());
    for pl in playlists {
        let entries = db.list_playlist_entries(pl.id).unwrap_or_default();
        pl_dtos.push(BackupPlaylistDto {
            id: pl.id,
            name: pl.name,
            created_at: 0,
            updated_at: 0,
            track_ids: entries.into_iter().map(|e| e.track.id).collect(),
        });
    }
    let history_dtos: Vec<BackupHistoryDto> = db
        .list_history_raw()
        .into_iter()
        .map(|(track_id, played_at, last_position_ms)| BackupHistoryDto {
            track_id,
            played_at,
            last_position_ms,
        })
        .collect();
    let event_dtos: Vec<BackupListeningEventDto> = db
        .list_listening_events_raw()
        .into_iter()
        .map(|(track_id, track_title, artist, source, started_at_epoch_ms, listened_ms)| {
            BackupListeningEventDto {
                track_id,
                track_title,
                artist,
                source,
                started_at_epoch_ms,
                listened_ms,
            }
        })
        .collect();
    let payload = SonoraBackupPayload {
        schema_version: 2,
        exported_at_ms: chrono::Utc::now().timestamp_millis(),
        display_name: prefs.profile_name,
        user_hash_id: prefs.user_hash_id,
        user_number_id: prefs.user_number_id,
        timezone_id: prefs
            .timezone_offset_min
            .map(|m| format!("OFFSET:{m}"))
            .unwrap_or_else(|| "LOCAL".to_string()),
        theme_mode: match prefs.theme {
            crate::theme::AppTheme::Dark => "DARK",
            crate::theme::AppTheme::Amoled => "AMOLED",
            crate::theme::AppTheme::Light => "LIGHT",
        }
        .to_string(),
        app_language: prefs.language.code().to_string(),
        autoplay_enabled: prefs.autoplay_enabled,
        pinned_playlist_ids: prefs.pinned_playlist_ids,
        search_history: prefs.search_history,
        min_audio_duration_sec: prefs.min_duration_sec,
        min_audio_size_kb: prefs.min_size_kb,
        tracks: tracks
            .iter()
            .map(|t| BackupTrackDto {
                id: t.id.clone(),
                source: t.source.as_str().to_string(),
                title: t.title.clone(),
                artist: t.artist.clone(),
                album: t.album.clone(),
                duration_ms: t.duration_ms as i64,
                artwork_uri: t.artwork_uri.clone(),
                local_uri: t.local_path.clone(),
                mime_type: None,
                added_at: 0,
                is_liked: t.is_liked,
                liked_at: t.liked_at,
                has_custom_metadata: false,
            })
            .collect(),
        playlists: pl_dtos,
        history: history_dtos,
        listening_events: event_dtos,
    };

    let plain = serde_json::to_vec(&payload).map_err(|e| e.to_string())?;
    let encrypted = encrypt_v2(&plain, passphrase)?;
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let tmp = path.with_extension(format!("tmp.{}", std::process::id()));
    let mut opts = std::fs::OpenOptions::new();
    opts.write(true).create(true).truncate(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opts.mode(0o600);
    }
    {
        use std::io::Write;
        let mut f = opts.open(&tmp).map_err(|e| format!("Write failed: {e}"))?;
        f.write_all(&encrypted)
            .map_err(|e| format!("Write failed: {e}"))?;
        let _ = f.sync_all();
    }
    if let Err(e) = std::fs::rename(&tmp, path) {
        let _ = std::fs::remove_file(&tmp);
        return Err(format!("Write failed: {e}"));
    }
    Ok(tracks.len())
}

pub fn import_from_file(db: &Database, path: &Path, passphrase: &str) -> Result<usize, String> {
    let meta = std::fs::metadata(path).map_err(|e| format!("File error: {e}"))?;
    if meta.len() > MAX_BACKUP_BYTES {
        return Err("Backup file exceeds 25 MB limit".to_string());
    }
    let blob = std::fs::read(path).map_err(|e| format!("Read failed: {e}"))?;
    let plain = decrypt(&blob, passphrase)?;
    let payload: SonoraBackupPayload =
        serde_json::from_slice(&plain).map_err(|_| "Invalid backup payload".to_string())?;

    if payload.user_hash_id.len() == 14
        && payload.user_hash_id.starts_with("SNR-")
        && payload.user_hash_id[4..].bytes().all(|b| b.is_ascii_hexdigit())
    {
        let _ = db.set_pref("user_hash_id", &payload.user_hash_id);
    }
    if payload.user_number_id.len() == 10
        && payload.user_number_id.bytes().all(|b| b.is_ascii_digit())
    {
        let _ = db.set_pref("user_number_id", &payload.user_number_id);
    }
    let clean_name: String = payload.display_name.trim().chars().take(40).collect();
    if !clean_name.is_empty() {
        let _ = db.set_pref("profile_name", &clean_name);
    }
    if let Some(rest) = payload.timezone_id.strip_prefix("OFFSET:") {
        if let Ok(m) = rest.parse::<i32>() {
            if (-840..=840).contains(&m) {
                let _ = db.set_pref("timezone_offset_min", &m.to_string());
            }
        }
    }
    match payload.theme_mode.to_ascii_uppercase().as_str() {
        "DARK" => { let _ = db.set_pref("theme", "Dark"); }
        "AMOLED" => { let _ = db.set_pref("theme", "Amoled"); }
        "LIGHT" => { let _ = db.set_pref("theme", "Light"); }
        _ => {}
    }
    match payload.app_language.to_ascii_uppercase().as_str() {
        "EN" => { let _ = db.set_pref("language", "En"); }
        "ID" => { let _ = db.set_pref("language", "Id"); }
        _ => {}
    }
    let _ = db.set_pref(
        "autoplay_enabled",
        if payload.autoplay_enabled { "1" } else { "0" },
    );
    if !payload.search_history.is_empty() {
        let mut merged = db.load_prefs().search_history;
        for h in &payload.search_history {
            if !h.trim().is_empty() && !merged.iter().any(|x| x.eq_ignore_ascii_case(h)) {
                merged.push(h.trim().to_string());
            }
        }
        merged.truncate(10);
        let _ = db.save_search_history(&merged);
    }
    if payload.min_audio_duration_sec > 0 {
        let _ = db.set_pref("min_duration_sec", &payload.min_audio_duration_sec.to_string());
    }
    if payload.min_audio_size_kb > 0 {
        let _ = db.set_pref("min_size_kb", &payload.min_audio_size_kb.to_string());
    }

    let sanitize_art = |opt: &Option<String>| -> Option<String> {
        opt.as_deref()
            .filter(|u| {
                crate::remote::youtube::is_allowed_artwork_url(u)
                    || crate::audio::cache::is_managed_artwork_file(u)
            })
            .map(String::from)
    };
    let sanitize_local = |opt: &Option<String>| -> Option<String> {
        opt.as_deref()
            .filter(|p| {
                let path = Path::new(p);
                let ok_ext = path
                    .extension()
                    .and_then(|e| e.to_str())
                    .is_some_and(|e| crate::scanner::ALLOWED_EXTS.iter().any(|a| a.eq_ignore_ascii_case(e)));
                ok_ext && path.is_file()
            })
            .map(String::from)
    };
    let mut track_map = std::collections::HashMap::new();
    for dto in &payload.tracks {
        let existing_liked = db
            .get_track_by_id(&dto.id)
            .map(|t| t.is_liked)
            .unwrap_or(false);
        let track = Track {
            id: dto.id.clone(),
            source: TrackSource::from_db(&dto.source),
            title: dto.title.clone(),
            artist: dto.artist.clone(),
            album: dto.album.clone(),
            duration_ms: dto.duration_ms.max(0) as u64,
            artwork_uri: sanitize_art(&dto.artwork_uri),
            local_path: sanitize_local(&dto.local_uri),
            is_liked: dto.is_liked || existing_liked,
            liked_at: dto.liked_at,
        };
        let _ = db.upsert_track(&track);
        if track.is_liked {
            let _ = db.set_liked(&track.id, true, dto.liked_at);
        }
        track_map.insert(track.id.clone(), track);
    }
    for pl in &payload.playlists {
        let pid = db
            .find_playlist_by_name_ci(&pl.name)
            .or_else(|| db.create_playlist(&pl.name).ok());
        if let Some(pid) = pid {
            for tid in &pl.track_ids {
                if let Some(track) = track_map.get(tid) {
                    let _ = db.add_track_to_playlist(pid, track);
                }
            }
        }
    }
    for h in &payload.history {
        if track_map.contains_key(&h.track_id) {
            let _ = db.upsert_history_raw(&h.track_id, h.played_at, h.last_position_ms);
        }
    }
    for ev in &payload.listening_events {
        if ev.listened_ms <= 0 {
            continue;
        }
        if db.has_listening_event(&ev.track_id, ev.started_at_epoch_ms, ev.listened_ms) {
            continue;
        }
        let src = if ev.source.eq_ignore_ascii_case("LOCAL") {
            "LOCAL"
        } else {
            "YOUTUBE"
        };
        let _ = db.insert_raw_listening_event(
            &ev.track_id,
            &ev.track_title,
            &ev.artist,
            src,
            ev.started_at_epoch_ms,
            ev.listened_ms,
        );
    }
    Ok(payload.tracks.len())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn v2_roundtrip_and_tamper_detection() {
        let data = b"{\"schemaVersion\":2,\"tracks\":[]}";
        let mut blob = encrypt_v2(data, "strong-pass").unwrap();
        assert_eq!(&blob[..4], b"SNRA");
        assert_eq!(blob[4], 2);

        let dec = decrypt(&blob, "strong-pass").unwrap();
        assert_eq!(dec, data);
        assert!(decrypt(&blob, "wrong-pass").is_err());

        // Flip header byte (AAD bound in v2!)
        blob[6] ^= 0xFF;
        assert!(decrypt(&blob, "strong-pass").is_err());
    }

    #[test]
    fn export_and_import_deduplicates_playlists_and_events() {
        let db = Database::open_in_memory().unwrap();
        let t = Track {
            id: "yt:bak1".into(),
            source: TrackSource::YouTube,
            title: "Track One".into(),
            artist: "Artist".into(),
            album: None,
            duration_ms: 120_000,
            artwork_uri: Some("https://i.ytimg.com/vi/bak1/sddefault.jpg".into()),
            local_path: None,
            is_liked: true,
            liked_at: Some(1000),
        };
        db.upsert_track(&t).unwrap();
        let _ = db.set_liked(&t.id, true, Some(1000));
        let pid = db.create_playlist("Favorites").unwrap();
        let _ = db.add_track_to_playlist(pid, &t);
        db.record_play(&t, 45_000).unwrap();

        let tmp = std::env::temp_dir().join("sonora_backup_dedupe_test.sonora");
        export_to_file(&db, &tmp, "secret123").unwrap();
        import_from_file(&db, &tmp, "secret123").unwrap();
        import_from_file(&db, &tmp, "secret123").unwrap();
        let _ = std::fs::remove_file(&tmp);

        assert_eq!(db.list_playlists().unwrap().len(), 1);
        assert_eq!(db.list_listening_events_raw().len(), 1);
        assert!(db.get_track_by_id("yt:bak1").unwrap().is_liked);
    }
}
