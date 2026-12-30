use crate::audio::eq::EqSettings;
use crate::domain::models::{
    AudioQuality, ListeningStat, Playlist, PlaylistEntry, StatsPeriod, Track, TrackSource,
};
use crate::theme::{AppTheme, Language};
use chrono::{Datelike, Local, TimeZone};
use rand::RngCore;
use rusqlite::{params, Connection, OptionalExtension};
use sha2::{Digest, Sha256};
use std::path::{Path, PathBuf};

#[derive(Debug, Clone)]
pub struct AppPrefs {
    pub theme: AppTheme,
    pub language: Language,
    pub audio_quality: AudioQuality,
    pub volume: f32,
    pub user_hash_id: String,
    pub user_number_id: String,
    pub profile_name: String,
    pub autoplay_enabled: bool,
    pub offline_mode: bool,
    pub local_folders: Vec<String>,
    pub min_size_kb: u64,
    pub min_duration_sec: u64,
    pub excluded_folders: Vec<String>,
    pub profile_avatar_uri: Option<String>,
    pub eq: EqSettings,
    pub search_history: Vec<String>,
    pub pinned_playlist_ids: Vec<i64>,
    pub data_usage_bytes: u64,
    pub timezone_offset_min: Option<i32>,
    pub discord_rpc_enabled: bool,
    pub last_seen_version: String,
    pub sidebar_width: f32,
}

#[derive(Debug, Clone)]
pub struct StatsSummary {
    pub total_ms: u64,
    pub yt_ms: u64,
    pub local_ms: u64,
    pub streak_days: u64,
    pub date_range: String,
    pub items: Vec<ListeningStat>,
}

#[derive(Debug, Clone)]
pub struct SyncPeerRecord {
    pub peer_id: String,
    pub device_name: String,
    pub snr_id: String,
    pub platform: String,
    pub token_hex: String,
    pub paired_at: i64,
    pub last_seen_at: i64,
}

pub struct Database {
    conn: Connection,
}

impl Database {
    pub fn open_default() -> rusqlite::Result<(Self, PathBuf)> {
        let base = dirs::data_local_dir()
            .unwrap_or_else(|| PathBuf::from("."))
            .join("sonora");
        std::fs::create_dir_all(&base).ok();
        let db_path = base.join("sonora.db");
        let db = Self::open(&db_path)?;
        Ok((db, db_path))
    }

    pub fn open(path: &Path) -> rusqlite::Result<Self> {
        let conn = Connection::open(path)?;
        let db = Self { conn };
        db.init_schema()?;
        restrict_db_permissions(path);
        Ok(db)
    }

    #[cfg(test)]
    pub fn open_in_memory() -> rusqlite::Result<Self> {
        let conn = Connection::open_in_memory()?;
        let db = Self { conn };
        db.init_schema()?;
        Ok(db)
    }

