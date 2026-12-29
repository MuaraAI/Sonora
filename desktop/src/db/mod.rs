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
            ",
        )?;
        let _ = self.conn.execute(
            "ALTER TABLE tracks ADD COLUMN has_custom_metadata INTEGER NOT NULL DEFAULT 0",
            [],
        );
        let _ = self
            .conn
            .execute("ALTER TABLE tracks ADD COLUMN downloaded_path TEXT", []);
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
        let volume = self
            .get_pref("volume")
            .and_then(|s| s.parse::<f32>().ok())
            .unwrap_or(0.85)
            .clamp(0.0, 1.0);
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
    ) -> Vec<(String, u64, u64)> {
        let now = Local::now();
        let since_ms: i64 = match period {
            StatsPeriod::Today => Local
                .with_ymd_and_hms(now.year(), now.month(), now.day(), 0, 0, 0)
                .single()
                .map(|dt| dt.timestamp_millis())
                .unwrap_or(0),
            StatsPeriod::Week => (now - chrono::Duration::days(7)).timestamp_millis(),
            StatsPeriod::Month => Local
                .with_ymd_and_hms(now.year(), now.month(), 1, 0, 0, 0)
                .single()
                .map(|dt| dt.timestamp_millis())
                .unwrap_or(0),
            StatsPeriod::AllTime => 0,
        };
        let src_clause = match source_filter {
            Some(s) => format!(" AND source = '{}'", s.as_str()),
            None => String::new(),
        };
        let sql = format!(
            "SELECT artist, SUM(listened_ms) as total, COUNT(*) as plays
             FROM listening_events
             WHERE started_at >= ?1{src_clause}
             GROUP BY artist
             ORDER BY total DESC
             LIMIT 8"
        );
        let Ok(mut stmt) = self.conn.prepare(&sql) else {
            return Vec::new();
        };
        stmt.query_map([since_ms], |r| {
            Ok((
                r.get::<_, String>(0)?,
                r.get::<_, i64>(1)?.max(0) as u64,
                r.get::<_, i64>(2)?.max(0) as u64,
            ))
        })
        .ok()
        .map(|rows| rows.flatten().collect())
        .unwrap_or_default()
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
            "SELECT id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at
             FROM tracks
             WHERE downloaded_path IS NOT NULL AND downloaded_path != ''
             ORDER BY added_at DESC",
        )?;
        let rows = stmt.query_map([], map_track_row)?;
        rows.collect()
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
               artwork_uri = COALESCE(excluded.artwork_uri, tracks.artwork_uri),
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
            "UPDATE tracks SET artwork_uri = ?1 WHERE id = ?2",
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
        if let Some(src) = filter_source {
            sql.push_str(&format!(" AND source = '{}'", src.as_str()));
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
        let rows = stmt.query_map([], map_track_row)?;
        rows.collect()
    }

    pub fn search_local(&self, query: &str) -> rusqlite::Result<Vec<Track>> {
        let q = format!("%{}%", query.trim());
        let mut stmt = self.conn.prepare(
            "SELECT id, source, title, artist, album, duration_ms, artwork_uri, local_path, is_liked, liked_at
             FROM tracks
             WHERE title LIKE ?1 COLLATE NOCASE OR artist LIKE ?1 COLLATE NOCASE
             ORDER BY added_at DESC LIMIT 50",
        )?;
        let rows = stmt.query_map([q], map_track_row)?;
        rows.collect()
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
        Ok(())
    }

    pub fn delete_track(&self, track_id: &str) -> rusqlite::Result<()> {
        self.conn
            .execute("DELETE FROM tracks WHERE id = ?1", [track_id])?;
        Ok(())
    }

    pub fn top_artists_for_discovery(&self) -> Vec<String> {
        let mut stmt = match self.conn.prepare(
            "SELECT artist FROM listening_events
             WHERE source = 'YOUTUBE'
             GROUP BY artist
             ORDER BY SUM(listened_ms) DESC
             LIMIT 6",
        ) {
            Ok(s) => s,
            Err(_) => return Vec::new(),
        };
        stmt.query_map([], |r| r.get::<_, String>(0))
            .ok()
            .map(|rows| rows.flatten().collect())
            .unwrap_or_default()
    }

    pub fn list_stats(
        &self,
        period: StatsPeriod,
        source_filter: Option<TrackSource>,
        tz_offset_min: Option<i32>,
    ) -> rusqlite::Result<(u64, u64, Vec<ListeningStat>)> {
        let now_utc = chrono::Utc::now();
        let since_ms: i64 = if let Some(offset_min) = tz_offset_min {
            let offset = chrono::FixedOffset::east_opt(offset_min * 60)
                .unwrap_or_else(|| chrono::FixedOffset::east_opt(0).unwrap());
            let now_tz = now_utc.with_timezone(&offset);
            match period {
                StatsPeriod::Today => offset
                    .with_ymd_and_hms(now_tz.year(), now_tz.month(), now_tz.day(), 0, 0, 0)
                    .single()
                    .map(|dt| dt.timestamp_millis())
                    .unwrap_or(0),
                StatsPeriod::Week => (now_tz - chrono::Duration::days(7)).timestamp_millis(),
                StatsPeriod::Month => offset
                    .with_ymd_and_hms(now_tz.year(), now_tz.month(), 1, 0, 0, 0)
                    .single()
                    .map(|dt| dt.timestamp_millis())
                    .unwrap_or(0),
                StatsPeriod::AllTime => 0,
            }
        } else {
            let now = Local::now();
            match period {
                StatsPeriod::Today => Local
                    .with_ymd_and_hms(now.year(), now.month(), now.day(), 0, 0, 0)
                    .single()
                    .map(|dt| dt.timestamp_millis())
                    .unwrap_or(0),
                StatsPeriod::Week => (now - chrono::Duration::days(7)).timestamp_millis(),
                StatsPeriod::Month => Local
                    .with_ymd_and_hms(now.year(), now.month(), 1, 0, 0, 0)
                    .single()
                    .map(|dt| dt.timestamp_millis())
                    .unwrap_or(0),
                StatsPeriod::AllTime => 0,
            }
        };
        let src_clause = match source_filter {
            Some(s) => format!(" AND source = '{}'", s.as_str()),
            None => String::new(),
        };
        let total_sql = format!(
            "SELECT COALESCE(SUM(listened_ms), 0) FROM listening_events WHERE started_at >= ?1{src_clause}"
        );
        let total_ms: i64 = self
            .conn
            .query_row(&total_sql, [since_ms], |r| r.get(0))
            .unwrap_or(0);
        let items_sql = format!(
            "SELECT track_id, title, artist, MAX(artwork_uri), SUM(listened_ms) as total, COUNT(*) as plays
             FROM listening_events
             WHERE started_at >= ?1{src_clause}
             GROUP BY track_id
             ORDER BY total DESC
             LIMIT 25"
        );
        let mut stmt = self.conn.prepare(&items_sql)?;
        let rows = stmt.query_map([since_ms], |r| {
            Ok(ListeningStat {
                track_id: r.get(0)?,
                title: r.get(1)?,
                artist: r.get(2)?,
                artwork_uri: r.get(3)?,
                total_ms: r.get::<_, i64>(4)?.max(0) as u64,
                play_count: r.get::<_, i64>(5)?.max(0) as u64,
            })
        })?;
        let stats: Vec<ListeningStat> = rows.collect::<rusqlite::Result<_>>()?;
        let streak_days = self.compute_streak_days(source_filter);
        Ok((total_ms.max(0) as u64, streak_days, stats))
    }

    fn compute_streak_days(&self, source_filter: Option<TrackSource>) -> u64 {
        let src_clause = match source_filter {
            Some(s) => format!(" WHERE source = '{}'", s.as_str()),
            None => String::new(),
        };
        let sql = format!("SELECT DISTINCT started_at FROM listening_events{src_clause}");
        let Ok(mut stmt) = self.conn.prepare(&sql) else {
            return 0;
        };
        let mut days = std::collections::HashSet::new();
        if let Ok(rows) = stmt.query_map([], |r| r.get::<_, i64>(0)) {
            for ts in rows.flatten() {
                if let Some(dt) = chrono::DateTime::from_timestamp_millis(ts) {
                    let local_dt = dt.with_timezone(&Local);
                    days.insert(local_dt.date_naive());
                }
            }
        }
        let mut streak = 0u64;
        let mut day = Local::now().date_naive();
        if !days.contains(&day) {
            day = day.pred_opt().unwrap_or(day);
        }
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
        let mut out = Vec::with_capacity(base.len());
        for (id, name, track_count) in base {
            let artworks = self.playlist_artworks(id);
            out.push(Playlist {
                id,
                name,
                track_count,
                artworks,
            });
        }
        Ok(out)
    }

    pub fn playlist_artworks(&self, playlist_id: i64) -> Vec<String> {
        let mut stmt = match self.conn.prepare(
            "SELECT DISTINCT t.artwork_uri
             FROM playlist_tracks pt
             JOIN tracks t ON t.id = pt.track_id
             WHERE pt.playlist_id = ?1 AND t.artwork_uri IS NOT NULL AND t.artwork_uri != ''
             ORDER BY pt.position ASC
             LIMIT 4",
        ) {
            Ok(s) => s,
            Err(_) => return Vec::new(),
        };
        stmt.query_map([playlist_id], |r| r.get::<_, String>(0))
            .ok()
            .map(|rows| rows.flatten().collect())
            .unwrap_or_default()
    }

    pub fn add_track_to_playlist(&self, playlist_id: i64, track: &Track) -> rusqlite::Result<()> {
        self.upsert_track(track)?;
        let next_pos: i64 = self
            .conn
            .query_row(
                "SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlist_id = ?1",
                [playlist_id],
                |r| r.get(0),
            )
            .unwrap_or(0);
        self.conn.execute(
            "INSERT OR IGNORE INTO playlist_tracks (playlist_id, track_id, position, repeat_count)
             VALUES (?1, ?2, ?3, 1)",
            params![playlist_id, track.id, next_pos],
        )?;
        Ok(())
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
        for (idx, entry) in entries.iter().enumerate() {
            self.conn.execute(
                "UPDATE playlist_tracks SET position = ?1 WHERE playlist_id = ?2 AND track_id = ?3",
                params![idx as i64, playlist_id, entry.track.id],
            )?;
        }
        Ok(())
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

fn now_ms() -> i64 {
    chrono::Utc::now().timestamp_millis()
}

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
}