    fn init_schema(&self) -> rusqlite::Result<()> {
        self.conn.execute_batch(
            "
            PRAGMA journal_mode = WAL;
            PRAGMA synchronous = NORMAL;
            PRAGMA temp_store = MEMORY;
            PRAGMA cache_size = -16000;
            PRAGMA busy_timeout = 5000;
            PRAGMA foreign_keys = ON;

            CREATE TABLE IF NOT EXISTS tracks (
                id TEXT PRIMARY KEY,
                source TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                album TEXT,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                artwork_uri TEXT,
                local_path TEXT,
                is_liked INTEGER NOT NULL DEFAULT 0,
                liked_at INTEGER,
                added_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS playlists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS playlist_tracks (
                playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
                track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
                position INTEGER NOT NULL,
                repeat_count INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY (playlist_id, track_id)
            );

            CREATE TABLE IF NOT EXISTS history (
                track_id TEXT PRIMARY KEY REFERENCES tracks(id) ON DELETE CASCADE,
                played_at INTEGER NOT NULL,
                position_ms INTEGER NOT NULL DEFAULT 0
            );

            CREATE TABLE IF NOT EXISTS listening_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                track_id TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                artwork_uri TEXT,
                source TEXT NOT NULL,
                started_at INTEGER NOT NULL,
                listened_ms INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS cached_lyrics (
                track_id TEXT PRIMARY KEY,
                synced_lrc TEXT,
                plain_lyrics TEXT,
                fetched_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS prefs (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS sync_peers (
                peer_id TEXT PRIMARY KEY,
                device_name TEXT NOT NULL,
                snr_id TEXT NOT NULL,
                platform TEXT NOT NULL,
                token_hex TEXT NOT NULL,
                paired_at INTEGER NOT NULL,
                last_seen_at INTEGER NOT NULL
            );
            ",
        )?;
        let _ = self.conn.execute(
            "ALTER TABLE tracks ADD COLUMN has_custom_metadata INTEGER NOT NULL DEFAULT 0",
            [],
        );
        let _ = self
            .conn
            .execute("ALTER TABLE tracks ADD COLUMN downloaded_path TEXT", []);
        self.conn.execute_batch(
            "
            CREATE INDEX IF NOT EXISTS idx_listening_events_started ON listening_events(started_at, source, listened_ms);
            CREATE INDEX IF NOT EXISTS idx_tracks_source_added ON tracks(source, added_at DESC);
            CREATE INDEX IF NOT EXISTS idx_tracks_liked ON tracks(is_liked, liked_at DESC);
            CREATE INDEX IF NOT EXISTS idx_history_played ON history(played_at DESC);
            CREATE INDEX IF NOT EXISTS idx_playlist_tracks_pos ON playlist_tracks(playlist_id, position);
            ",
        )?;
        Ok(())
    }

    pub fn load_prefs(&self) -> AppPrefs {
        let theme = match self.get_pref("theme").as_deref() {
            Some("Amoled") => AppTheme::Amoled,
            Some("Light") => AppTheme::Light,
            _ => AppTheme::Dark,
        };
        let language = match self.get_pref("language").as_deref() {
            Some("Id") => Language::Id,
            _ => Language::En,
        };
        let audio_quality = self
            .get_pref("audio_quality")
            .map(|s| AudioQuality::from_str_lossy(&s))
            .unwrap_or(AudioQuality::Medium);
        let raw_volume = self
            .get_pref("volume")
            .and_then(|s| s.parse::<f32>().ok())
            .unwrap_or(0.85);
        let volume = if raw_volume.is_finite() {
            raw_volume.clamp(0.0, 1.0)
        } else {
            0.85
        };
        let user_hash_id = match self.get_pref("user_hash_id") {
            Some(id) if id.starts_with("SNR-") => id,
            _ => {
                let id = generate_user_hash_id();
                let _ = self.set_pref("user_hash_id", &id);
                id
            }
        };
        let profile_name = self.get_pref("profile_name").unwrap_or_default();
        let autoplay_enabled = self.get_pref("autoplay_enabled").as_deref() != Some("0");
        let offline_mode = self.get_pref("offline_mode").as_deref() == Some("1");
        let local_folders = self
            .get_pref("local_folders")
            .and_then(|raw| serde_json::from_str::<Vec<String>>(&raw).ok())
            .unwrap_or_default();
        let min_size_kb = self
            .get_pref("min_size_kb")
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(100);
        let min_duration_sec = self
            .get_pref("min_duration_sec")
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(60);
        let profile_avatar_uri = self.get_pref("profile_avatar_uri").filter(|s| !s.is_empty());
        let excluded_folders = self
            .get_pref("excluded_folders")
            .and_then(|raw| serde_json::from_str::<Vec<String>>(&raw).ok())
            .unwrap_or_default();
        let user_number_id = match self.get_pref("user_number_id") {
            Some(id) if id.len() == 10 && id.chars().all(|c| c.is_ascii_digit()) => id,
            _ => {
                let id = generate_user_number_id();
                let _ = self.set_pref("user_number_id", &id);
                id
            }
        };
        let eq = self
            .get_pref("eq_settings")
            .and_then(|raw| serde_json::from_str::<EqSettings>(&raw).ok())
            .unwrap_or_default();
        let search_history = self
            .get_pref("search_history")
            .and_then(|raw| serde_json::from_str::<Vec<String>>(&raw).ok())
            .unwrap_or_default();
        let pinned_playlist_ids = self
            .get_pref("pinned_playlist_ids")
            .and_then(|raw| serde_json::from_str::<Vec<i64>>(&raw).ok())
            .unwrap_or_default();
        let data_usage_bytes = self
            .get_pref("data_usage_bytes")
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(0);
        let timezone_offset_min = self
            .get_pref("timezone_offset_min")
            .and_then(|s| s.parse::<i32>().ok());
        let discord_rpc_enabled = self
            .get_pref("discord_rpc_enabled")
            .map(|s| s != "0")
            .unwrap_or(true);
        let last_seen_version = self.get_pref("last_seen_version").unwrap_or_default();
        let sidebar_width = self
            .get_pref("sidebar_width")
            .and_then(|s| s.parse::<f32>().ok())
            .filter(|w| w.is_finite())
            .map(|w| w.clamp(180.0, 360.0))
            .unwrap_or(244.0);
        AppPrefs {
            theme,
            language,
            audio_quality,
            volume,
            user_hash_id,
            user_number_id,
            profile_name,
            autoplay_enabled,
            offline_mode,
            local_folders,
            min_size_kb,
            min_duration_sec,
            excluded_folders,
            profile_avatar_uri,
            eq,
            search_history,
            pinned_playlist_ids,
            data_usage_bytes,
            timezone_offset_min,
            discord_rpc_enabled,
            last_seen_version,
            sidebar_width,
        }
    }

    pub fn get_pref(&self, key: &str) -> Option<String> {
        self.conn
            .query_row("SELECT value FROM prefs WHERE key = ?1", [key], |r| r.get(0))
            .optional()
            .ok()
            .flatten()
    }

    pub fn set_pref(&self, key: &str, value: &str) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO prefs (key, value) VALUES (?1, ?2)
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            params![key, value],
        )?;
        Ok(())
    }

    pub fn save_folders(&self, folders: &[String]) -> rusqlite::Result<()> {
        let json = serde_json::to_string(folders).unwrap_or_else(|_| "[]".to_string());
        self.set_pref("local_folders", &json)
    }

    pub fn save_excluded_folders(&self, folders: &[String]) -> rusqlite::Result<()> {
        let json = serde_json::to_string(folders).unwrap_or_else(|_| "[]".to_string());
        self.set_pref("excluded_folders", &json)
    }

    pub fn save_search_history(&self, items: &[String]) -> rusqlite::Result<()> {
        let json = serde_json::to_string(items).unwrap_or_else(|_| "[]".to_string());
        self.set_pref("search_history", &json)
    }

    pub fn save_pinned_playlists(&self, ids: &[i64]) -> rusqlite::Result<()> {
        let json = serde_json::to_string(ids).unwrap_or_else(|_| "[]".to_string());
        self.set_pref("pinned_playlist_ids", &json)
    }

    pub fn top_artists_stats(
        &self,
        period: StatsPeriod,
        source_filter: Option<TrackSource>,
        tz_offset_min: Option<i32>,
    ) -> Vec<(String, u64, u64)> {
        let (since_ms, _) = stats_window_start_ms(period, tz_offset_min);
        let src_param = source_filter.map(|s| s.as_str().to_string());
        let sql = if src_param.is_some() {
            "SELECT artist, listened_ms FROM listening_events
             WHERE started_at >= ?1 AND listened_ms > 0 AND source = ?2"
        } else {
            "SELECT artist, listened_ms FROM listening_events
             WHERE started_at >= ?1 AND listened_ms > 0"
        };
        let Ok(mut stmt) = self.conn.prepare(sql) else {
            return Vec::new();
        };
        let mut by_key: std::collections::HashMap<
            String,
            (u64, u64, std::collections::HashMap<String, usize>),
        > = std::collections::HashMap::new();
        let mut collect = |artist: String, ms: i64| {
            let trimmed = artist.trim();
            let display = if trimmed.is_empty() {
                "Unknown Artist".to_string()
            } else {
                trimmed.to_string()
            };
            let key = display.to_ascii_lowercase();
            let entry = by_key.entry(key).or_insert_with(|| (0, 0, std::collections::HashMap::new()));
            entry.0 = entry.0.saturating_add(ms.max(0) as u64);
            entry.1 = entry.1.saturating_add(1);
            *entry.2.entry(display).or_insert(0) += 1;
        };
        if let Some(ref src) = src_param {
            if let Ok(rows) = stmt.query_map(params![since_ms, src], |r| {
                Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?))
            }) {
                for (a, ms) in rows.flatten() {
                    collect(a, ms);
                }
            }
        } else if let Ok(rows) = stmt.query_map(params![since_ms], |r| {
            Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?))
        }) {
            for (a, ms) in rows.flatten() {
                collect(a, ms);
            }
        }
        let mut out: Vec<(String, u64, u64)> = by_key
            .into_values()
            .map(|(ms, plays, counts)| {
                let best_name = counts
                    .into_iter()
                    .max_by_key(|(_, c)| *c)
                    .map(|(n, _)| n)
                    .unwrap_or_else(|| "Unknown Artist".to_string());
                (best_name, ms, plays)
            })
            .collect();
        out.sort_by(|a, b| b.1.cmp(&a.1));
        out.truncate(8);
        out
    }

    pub fn get_track_by_id(&self, track_id: &str) -> Option<Track> {
        self.conn
            .query_row(
                "SELECT id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at
                 FROM tracks WHERE id = ?1",
                [track_id],
                map_track_row,
            )
            .optional()
            .ok()
            .flatten()
    }

    pub fn save_eq(&self, eq: &EqSettings) -> rusqlite::Result<()> {
        if let Ok(json) = serde_json::to_string(eq) {
            return self.set_pref("eq_settings", &json);
        }
        Ok(())
    }

    pub fn set_downloaded_path(&self, track_id: &str, path: Option<&str>) -> rusqlite::Result<()> {
        self.conn.execute(
            "UPDATE tracks SET downloaded_path = ?1 WHERE id = ?2",
            params![path, track_id],
        )?;
        Ok(())
    }

    pub fn get_downloaded_path(&self, track_id: &str) -> Option<String> {
        self.conn
            .query_row(
                "SELECT downloaded_path FROM tracks WHERE id = ?1",
                [track_id],
                |r| r.get::<_, Option<String>>(0),
            )
            .optional()
            .ok()
            .flatten()
            .flatten()
    }

    pub fn clear_all_downloaded_paths(&self) -> rusqlite::Result<()> {
        self.conn
            .execute("UPDATE tracks SET downloaded_path = NULL", [])?;
        Ok(())
    }

    pub fn list_downloads(&self) -> rusqlite::Result<Vec<Track>> {
        let mut stmt = self.conn.prepare(
            "SELECT id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at, downloaded_path
             FROM tracks
             WHERE downloaded_path IS NOT NULL AND downloaded_path != ''
             ORDER BY added_at DESC",
        )?;
        let rows = stmt.query_map([], |r| {
            let track = map_track_row(r)?;
            let dl_path: String = r.get(10)?;
            Ok((track, dl_path))
        })?;
        let mut valid = Vec::new();
        let mut stale_ids = Vec::new();
        for item in rows {
            let (track, dl_path) = item?;
            if Path::new(&dl_path).is_file() {
                valid.push(track);
            } else {
                stale_ids.push(track.id);
            }
        }
        for id in stale_ids {
            let _ = self.set_downloaded_path(&id, None);
        }
        Ok(valid)
    }

    pub fn list_downloaded_ids(&self) -> std::collections::HashSet<String> {
        let Ok(mut stmt) = self.conn.prepare(
            "SELECT id, downloaded_path FROM tracks
             WHERE downloaded_path IS NOT NULL AND downloaded_path != ''",
        ) else {
            return std::collections::HashSet::new();
        };
        let mut valid = std::collections::HashSet::new();
        let mut stale = Vec::new();
        if let Ok(rows) = stmt.query_map([], |r| {
            Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?))
        }) {
            for item in rows.flatten() {
                if Path::new(&item.1).is_file() {
                    valid.insert(item.0);
                } else {
                    stale.push(item.0);
                }
            }
        }
        for id in stale {
            let _ = self.set_downloaded_path(&id, None);
        }
        valid
    }

    pub fn count_tracks_by_source(&self, source: TrackSource) -> usize {
        self.conn
            .query_row(
                "SELECT COUNT(*) FROM tracks WHERE source = ?1",
                [source.as_str()],
                |r| r.get::<_, i64>(0),
            )
            .map(|n| n.max(0) as usize)
            .unwrap_or(0)
    }

    pub fn upsert_tracks_batch(&self, tracks: &[Track]) -> rusqlite::Result<()> {
        let tx = self.conn.unchecked_transaction()?;
        for t in tracks {
            self.upsert_track(t)?;
        }
        tx.commit()
    }

    pub fn upsert_track(&self, track: &Track) -> rusqlite::Result<()> {
        let now = now_ms();
        self.conn.execute(
            "INSERT INTO tracks (id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at, added_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)
             ON CONFLICT(id) DO UPDATE SET
               title = CASE WHEN tracks.has_custom_metadata = 1 THEN tracks.title ELSE excluded.title END,
               artist = CASE WHEN tracks.has_custom_metadata = 1 THEN tracks.artist ELSE excluded.artist END,
               album = CASE WHEN tracks.has_custom_metadata = 1 THEN tracks.album ELSE COALESCE(excluded.album, tracks.album) END,
               duration_ms = CASE WHEN excluded.duration_ms > 0 THEN excluded.duration_ms ELSE tracks.duration_ms END,
               artwork_uri = CASE
                 WHEN tracks.has_custom_metadata = 1 THEN tracks.artwork_uri
                 ELSE COALESCE(excluded.artwork_uri, tracks.artwork_uri)
               END,
               local_path = COALESCE(excluded.local_path, tracks.local_path)",
            params![
                track.id,
                track.source.as_str(),
                track.title,
                track.artist,
                track.album,
                track.duration_ms as i64,
                track.artwork_uri,
                track.local_path,
                if track.is_liked { 1 } else { 0 },
                track.liked_at,
                now
            ],
        )?;
        Ok(())
    }

    pub fn update_track_artwork(&self, track_id: &str, artwork_uri: &str) -> rusqlite::Result<()> {
        self.conn.execute(
            "UPDATE tracks SET artwork_uri = ?1, has_custom_metadata = 1 WHERE id = ?2",
            params![artwork_uri, track_id],
        )?;
        Ok(())
    }

    pub fn update_track_metadata(
        &self,
        track_id: &str,
        title: &str,
        artist: &str,
        album: Option<&str>,
    ) -> rusqlite::Result<()> {
        self.conn.execute(
            "UPDATE tracks SET title = ?1, artist = ?2, album = ?3, has_custom_metadata = 1 WHERE id = ?4",
            params![title.trim(), artist.trim(), album.map(str::trim).filter(|s| !s.is_empty()), track_id],
        )?;
        Ok(())
    }

    pub fn set_liked(&self, track_id: &str, liked: bool, liked_at: Option<i64>) -> rusqlite::Result<()> {
        self.conn.execute(
            "UPDATE tracks SET is_liked = ?1, liked_at = ?2 WHERE id = ?3",
            params![if liked { 1 } else { 0 }, liked_at, track_id],
        )?;
        Ok(())
    }

    pub fn list_history_raw(&self) -> Vec<(String, i64, i64)> {
        let Ok(mut stmt) = self
            .conn
            .prepare("SELECT track_id, played_at, position_ms FROM history ORDER BY played_at DESC LIMIT 200")
        else {
            return Vec::new();
        };
        stmt.query_map([], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)))
            .ok()
            .map(|rows| rows.flatten().collect())
            .unwrap_or_default()
    }

    pub fn upsert_history_raw(&self, track_id: &str, played_at: i64, pos_ms: i64) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO history (track_id, played_at, position_ms) VALUES (?1, ?2, ?3)
             ON CONFLICT(track_id) DO UPDATE SET
               played_at = MAX(history.played_at, excluded.played_at),
               position_ms = excluded.position_ms",
            params![track_id, played_at.max(0), pos_ms.max(0)],
        )?;
        Ok(())
    }

    pub fn list_listening_events_raw(&self) -> Vec<(String, String, String, String, i64, i64)> {
        let Ok(mut stmt) = self.conn.prepare(
            "SELECT track_id, title, artist, source, started_at, listened_ms
             FROM listening_events ORDER BY started_at ASC",
        ) else {
            return Vec::new();
        };
        stmt.query_map([], |r| {
            Ok((
                r.get(0)?,
                r.get(1)?,
                r.get(2)?,
                r.get(3)?,
                r.get(4)?,
                r.get(5)?,
            ))
        })
        .ok()
        .map(|rows| rows.flatten().collect())
        .unwrap_or_default()
    }

    pub fn has_listening_event(&self, track_id: &str, started_at: i64, listened_ms: i64) -> bool {
        self.conn
            .query_row(
                "SELECT 1 FROM listening_events WHERE track_id = ?1 AND started_at = ?2 AND listened_ms = ?3 LIMIT 1",
                params![track_id, started_at, listened_ms],
                |_| Ok(()),
            )
            .is_ok()
    }

    pub fn find_playlist_by_name_ci(&self, name: &str) -> Option<i64> {
        let clean = name.trim().to_ascii_lowercase();
        self.conn
            .query_row(
                "SELECT id FROM playlists WHERE LOWER(TRIM(name)) = ?1 LIMIT 1",
                [clean],
                |r| r.get(0),
            )
            .optional()
            .ok()
            .flatten()
    }

    pub fn insert_raw_listening_event(
        &self,
        track_id: &str,
        title: &str,
        artist: &str,
        source: &str,
        started_at: i64,
        listened_ms: i64,
    ) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO listening_events (track_id, title, artist, artwork_uri, source, started_at, listened_ms)
             VALUES (?1, ?2, ?3, NULL, ?4, ?5, ?6)",
            params![track_id, title, artist, source, started_at, listened_ms.max(0)],
        )?;
        Ok(())
    }

    pub fn toggle_like(&self, track: &Track) -> rusqlite::Result<bool> {
        self.upsert_track(track)?;
        let current: i64 = self
            .conn
            .query_row("SELECT is_liked FROM tracks WHERE id = ?1", [&track.id], |r| r.get(0))
            .unwrap_or(0);
        let new_liked = current == 0;
        let liked_at = if new_liked { Some(now_ms()) } else { None };
        self.conn.execute(
            "UPDATE tracks SET is_liked = ?1, liked_at = ?2 WHERE id = ?3",
            params![if new_liked { 1 } else { 0 }, liked_at, track.id],
        )?;
        Ok(new_liked)
    }

    pub fn list_tracks(&self, filter_source: Option<TrackSource>, liked_only: bool) -> rusqlite::Result<Vec<Track>> {
        let mut sql = String::from(
            "SELECT id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at
             FROM tracks WHERE 1=1",
        );
        if filter_source.is_some() {
            sql.push_str(" AND source = ?1");
        }
        if liked_only {
            sql.push_str(" AND is_liked = 1");
        }
        sql.push_str(if liked_only {
            " ORDER BY COALESCE(liked_at, added_at) DESC"
        } else {
            " ORDER BY added_at DESC"
        });
        let mut stmt = self.conn.prepare(&sql)?;
        let rows = if let Some(src) = filter_source {
            stmt.query_map([src.as_str()], map_track_row)?
                .collect::<rusqlite::Result<_>>()?
        } else {
            stmt.query_map([], map_track_row)?
                .collect::<rusqlite::Result<_>>()?
        };
        Ok(rows)
    }

    pub fn search_local(&self, query: &str) -> rusqlite::Result<Vec<Track>> {
        let escaped = query
            .trim()
            .replace('\\', "\\\\")
            .replace('%', "\\%")
            .replace('_', "\\_");
        let q = format!("%{escaped}%");
        let mut stmt = self.conn.prepare(
            "SELECT id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at
             FROM tracks
             WHERE (source = 'LOCAL' OR (downloaded_path IS NOT NULL AND downloaded_path != ''))
               AND (
                 title LIKE ?1 ESCAPE '\\' COLLATE NOCASE
                 OR artist LIKE ?1 ESCAPE '\\' COLLATE NOCASE
                 OR COALESCE(album, '') LIKE ?1 ESCAPE '\\' COLLATE NOCASE
               )
             ORDER BY CASE WHEN downloaded_path IS NOT NULL THEN 0 ELSE 1 END, title COLLATE NOCASE ASC
             LIMIT 50",
        )?;
        let rows = stmt.query_map([q], map_track_row)?;
        rows.collect()
    }

    pub fn list_liked_artist_names(&self) -> Vec<String> {
        let Ok(mut stmt) = self
            .conn
            .prepare("SELECT DISTINCT artist FROM tracks WHERE is_liked = 1 LIMIT 20")
        else {
            return Vec::new();
        };
        stmt.query_map([], |r| r.get::<_, String>(0))
            .ok()
            .map(|rows| {
                rows.flatten()
                    .map(|a| a.replace(" - Topic", "").trim().to_string())
                    .filter(|a| a.len() >= 2)
                    .collect()
            })
            .unwrap_or_default()
    }

    pub fn list_history(&self, limit: usize) -> rusqlite::Result<Vec<Track>> {
        let mut stmt = self.conn.prepare(
            "SELECT t.id, t.source, t.title, t.artist, t.album, t.duration_ms, t.artwork_uri, t.local_path, t.is_liked, t.liked_at
             FROM history h
             JOIN tracks t ON t.id = h.track_id
             ORDER BY h.played_at DESC
             LIMIT ?1",
        )?;
        let rows = stmt.query_map([limit as i64], map_track_row)?;
        rows.collect()
    }

    pub fn record_play(&self, track: &Track, listened_ms: u64) -> rusqlite::Result<()> {
        if listened_ms < 1000 {
            return Ok(());
        }
        let tx = self.conn.unchecked_transaction()?;
        self.upsert_track(track)?;
        let now = now_ms();
        self.conn.execute(
            "INSERT INTO history (track_id, played_at, position_ms) VALUES (?1, ?2, ?3)
             ON CONFLICT(track_id) DO UPDATE SET played_at = excluded.played_at, position_ms = excluded.position_ms",
            params![track.id, now, listened_ms as i64],
        )?;
        self.conn.execute(
            "INSERT INTO listening_events (track_id, title, artist, artwork_uri, source, started_at, listened_ms)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            params![
                track.id,
                track.title,
                track.artist,
                track.artwork_uri,
                track.source.as_str(),
                now,
                listened_ms as i64
            ],
        )?;
        tx.commit()
    }

    pub fn delete_track(&self, track_id: &str) -> rusqlite::Result<()> {
        self.conn
            .execute("DELETE FROM tracks WHERE id = ?1", [track_id])?;
        Ok(())
    }

    pub fn top_artists_for_discovery(&self) -> Vec<String> {
        let ignored = ["", "youtube", "youtube music", "local audio", "local folder", "unknown artist"];
        let mut stmt = match self.conn.prepare(
            "SELECT artist FROM listening_events
             WHERE source = 'YOUTUBE' AND listened_ms > 0
             GROUP BY LOWER(TRIM(artist))
             ORDER BY SUM(listened_ms) DESC
             LIMIT 12",
        ) {
            Ok(s) => s,
            Err(_) => return Vec::new(),
        };
        let mut seen = std::collections::HashSet::new();
        stmt.query_map([], |r| r.get::<_, String>(0))
            .ok()
            .map(|rows| {
                rows.flatten()
                    .map(|a| a.replace(" - Topic", "").trim().to_string())
                    .filter(|a| {
                        let key = a.to_ascii_lowercase();
                        a.len() >= 2 && !ignored.contains(&key.as_str()) && seen.insert(key)
                    })
                    .take(6)
                    .collect()
            })
            .unwrap_or_default()
    }

    pub fn list_stats(
        &self,
        period: StatsPeriod,
        source_filter: Option<TrackSource>,
        tz_offset_min: Option<i32>,
    ) -> rusqlite::Result<StatsSummary> {
        let (since_ms, date_range) = stats_window_start_ms(period, tz_offset_min);
        let src_param = source_filter.map(|s| s.as_str().to_string());
        let (total_sql, items_sql) = if src_param.is_some() {
            (
                "SELECT COALESCE(SUM(listened_ms), 0),
                        COALESCE(SUM(CASE WHEN source = 'YOUTUBE' THEN listened_ms ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN source = 'LOCAL' THEN listened_ms ELSE 0 END), 0)
                 FROM listening_events WHERE started_at >= ?1 AND listened_ms > 0 AND source = ?2",
                "SELECT track_id, title, artist, MAX(artwork_uri), SUM(listened_ms) as total, COUNT(*) as plays
                 FROM listening_events WHERE started_at >= ?1 AND listened_ms > 0 AND source = ?2
                 GROUP BY track_id
                 ORDER BY total DESC
                 LIMIT 25",
            )
        } else {
            (
                "SELECT COALESCE(SUM(listened_ms), 0),
                        COALESCE(SUM(CASE WHEN source = 'YOUTUBE' THEN listened_ms ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN source = 'LOCAL' THEN listened_ms ELSE 0 END), 0)
                 FROM listening_events WHERE started_at >= ?1 AND listened_ms > 0",
                "SELECT track_id, title, artist, MAX(artwork_uri), SUM(listened_ms) as total, COUNT(*) as plays
                 FROM listening_events WHERE started_at >= ?1 AND listened_ms > 0
                 GROUP BY track_id
                 ORDER BY total DESC
                 LIMIT 25",
            )
        };
        let (total_ms, yt_ms, local_ms): (i64, i64, i64) = if let Some(ref src) = src_param {
            self.conn
                .query_row(total_sql, params![since_ms, src], |r| {
                    Ok((r.get(0)?, r.get(1)?, r.get(2)?))
                })
                .unwrap_or((0, 0, 0))
        } else {
            self.conn
                .query_row(total_sql, params![since_ms], |r| {
                    Ok((r.get(0)?, r.get(1)?, r.get(2)?))
                })
                .unwrap_or((0, 0, 0))
        };
        let mut stmt = self.conn.prepare(items_sql)?;
        let map_row = |r: &rusqlite::Row<'_>| {
            Ok(ListeningStat {
                track_id: r.get(0)?,
                title: r.get(1)?,
                artist: r.get(2)?,
                artwork_uri: r.get(3)?,
                total_ms: r.get::<_, i64>(4)?.max(0) as u64,
                play_count: r.get::<_, i64>(5)?.max(0) as u64,
            })
        };
        let items: Vec<ListeningStat> = if let Some(ref src) = src_param {
            stmt.query_map(params![since_ms, src], map_row)?
                .collect::<rusqlite::Result<_>>()?
        } else {
            stmt.query_map(params![since_ms], map_row)?
                .collect::<rusqlite::Result<_>>()?
        };
        let streak_days = self.compute_streak_days(source_filter, tz_offset_min);
        Ok(StatsSummary {
            total_ms: total_ms.max(0) as u64,
            yt_ms: yt_ms.max(0) as u64,
            local_ms: local_ms.max(0) as u64,
            streak_days,
            date_range,
            items,
        })
    }

    fn compute_streak_days(
        &self,
        source_filter: Option<TrackSource>,
        tz_offset_min: Option<i32>,
    ) -> u64 {
        let src_param = source_filter.map(|s| s.as_str().to_string());
        let sql = if src_param.is_some() {
            "SELECT DISTINCT started_at FROM listening_events WHERE listened_ms > 0 AND source = ?1"
        } else {
            "SELECT DISTINCT started_at FROM listening_events WHERE listened_ms > 0"
        };
        let Ok(mut stmt) = self.conn.prepare(sql) else {
            return 0;
        };
        let now_utc = chrono::Utc::now();
        let to_date = |ts_ms: i64| -> Option<chrono::NaiveDate> {
            let dt = chrono::DateTime::from_timestamp_millis(ts_ms)?;
            if let Some(offset_min) = tz_offset_min {
                let sec = offset_min.clamp(-840, 840).checked_mul(60).unwrap_or(0);
                let offset = chrono::FixedOffset::east_opt(sec)
                    .unwrap_or_else(|| chrono::FixedOffset::east_opt(0).unwrap());
                Some(dt.with_timezone(&offset).date_naive())
            } else {
                Some(dt.with_timezone(&Local).date_naive())
            }
        };
        let mut days = std::collections::HashSet::new();
        if let Some(ref src) = src_param {
            if let Ok(rows) = stmt.query_map(params![src], |r| r.get::<_, i64>(0)) {
                for ts in rows.flatten() {
                    if let Some(d) = to_date(ts) {
                        days.insert(d);
                    }
                }
            }
        } else if let Ok(rows) = stmt.query_map([], |r| r.get::<_, i64>(0)) {
            for ts in rows.flatten() {
                if let Some(d) = to_date(ts) {
                    days.insert(d);
                }
            }
        }
        let Some(mut day) = to_date(now_utc.timestamp_millis()) else {
            return 0;
        };
        if !days.contains(&day) {
            day = day.pred_opt().unwrap_or(day);
        }
        let mut streak = 0u64;
        while days.contains(&day) {
            streak += 1;
            match day.pred_opt() {
                Some(prev) => day = prev,
                None => break,
            }
        }
        streak
    }

    pub fn create_playlist(&self, name: &str) -> rusqlite::Result<i64> {
        let clean = name.trim();
        self.conn.execute(
            "INSERT INTO playlists (name, created_at) VALUES (?1, ?2)",
            params![clean, now_ms()],
        )?;
        Ok(self.conn.last_insert_rowid())
    }

    pub fn rename_playlist(&self, id: i64, name: &str) -> rusqlite::Result<()> {
        let clean = name.trim();
        if !clean.is_empty() {
            self.conn.execute(
                "UPDATE playlists SET name = ?1 WHERE id = ?2",
                params![clean, id],
            )?;
        }
        Ok(())
    }

    pub fn delete_playlist(&self, id: i64) -> rusqlite::Result<()> {
        self.conn
            .execute("DELETE FROM playlists WHERE id = ?1", [id])?;
        Ok(())
    }

    pub fn list_playlists(&self) -> rusqlite::Result<Vec<Playlist>> {
        let mut stmt = self.conn.prepare(
            "SELECT p.id, p.name, COUNT(pt.track_id)
             FROM playlists p
             LEFT JOIN playlist_tracks pt ON pt.playlist_id = p.id
             GROUP BY p.id
             ORDER BY p.created_at DESC",
        )?;
        let base: Vec<(i64, String, usize)> = stmt
            .query_map([], |r| {
                Ok((
                    r.get(0)?,
                    r.get(1)?,
                    r.get::<_, i64>(2)?.max(0) as usize,
                ))
            })?
            .collect::<rusqlite::Result<_>>()?;
        let mut artworks_by_pl: std::collections::HashMap<i64, Vec<String>> =
            std::collections::HashMap::new();
        if !base.is_empty() {
            if let Ok(mut astmt) = self.conn.prepare(
                "SELECT pt.playlist_id, t.artwork_uri
                 FROM playlist_tracks pt
                 JOIN tracks t ON t.id = pt.track_id
                 WHERE t.artwork_uri IS NOT NULL AND t.artwork_uri != ''
                 ORDER BY pt.playlist_id ASC, pt.position ASC",
            ) {
                if let Ok(rows) = astmt.query_map([], |r| {
                    Ok((r.get::<_, i64>(0)?, r.get::<_, String>(1)?))
                }) {
                    for (pid, uri) in rows.flatten() {
                        let list = artworks_by_pl.entry(pid).or_default();
                        if list.len() < 4 && !list.contains(&uri) {
                            list.push(uri);
                        }
                    }
                }
            }
        }
        Ok(base
            .into_iter()
            .map(|(id, name, track_count)| Playlist {
                artworks: artworks_by_pl.remove(&id).unwrap_or_default(),
                id,
                name,
                track_count,
            })
            .collect())
    }

    pub fn add_track_to_playlist(&self, playlist_id: i64, track: &Track) -> rusqlite::Result<bool> {
        self.upsert_track(track)?;
        let next_pos: i64 = self
            .conn
            .query_row(
                "SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlist_id = ?1",
                [playlist_id],
                |r| r.get(0),
            )
            .unwrap_or(0);
        let changed = self.conn.execute(
            "INSERT OR IGNORE INTO playlist_tracks (playlist_id, track_id, position, repeat_count)
             VALUES (?1, ?2, ?3, 1)",
            params![playlist_id, track.id, next_pos],
        )?;
        Ok(changed > 0)
    }

    pub fn add_track_to_playlist_at(
        &self,
        playlist_id: i64,
        track: &Track,
        position: i64,
        repeat_count: u8,
    ) -> rusqlite::Result<bool> {
        let tx = self.conn.unchecked_transaction()?;
        self.upsert_track(track)?;
        let exists: bool = self
            .conn
            .query_row(
                "SELECT 1 FROM playlist_tracks WHERE playlist_id = ?1 AND track_id = ?2",
                params![playlist_id, track.id],
                |_| Ok(true),
            )
            .optional()?
            .unwrap_or(false);
        if exists {
            tx.commit()?;
            return Ok(false);
        }
        let safe_pos = position.max(0);
        self.conn.execute(
            "UPDATE playlist_tracks SET position = position + 1 WHERE playlist_id = ?1 AND position >= ?2",
            params![playlist_id, safe_pos],
        )?;
        let changed = self.conn.execute(
            "INSERT OR IGNORE INTO playlist_tracks (playlist_id, track_id, position, repeat_count)
             VALUES (?1, ?2, ?3, ?4)",
            params![playlist_id, track.id, safe_pos, repeat_count.clamp(1, 20) as i64],
        )?;
        tx.commit()?;
        Ok(changed > 0)
    }

    pub fn list_playlist_entries(&self, playlist_id: i64) -> rusqlite::Result<Vec<PlaylistEntry>> {
        let mut stmt = self.conn.prepare(
            "SELECT t.id, t.source, t.title, t.artist, t.album, t.duration_ms, t.artwork_uri, t.local_path, t.is_liked, t.liked_at,
                    pt.position, pt.repeat_count
             FROM playlist_tracks pt
             JOIN tracks t ON t.id = pt.track_id
             WHERE pt.playlist_id = ?1
             ORDER BY pt.position ASC",
        )?;
        let rows = stmt.query_map([playlist_id], |r| {
            Ok(PlaylistEntry {
                track: map_track_row(r)?,
                position: r.get(10)?,
                repeat_count: r.get::<_, i64>(11)?.clamp(1, 20) as u8,
            })
        })?;
        rows.collect()
    }

    pub fn set_playlist_repeat(&self, playlist_id: i64, track_id: &str, count: u8) -> rusqlite::Result<()> {
        self.conn.execute(
            "UPDATE playlist_tracks SET repeat_count = ?1 WHERE playlist_id = ?2 AND track_id = ?3",
            params![count.clamp(1, 20) as i64, playlist_id, track_id],
        )?;
        Ok(())
    }

    pub fn remove_from_playlist(&self, playlist_id: i64, track_id: &str) -> rusqlite::Result<()> {
        self.conn.execute(
            "DELETE FROM playlist_tracks WHERE playlist_id = ?1 AND track_id = ?2",
            params![playlist_id, track_id],
        )?;
        Ok(())
    }

    pub fn move_playlist_track(&self, playlist_id: i64, from: usize, to: usize) -> rusqlite::Result<()> {
        let mut entries = self.list_playlist_entries(playlist_id)?;
        if from >= entries.len() || to >= entries.len() || from == to {
            return Ok(());
        }
        let item = entries.remove(from);
        entries.insert(to, item);
        let tx = self.conn.unchecked_transaction()?;
        for (idx, entry) in entries.iter().enumerate() {
            self.conn.execute(
                "UPDATE playlist_tracks SET position = ?1 WHERE playlist_id = ?2 AND track_id = ?3",
                params![idx as i64, playlist_id, entry.track.id],
            )?;
        }
        tx.commit()
    }

    pub fn get_cached_lyrics(&self, track_id: &str) -> Option<(Option<String>, Option<String>)> {
        self.conn
            .query_row(
                "SELECT synced_lrc, plain_lyrics FROM cached_lyrics WHERE track_id = ?1",
                [track_id],
                |r| Ok((r.get(0)?, r.get(1)?)),
            )
            .optional()
            .ok()
            .flatten()
    }

    pub fn save_cached_lyrics(
        &self,
        track_id: &str,
        synced_lrc: Option<&str>,
        plain_lyrics: Option<&str>,
    ) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO cached_lyrics (track_id, synced_lrc, plain_lyrics, fetched_at)
             VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT(track_id) DO UPDATE SET
               synced_lrc = excluded.synced_lrc,
               plain_lyrics = excluded.plain_lyrics,
               fetched_at = excluded.fetched_at",
            params![track_id, synced_lrc, plain_lyrics, now_ms()],
        )?;
        Ok(())
    }
}

fn map_track_row(r: &rusqlite::Row<'_>) -> rusqlite::Result<Track> {
    let source_str: String = r.get(1)?;
    let is_liked_int: i64 = r.get(8)?;
    Ok(Track {
        id: r.get(0)?,
        source: TrackSource::from_db(&source_str),
        title: r.get(2)?,
        artist: r.get(3)?,
        album: r.get(4)?,
        duration_ms: r.get::<_, i64>(5)?.max(0) as u64,
        artwork_uri: r.get(6)?,
        local_path: r.get(7)?,
        is_liked: is_liked_int != 0,
        liked_at: r.get(9)?,
    })
}

fn generate_user_hash_id() -> String {
    let mut bytes = [0u8; 16];
    rand::rng().fill_bytes(&mut bytes);
    let digest = Sha256::digest(bytes);
    let hex: String = digest.iter().take(5).map(|b| format!("{b:02X}")).collect();
    format!("SNR-{hex}")
}

fn generate_user_number_id() -> String {
    let mut bytes = [0u8; 8];
    rand::rng().fill_bytes(&mut bytes);
    let n = u64::from_be_bytes(bytes) % 10_000_000_000u64;
    format!("{n:010}")
}

fn stats_window_start_ms(period: StatsPeriod, tz_offset_min: Option<i32>) -> (i64, String) {
    let now_utc = chrono::Utc::now();
    let fmt = |d: chrono::NaiveDate| d.format("%d %b %Y").to_string();
    let calc = |today: chrono::NaiveDate| -> (chrono::NaiveDate, i64, String) {
        let start = match period {
            StatsPeriod::Today => today,
            StatsPeriod::Week => {
                today - chrono::Duration::days(today.weekday().num_days_from_monday() as i64)
            }
            StatsPeriod::Month => chrono::NaiveDate::from_ymd_opt(today.year(), today.month(), 1)
                .unwrap_or(today),
            StatsPeriod::AllTime => {
                return (today, 0, format!("All time through {}", fmt(today)));
            }
        };
        let range = if start == today {
            fmt(today)
        } else {
            format!("{} – {}", fmt(start), fmt(today))
        };
        (start, 0, range)
    };
    if let Some(offset_min) = tz_offset_min {
        let sec = offset_min.clamp(-840, 840).checked_mul(60).unwrap_or(0);
        let offset = chrono::FixedOffset::east_opt(sec)
            .unwrap_or_else(|| chrono::FixedOffset::east_opt(0).unwrap());
        let today = now_utc.with_timezone(&offset).date_naive();
        let (start, _, range) = calc(today);
        let since_ms = if period == StatsPeriod::AllTime {
            0
        } else {
            offset
                .with_ymd_and_hms(start.year(), start.month(), start.day(), 0, 0, 0)
                .single()
                .map(|dt| dt.timestamp_millis())
                .unwrap_or(0)
        };
        (since_ms, range)
    } else {
        let today = Local::now().date_naive();
        let (start, _, range) = calc(today);
        let since_ms = if period == StatsPeriod::AllTime {
            0
        } else {
            Local
                .with_ymd_and_hms(start.year(), start.month(), start.day(), 0, 0, 0)
                .single()
                .map(|dt| dt.timestamp_millis())
                .unwrap_or(0)
        };
        (since_ms, range)
    }
}

impl Database {
    pub fn upsert_sync_peer(&self, peer: &SyncPeerRecord) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO sync_peers (peer_id, device_name, snr_id, platform, token_hex, paired_at, last_seen_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
             ON CONFLICT(peer_id) DO UPDATE SET
               device_name = excluded.device_name,
               snr_id = excluded.snr_id,
               platform = excluded.platform,
               token_hex = excluded.token_hex,
               last_seen_at = excluded.last_seen_at",
            params![
                peer.peer_id,
                peer.device_name,
                peer.snr_id,
                peer.platform,
                peer.token_hex,
                peer.paired_at,
                peer.last_seen_at,
            ],
        )?;
        Ok(())
    }

    pub fn list_sync_peers(&self) -> rusqlite::Result<Vec<SyncPeerRecord>> {
        let mut stmt = self.conn.prepare(
            "SELECT peer_id, device_name, snr_id, platform, token_hex, paired_at, last_seen_at
             FROM sync_peers
             ORDER BY last_seen_at DESC",
        )?;
        let rows = stmt.query_map([], |row| {
            Ok(SyncPeerRecord {
                peer_id: row.get(0)?,
                device_name: row.get(1)?,
                snr_id: row.get(2)?,
                platform: row.get(3)?,
                token_hex: row.get(4)?,
                paired_at: row.get(5)?,
                last_seen_at: row.get(6)?,
            })
        })?;
        rows.collect()
    }

    pub fn revoke_sync_peer(&self, peer_id: &str) -> rusqlite::Result<()> {
        self.conn
            .execute("DELETE FROM sync_peers WHERE peer_id = ?1", params![peer_id])?;
        Ok(())
    }
}

fn now_ms() -> i64 {
    chrono::Utc::now().timestamp_millis()
}

#[cfg(unix)]
fn restrict_db_permissions(path: &Path) {
    use std::os::unix::fs::PermissionsExt;
    let mode = std::fs::Permissions::from_mode(0o600);
    let _ = std::fs::set_permissions(path, mode.clone());
    for suffix in ["-wal", "-shm"] {
        let sidecar = PathBuf::from(format!("{}{}", path.display(), suffix));
        if sidecar.exists() {
            let _ = std::fs::set_permissions(sidecar, mode.clone());
        }
    }
}

#[cfg(not(unix))]
fn restrict_db_permissions(_path: &Path) {}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn persists_playlists_with_repeat_counts_and_reorder() {
        let db = Database::open_in_memory().unwrap();
        let pid = db.create_playlist("Chill").unwrap();
        let a = Track {
            id: "yt:aaaaaaaaaaa".into(),
            source: TrackSource::YouTube,
            title: "Song A".into(),
            artist: "Artist A".into(),
            album: None,
            duration_ms: 120_000,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        let b = Track {
            id: "yt:bbbbbbbbbbb".into(),
            title: "Song B".into(),
            ..a.clone()
        };
        db.add_track_to_playlist(pid, &a).unwrap();
        db.add_track_to_playlist(pid, &b).unwrap();
        db.set_playlist_repeat(pid, &a.id, 5).unwrap();
        db.move_playlist_track(pid, 1, 0).unwrap();

        let entries = db.list_playlist_entries(pid).unwrap();
        assert_eq!(entries[0].track.id, b.id);
        assert_eq!(entries[1].track.id, a.id);
        assert_eq!(entries[1].repeat_count, 5);
    }

    #[test]
    fn generates_snr_user_id() {
        let db = Database::open_in_memory().unwrap();
        let prefs = db.load_prefs();
        assert!(prefs.user_hash_id.starts_with("SNR-"));
        assert_eq!(prefs.user_hash_id.len(), 14);
    }

    #[test]
    fn preserves_custom_metadata_across_upsert() {
        let db = Database::open_in_memory().unwrap();
        let t = Track {
            id: "yt:ccccccccccc".into(),
            source: TrackSource::YouTube,
            title: "Original".into(),
            artist: "Orig Artist".into(),
            album: None,
            duration_ms: 100_000,
            artwork_uri: Some("https://i.ytimg.com/vi/ccccccccccc/sddefault.jpg".into()),
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        db.upsert_track(&t).unwrap();
        db.update_track_metadata(&t.id, "Custom Title", "Custom Artist", Some("My Album"))
            .unwrap();
        db.upsert_track(&t).unwrap();
        let rows = db.list_tracks(None, false).unwrap();
        assert_eq!(rows[0].title, "Custom Title");
        assert_eq!(rows[0].artist, "Custom Artist");
        assert_eq!(rows[0].album.as_deref(), Some("My Album"));
    }

    #[test]
    fn top_artists_normalizes_case_and_whitespace() {
        let db = Database::open_in_memory().unwrap();
        let mk = |id: &str, artist: &str| Track {
            id: id.into(),
            source: TrackSource::YouTube,
            title: "Song".into(),
            artist: artist.into(),
            album: None,
            duration_ms: 180_000,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        db.record_play(&mk("yt:1", "Hindia"), 60_000).unwrap();
        db.record_play(&mk("yt:2", "  hindia  "), 90_000).unwrap();
        db.record_play(&mk("yt:3", "Hindia"), 30_000).unwrap();
        let top = db.top_artists_stats(StatsPeriod::AllTime, None, Some(420));
        assert_eq!(top.len(), 1);
        assert_eq!(top[0].0, "Hindia");
        assert_eq!(top[0].1, 180_000);
        assert_eq!(top[0].2, 3);
    }

    #[test]
    fn stats_split_and_zero_ms_streak_filter() {
        let db = Database::open_in_memory().unwrap();
        let yt = Track {
            id: "yt:s1".into(),
            source: TrackSource::YouTube,
            title: "YT Track".into(),
            artist: "Art".into(),
            album: None,
            duration_ms: 100_000,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        let local = Track {
            id: "local:s2".into(),
            source: TrackSource::Local,
            title: "Local Track".into(),
            local_path: Some("/tmp/a.mp3".into()),
            ..yt.clone()
        };
        db.upsert_track(&local).unwrap();
        assert_eq!(db.get_track_by_id("local:s2").unwrap().local_path.as_deref(), Some("/tmp/a.mp3"));
        db.record_play(&yt, 120_000).unwrap();
        db.record_play(&local, 60_000).unwrap();
        db.record_play(&yt, 0).unwrap(); // ignored by listened_ms > 0
        let summary = db.list_stats(StatsPeriod::AllTime, None, Some(420)).unwrap();
        assert_eq!(summary.total_ms, 180_000);
        assert_eq!(summary.yt_ms, 120_000);
        assert_eq!(summary.local_ms, 60_000);
        assert_eq!(summary.streak_days, 1);
    }

    #[test]
    fn search_local_filters_offline_and_escapes_wildcards() {
        let db = Database::open_in_memory().unwrap();
        let yt_online = Track {
            id: "yt:online1".into(),
            source: TrackSource::YouTube,
            title: "Online 100%".into(),
            artist: "Web".into(),
            album: None,
            duration_ms: 100_000,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        let local = Track {
            id: "local:loc1".into(),
            source: TrackSource::Local,
            title: "Studio Demo".into(),
            artist: "Indie".into(),
            album: Some("Tape 1".into()),
            local_path: Some("/tmp/demo.mp3".into()),
            ..yt_online.clone()
        };
        db.upsert_track(&yt_online).unwrap();
        db.upsert_track(&local).unwrap();
        // Wildcard "%" must NOT match Studio Demo
        assert!(db.search_local("%").unwrap().is_empty());
        // Must find local by album and exclude un-downloaded YouTube
        let res = db.search_local("tape").unwrap();
        assert_eq!(res.len(), 1);
        assert_eq!(res[0].id, "local:loc1");
        assert!(db.search_local("Online").unwrap().is_empty());
    }
}
