use crate::audio::cache::{
    clear_stream_cache, download_stream_cached, fetch_artwork_rgba, stream_cache_size_bytes,
};
use crate::audio::AudioEngine;
use crate::db::Database;
use crate::domain::lrc::{active_line_index, parse_lrc, LyricLine};
use crate::domain::models::{
    AudioQuality, ListeningStat, Playlist, PlaylistEntry, StatsPeriod, Track, TrackSource,
};
use crate::domain::queue::QueueManager;
use crate::remote::{lyrics, youtube};
use crate::scanner;
use crate::theme::{AppTheme, Language, Palette};
use crate::ui;
use iced::widget::image::Handle as ImageHandle;
use iced::{Element, Subscription, Task, Theme};
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::Duration;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NavTab {
    Home,
    Search,
    Library,
    Playlists,
    Stats,
    Settings,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LibraryFilter {
    All,
    Liked,
    History,
    Local,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RightPanel {
    None,
    Queue,
    Lyrics,
}

#[derive(Debug, Clone)]
pub enum Message {
    Navigate(NavTab),
    SetLibraryFilter(LibraryFilter),
    SearchInput(String),
    SubmitSearch,
    SuggestionsLoaded(String, Vec<String>),
    UseSuggestion(String),
    SearchFinished(Result<Vec<Track>, String>),
    PlayTrack {
        track: Track,
        queue: Vec<Track>,
        start_index: usize,
        repeat_counts: Vec<u8>,
    },
    StreamResolved {
        track_id: String,
        result: Result<PathBuf, String>,
    },
    TogglePlayPause,
    SkipNext,
    SkipPrevious,
    Seek(f32),
    VolumeChanged(f32),
    ToggleShuffle,
    CycleRepeat,
    TogglePanel(RightPanel),
    JumpToQueueIndex(usize),
    RemoveFromQueue(usize),
    ClearQueue,
    ToggleLike(Track),
    AddToQueue(Track),
    ArtworkLoaded {
        url: String,
        pixels: Option<(u32, u32, Vec<u8>)>,
    },
    LyricsLoaded {
        track_id: String,
        synced: Option<String>,
        plain: Option<String>,
    },
    SeekToMs(u64),
    PlaylistNameInput(String),
    CreatePlaylist,
    OpenPlaylist(Option<i64>),
    DeletePlaylist(i64),
    AddTrackToPlaylist(i64, Track),
    RemoveFromPlaylist(i64, String),
    MovePlaylistItem(i64, usize, usize),
    ChangePlaylistRepeat(i64, String, u8),
    PlayPlaylistEntry(usize),
    SetStatsPeriod(StatsPeriod),
    CycleTheme,
    ToggleLanguage,
    CycleQuality,
    FolderInput(String),
    AddFolder,
    RemoveFolder(usize),
    RescanFolders,
    ScanFinished(Vec<Track>),
    ClearCache,
    Tick,
    DismissStatus,
}

pub struct SonoraApp {
    pub db: Arc<Mutex<Database>>,
    pub http: reqwest::Client,
    pub audio: AudioEngine,
    pub queue: QueueManager,
    pub tab: NavTab,
    pub library_filter: LibraryFilter,
    pub right_panel: RightPanel,
    pub theme: AppTheme,
    pub lang: Language,
    pub quality: AudioQuality,
    pub volume: f32,
    pub user_hash_id: String,
    pub local_folders: Vec<String>,
    pub folder_input: String,
    pub cache_bytes: u64,
    pub search_query: String,
    pub suggestions: Vec<String>,
    pub search_results: Vec<Track>,
    pub local_search_results: Vec<Track>,
    pub is_searching: bool,
    pub is_loading_stream: bool,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub is_playing: bool,
    pub last_ended_seq: u64,
    pub session_accum_ms: u64,
    pub last_tick_ms: Option<u64>,
    pub tracks: Vec<Track>,
    pub history: Vec<Track>,
    pub playlists: Vec<Playlist>,
    pub active_playlist_id: Option<i64>,
    pub playlist_entries: Vec<PlaylistEntry>,
    pub playlist_name_input: String,
    pub stats_period: StatsPeriod,
    pub stats_total_ms: u64,
    pub stats_items: Vec<ListeningStat>,
    pub lyrics_track_id: Option<String>,
    pub lyrics_lines: Vec<LyricLine>,
    pub lyrics_loading: bool,
    pub artwork_cache: HashMap<String, ImageHandle>,
    pub artwork_inflight: HashSet<String>,
    pub status_message: Option<String>,
}

impl SonoraApp {
    pub fn boot() -> (Self, Task<Message>) {
        let (db, _db_path) = Database::open_default().expect("open sonora sqlite database");
        let prefs = db.load_prefs();
        let tracks = db.list_tracks(None, false).unwrap_or_default();
        let history = db.list_history(30).unwrap_or_default();
        let playlists = db.list_playlists().unwrap_or_default();
        let (stats_total_ms, stats_items) = db.list_stats(StatsPeriod::Week).unwrap_or_default();
        let audio = AudioEngine::spawn(prefs.volume);
        let cache_bytes = stream_cache_size_bytes();

        let mut app = Self {
            db: Arc::new(Mutex::new(db)),
            http: youtube::build_http_client(),
            audio,
            queue: QueueManager::default(),
            tab: NavTab::Home,
            library_filter: LibraryFilter::All,
            right_panel: RightPanel::None,
            theme: prefs.theme,
            lang: prefs.language,
            quality: prefs.audio_quality,
            volume: prefs.volume,
            user_hash_id: prefs.user_hash_id,
            local_folders: prefs.local_folders,
            folder_input: String::new(),
            cache_bytes,
            search_query: String::new(),
            suggestions: Vec::new(),
            search_results: Vec::new(),
            local_search_results: Vec::new(),
            is_searching: false,
            is_loading_stream: false,
            position_ms: 0,
            duration_ms: 0,
            is_playing: false,
            last_ended_seq: 0,
            session_accum_ms: 0,
            last_tick_ms: None,
            tracks,
            history,
            playlists,
            active_playlist_id: None,
            playlist_entries: Vec::new(),
            playlist_name_input: String::new(),
            stats_period: StatsPeriod::Week,
            stats_total_ms,
            stats_items,
            lyrics_track_id: None,
            lyrics_lines: Vec::new(),
            lyrics_loading: false,
            artwork_cache: HashMap::new(),
            artwork_inflight: HashSet::new(),
            status_message: None,
        };
        let initial_art = app.queue_visible_artworks();
        (app, initial_art)
    }

    pub fn title(&self) -> String {
        match self.queue.current() {
            Some(t) if self.is_playing => format!("{} — {} · Sonora", t.title, t.artist),
            _ => "Sonora".to_string(),
        }
    }

    pub fn iced_theme(&self) -> Theme {
        let p = Palette::for_theme(self.theme);
        Theme::custom(
            "Sonora".to_string(),
            iced::theme::Palette {
                background: p.bg,
                text: p.text,
                primary: p.accent,
                success: p.accent,
                warning: p.warn,
                danger: color_danger(),
            },
        )
    }

    pub fn subscription(&self) -> Subscription<Message> {
        iced::time::every(Duration::from_millis(250)).map(|_| Message::Tick)
    }

    pub fn update(&mut self, msg: Message) -> Task<Message> {
        match msg {
            Message::Navigate(tab) => {
                self.tab = tab;
                if tab == NavTab::Stats {
                    self.refresh_stats();
                } else if tab == NavTab::Library {
                    self.refresh_library();
                } else if tab == NavTab::Playlists {
                    self.refresh_playlists();
                }
                self.queue_visible_artworks()
            }
            Message::SetLibraryFilter(f) => {
                self.library_filter = f;
                self.refresh_library();
                self.queue_visible_artworks()
            }
            Message::SearchInput(q) => {
                self.search_query = q.clone();
                if let Ok(db) = self.db.lock() {
                    self.local_search_results = if q.trim().is_empty() {
                        Vec::new()
                    } else {
                        db.search_local(&q).unwrap_or_default()
                    };
                }
                if q.trim().len() >= 2 {
                    let client = self.http.clone();
                    let query = q.clone();
                    return Task::perform(
                        async move { (query.clone(), youtube::fetch_suggestions(&client, &query).await) },
                        |(orig, items)| Message::SuggestionsLoaded(orig, items),
                    );
                } else {
                    self.suggestions.clear();
                }
                Task::none()
            }
            Message::SuggestionsLoaded(orig, items) => {
                if self.search_query == orig {
                    self.suggestions = items;
                }
                Task::none()
            }
            Message::UseSuggestion(s) => {
                self.search_query = s;
                self.suggestions.clear();
                self.run_search()
            }
            Message::SubmitSearch => {
                self.suggestions.clear();
                self.run_search()
            }
            Message::SearchFinished(res) => {
                self.is_searching = false;
                match res {
                    Ok(items) => {
                        self.search_results = items;
                        self.status_message = None;
                        return self.queue_visible_artworks();
                    }
                    Err(err) => {
                        self.status_message = Some(err);
                    }
                }
                Task::none()
            }
            Message::PlayTrack {
                track,
                queue,
                start_index,
                repeat_counts,
            } => {
                self.flush_session();
                self.queue.set_queue(queue, start_index, repeat_counts);
                self.start_current_track(track)
            }
            Message::StreamResolved { track_id, result } => {
                let current_id = self.queue.current().map(|t| t.id.as_str());
                if current_id != Some(track_id.as_str()) {
                    return Task::none();
                }
                self.is_loading_stream = false;
                self.cache_bytes = stream_cache_size_bytes();
                match result {
                    Ok(path) => {
                        self.audio.play_file(path, 0);
                        self.status_message = None;
                    }
                    Err(err) => {
                        self.is_playing = false;
                        self.status_message = Some(err);
                    }
                }
                Task::none()
            }
            Message::TogglePlayPause => {
                if self.queue.current().is_none() {
                    return Task::none();
                }
                if self.is_playing {
                    self.flush_session();
                    self.audio.pause();
                    self.is_playing = false;
                } else {
                    self.audio.resume();
                    self.is_playing = true;
                }
                Task::none()
            }
            Message::SkipNext => {
                self.flush_session();
                if let Some(next) = self.queue.next(false).cloned() {
                    return self.start_current_track(next);
                }
                Task::none()
            }
            Message::SkipPrevious => {
                if self.position_ms > 3500 {
                    self.audio.seek(0);
                    self.position_ms = 0;
                    return Task::none();
                }
                self.flush_session();
                if let Some(prev) = self.queue.previous().cloned() {
                    return self.start_current_track(prev);
                }
                Task::none()
            }
            Message::Seek(val) => {
                let target = val.max(0.0) as u64;
                self.position_ms = target;
                self.audio.seek(target);
                Task::none()
            }
            Message::SeekToMs(ms) => {
                self.position_ms = ms;
                self.audio.seek(ms);
                Task::none()
            }
            Message::VolumeChanged(v) => {
                let clamped = v.clamp(0.0, 1.0);
                self.volume = clamped;
                self.audio.set_volume(clamped);
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("volume", &format!("{clamped:.2}"));
                }
                Task::none()
            }
            Message::ToggleShuffle => {
                self.queue.shuffle = !self.queue.shuffle;
                Task::none()
            }
            Message::CycleRepeat => {
                self.queue.repeat_mode = self.queue.repeat_mode.next();
                Task::none()
            }
            Message::TogglePanel(panel) => {
                self.right_panel = if self.right_panel == panel {
                    RightPanel::None
                } else {
                    panel
                };
                if self.right_panel == RightPanel::Lyrics {
                    return self.ensure_lyrics_loaded();
                }
                Task::none()
            }
            Message::JumpToQueueIndex(idx) => {
                self.flush_session();
                if let Some(track) = self.queue.skip_to(idx).cloned() {
                    return self.start_current_track(track);
                }
                Task::none()
            }
            Message::RemoveFromQueue(idx) => {
                let removing_current = self.queue.current_index == Some(idx);
                self.queue.remove_at(idx);
                if removing_current {
                    self.flush_session();
                    self.audio.stop();
                    if let Some(next) = self.queue.current().cloned() {
                        return self.start_current_track(next);
                    }
                    self.is_playing = false;
                    self.position_ms = 0;
                    self.duration_ms = 0;
                }
                Task::none()
            }
            Message::ClearQueue => {
                self.flush_session();
                self.audio.stop();
                self.queue.clear();
                self.is_playing = false;
                self.position_ms = 0;
                self.duration_ms = 0;
                Task::none()
            }
            Message::ToggleLike(track) => {
                let new_liked = self
                    .db
                    .lock()
                    .ok()
                    .and_then(|db| db.toggle_like(&track).ok());
                if let Some(liked) = new_liked {
                    self.sync_like_flag(&track.id, liked);
                }
                self.refresh_library();
                Task::none()
            }
            Message::AddToQueue(track) => {
                let was_empty = self.queue.items.is_empty();
                self.queue.add_to_end(track.clone());
                if was_empty {
                    return self.start_current_track(track);
                }
                self.status_message = Some(format!("Queued: {}", track.title));
                Task::none()
            }
            Message::ArtworkLoaded { url, pixels } => {
                self.artwork_inflight.remove(&url);
                if let Some((w, h, rgba)) = pixels {
                    if self.artwork_cache.len() >= 120 {
                        if let Some(first_key) = self.artwork_cache.keys().next().cloned() {
                            self.artwork_cache.remove(&first_key);
                        }
                    }
                    self.artwork_cache.insert(url, ImageHandle::from_rgba(w, h, rgba));
                }
                Task::none()
            }
            Message::LyricsLoaded {
                track_id,
                synced,
                plain,
            } => {
                if let Ok(db) = self.db.lock() {
                    if synced.is_some() || plain.is_some() {
                        let _ = db.save_cached_lyrics(
                            &track_id,
                            synced.as_deref(),
                            plain.as_deref(),
                        );
                    }
                }
                if self.lyrics_track_id.as_deref() == Some(track_id.as_str()) {
                    self.lyrics_loading = false;
                    let raw = synced.or(plain).unwrap_or_default();
                    self.lyrics_lines = parse_lrc(&raw);
                }
                Task::none()
            }
            Message::PlaylistNameInput(v) => {
                self.playlist_name_input = v;
                Task::none()
            }
            Message::CreatePlaylist => {
                let name = self.playlist_name_input.trim().to_string();
                if !name.is_empty() {
                    if let Ok(db) = self.db.lock() {
                        if let Ok(id) = db.create_playlist(&name) {
                            self.playlist_name_input.clear();
                            self.active_playlist_id = Some(id);
                        }
                    }
                    self.refresh_playlists();
                    self.refresh_active_playlist();
                }
                Task::none()
            }
            Message::OpenPlaylist(id) => {
                self.active_playlist_id = id;
                self.refresh_active_playlist();
                self.queue_visible_artworks()
            }
            Message::DeletePlaylist(id) => {
                if let Ok(db) = self.db.lock() {
                    let _ = db.delete_playlist(id);
                }
                if self.active_playlist_id == Some(id) {
                    self.active_playlist_id = None;
                    self.playlist_entries.clear();
                }
                self.refresh_playlists();
                Task::none()
            }
            Message::AddTrackToPlaylist(pid, track) => {
                if let Ok(db) = self.db.lock() {
                    let _ = db.add_track_to_playlist(pid, &track);
                }
                self.refresh_playlists();
                if self.active_playlist_id == Some(pid) {
                    self.refresh_active_playlist();
                }
                self.status_message = Some(format!("Added \"{}\" to playlist", track.title));
                Task::none()
            }
            Message::RemoveFromPlaylist(pid, track_id) => {
                if let Ok(db) = self.db.lock() {
                    let _ = db.remove_from_playlist(pid, &track_id);
                }
                self.refresh_playlists();
                self.refresh_active_playlist();
                Task::none()
            }
            Message::MovePlaylistItem(pid, from, to) => {
                if let Ok(db) = self.db.lock() {
                    let _ = db.move_playlist_track(pid, from, to);
                }
                self.refresh_active_playlist();
                Task::none()
            }
            Message::ChangePlaylistRepeat(pid, track_id, count) => {
                let clamped = count.clamp(1, 20);
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_playlist_repeat(pid, &track_id, clamped);
                }
                self.refresh_active_playlist();
                Task::none()
            }
            Message::PlayPlaylistEntry(idx) => {
                if let Some(entry) = self.playlist_entries.get(idx).cloned() {
                    let tracks: Vec<Track> =
                        self.playlist_entries.iter().map(|e| e.track.clone()).collect();
                    let repeats: Vec<u8> =
                        self.playlist_entries.iter().map(|e| e.repeat_count).collect();
                    self.flush_session();
                    self.queue.set_queue(tracks, idx, repeats);
                    return self.start_current_track(entry.track);
                }
                Task::none()
            }
            Message::SetStatsPeriod(p) => {
                self.stats_period = p;
                self.refresh_stats();
                self.queue_visible_artworks()
            }
            Message::CycleTheme => {
                self.theme = self.theme.next();
                if let Ok(db) = self.db.lock() {
                    let val = match self.theme {
                        AppTheme::Dark => "Dark",
                        AppTheme::Amoled => "Amoled",
                        AppTheme::Light => "Light",
                    };
                    let _ = db.set_pref("theme", val);
                }
                Task::none()
            }
            Message::ToggleLanguage => {
                self.lang = self.lang.toggle();
                if let Ok(db) = self.db.lock() {
                    let val = match self.lang {
                        Language::En => "En",
                        Language::Id => "Id",
                    };
                    let _ = db.set_pref("language", val);
                }
                Task::none()
            }
            Message::CycleQuality => {
                self.quality = self.quality.next();
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("audio_quality", self.quality.as_str());
                }
                Task::none()
            }
            Message::FolderInput(v) => {
                self.folder_input = v;
                Task::none()
            }
            Message::AddFolder => {
                let raw = self.folder_input.trim().to_string();
                if !raw.is_empty() && !self.local_folders.contains(&raw) {
                    self.local_folders.push(raw);
                    self.folder_input.clear();
                    if let Ok(db) = self.db.lock() {
                        let _ = db.save_folders(&self.local_folders);
                    }
                    return self.trigger_scan();
                }
                Task::none()
            }
            Message::RemoveFolder(idx) => {
                if idx < self.local_folders.len() {
                    self.local_folders.remove(idx);
                    if let Ok(db) = self.db.lock() {
                        let _ = db.save_folders(&self.local_folders);
                    }
                }
                Task::none()
            }
            Message::RescanFolders => self.trigger_scan(),
            Message::ScanFinished(found) => {
                let count = found.len();
                if let Ok(db) = self.db.lock() {
                    for t in &found {
                        let _ = db.upsert_track(t);
                    }
                }
                self.refresh_library();
                self.status_message = Some(format!("Scanned {count} local audio files"));
                Task::none()
            }
            Message::ClearCache => {
                clear_stream_cache();
                self.cache_bytes = 0;
                self.status_message = Some("Stream cache cleared".to_string());
                Task::none()
            }
            Message::Tick => {
                let snap = self.audio.snapshot();
                if let Some(err) = snap.error {
                    if self.is_playing {
                        self.status_message = Some(err);
                    }
                }
                self.is_playing = snap.is_playing;
                self.position_ms = snap.position_ms;
                if snap.duration_ms > 0 {
                    self.duration_ms = snap.duration_ms;
                }
                if self.is_playing {
                    self.session_accum_ms += 250;
                }
                self.last_tick_ms = Some(snap.position_ms);

                if snap.ended_seq != self.last_ended_seq {
                    self.last_ended_seq = snap.ended_seq;
                    self.flush_session();
                    if let Some(next) = self.queue.next(true).cloned() {
                        return self.start_current_track(next);
                    }
                }
                Task::none()
            }
            Message::DismissStatus => {
                self.status_message = None;
                Task::none()
            }
        }
    }

    pub fn view(&self) -> Element<'_, Message> {
        ui::render_root(self)
    }

    pub fn active_lyric_index(&self) -> Option<usize> {
        active_line_index(&self.lyrics_lines, self.position_ms)
    }

    fn run_search(&mut self) -> Task<Message> {
        let q = self.search_query.trim().to_string();
        if q.is_empty() {
            return Task::none();
        }
        self.tab = NavTab::Search;
        self.is_searching = true;
        let client = self.http.clone();
        Task::perform(
            async move { youtube::search(&client, &q, 18).await },
            Message::SearchFinished,
        )
    }

    fn trigger_scan(&self) -> Task<Message> {
        let folders = self.local_folders.clone();
        Task::perform(
            async move { tokio::task::spawn_blocking(move || scanner::scan_folders(&folders)).await.unwrap_or_default() },
            Message::ScanFinished,
        )
    }

    fn start_current_track(&mut self, track: Track) -> Task<Message> {
        if let Ok(db) = self.db.lock() {
            let _ = db.upsert_track(&track);
        }
        self.duration_ms = track.duration_ms;
        self.position_ms = 0;
        self.session_accum_ms = 0;
        self.status_message = None;

        let art_task = self.queue_visible_artworks();
        let lyrics_task = if self.right_panel == RightPanel::Lyrics {
            self.ensure_lyrics_loaded()
        } else {
            self.lyrics_track_id = None;
            self.lyrics_lines.clear();
            Task::none()
        };

        let play_task = if let Some(path) = track.local_path.clone() {
            self.is_loading_stream = false;
            self.audio.play_file(PathBuf::from(path), 0);
            Task::none()
        } else if let Some(vid) = track.video_id().map(String::from) {
            self.is_loading_stream = true;
            let client = self.http.clone();
            let quality = self.quality;
            let track_id = track.id.clone();
            let cache_id = format!("{vid}|{}", quality.as_str());
            Task::perform(
                async move {
                    let stream = youtube::extract_audio(&client, &vid, quality).await?;
                    let path = download_stream_cached(
                        &client,
                        &cache_id,
                        &stream.stream_url,
                        &stream.user_agent,
                        &stream.ext,
                    )
                    .await
                    .map_err(|e| youtube::friendly_playback_error(&e))?;
                    Ok(path)
                },
                move |result| Message::StreamResolved { track_id, result },
            )
        } else {
            self.status_message = Some("Unsupported track source".to_string());
            Task::none()
        };

        Task::batch([art_task, lyrics_task, play_task])
    }

    fn ensure_lyrics_loaded(&mut self) -> Task<Message> {
        let Some(track) = self.queue.current().cloned() else {
            return Task::none();
        };
        if self.lyrics_track_id.as_deref() == Some(track.id.as_str())
            && (!self.lyrics_lines.is_empty() || self.lyrics_loading)
        {
            return Task::none();
        }
        self.lyrics_track_id = Some(track.id.clone());
        self.lyrics_lines.clear();

        if let Ok(db) = self.db.lock() {
            if let Some((synced, plain)) = db.get_cached_lyrics(&track.id) {
                let raw = synced.or(plain).unwrap_or_default();
                if !raw.is_empty() {
                    self.lyrics_lines = parse_lrc(&raw);
                    self.lyrics_loading = false;
                    return Task::none();
                }
            }
        }

        self.lyrics_loading = true;
        let client = self.http.clone();
        let tid = track.id.clone();
        let title = track.title.clone();
        let artist = track.artist.clone();
        let dur_sec = track.duration_ms / 1000;
        let vid = track.video_id().map(String::from);
        Task::perform(
            async move {
                let found = lyrics::fetch_lyrics(&client, &title, &artist, dur_sec, vid.as_deref()).await;
                let (synced, plain) = found.unwrap_or((None, None));
                (tid, synced, plain)
            },
            |(track_id, synced, plain)| Message::LyricsLoaded {
                track_id,
                synced,
                plain,
            },
        )
    }

    fn flush_session(&mut self) {
        let ms = self.session_accum_ms;
        self.session_accum_ms = 0;
        if ms >= 1000 {
            if let Some(track) = self.queue.current().cloned() {
                if let Ok(db) = self.db.lock() {
                    let _ = db.record_play(&track, ms);
                }
                self.history = self
                    .db
                    .lock()
                    .ok()
                    .and_then(|db| db.list_history(30).ok())
                    .unwrap_or_default();
            }
        }
    }

    fn sync_like_flag(&mut self, id: &str, liked: bool) {
        for t in self.search_results.iter_mut() {
            if t.id == id {
                t.is_liked = liked;
            }
        }
        for t in self.local_search_results.iter_mut() {
            if t.id == id {
                t.is_liked = liked;
            }
        }
        for t in self.tracks.iter_mut() {
            if t.id == id {
                t.is_liked = liked;
            }
        }
        for t in self.queue.items.iter_mut() {
            if t.id == id {
                t.is_liked = liked;
            }
        }
        for e in self.playlist_entries.iter_mut() {
            if e.track.id == id {
                e.track.is_liked = liked;
            }
        }
    }

    fn refresh_library(&mut self) {
        if let Ok(db) = self.db.lock() {
            self.tracks = match self.library_filter {
                LibraryFilter::All => db.list_tracks(None, false).unwrap_or_default(),
                LibraryFilter::Liked => db.list_tracks(None, true).unwrap_or_default(),
                LibraryFilter::History => db.list_history(50).unwrap_or_default(),
                LibraryFilter::Local => db.list_tracks(Some(TrackSource::Local), false).unwrap_or_default(),
            };
            self.history = db.list_history(30).unwrap_or_default();
        }
    }

    fn refresh_playlists(&mut self) {
        if let Ok(db) = self.db.lock() {
            self.playlists = db.list_playlists().unwrap_or_default();
        }
    }

    fn refresh_active_playlist(&mut self) {
        if let Some(pid) = self.active_playlist_id {
            if let Ok(db) = self.db.lock() {
                self.playlist_entries = db.list_playlist_entries(pid).unwrap_or_default();
            }
        } else {
            self.playlist_entries.clear();
        }
    }

    fn refresh_stats(&mut self) {
        if let Ok(db) = self.db.lock() {
            let (total, items) = db.list_stats(self.stats_period).unwrap_or_default();
            self.stats_total_ms = total;
            self.stats_items = items;
        }
    }

    fn queue_visible_artworks(&mut self) -> Task<Message> {
        let mut urls = Vec::new();
        let push_opt = |u: &Option<String>, list: &mut Vec<String>| {
            if let Some(s) = u.as_deref() {
                if s.starts_with("https://") {
                    list.push(s.to_string());
                }
            }
        };
        if let Some(cur) = self.queue.current() {
            push_opt(&cur.artwork_uri, &mut urls);
        }
        for t in self.search_results.iter().take(18) {
            push_opt(&t.artwork_uri, &mut urls);
        }
        for t in self.tracks.iter().take(24) {
            push_opt(&t.artwork_uri, &mut urls);
        }
        for t in self.history.iter().take(18) {
            push_opt(&t.artwork_uri, &mut urls);
        }
        for e in self.playlist_entries.iter().take(24) {
            push_opt(&e.track.artwork_uri, &mut urls);
        }
        for s in self.stats_items.iter().take(20) {
            push_opt(&s.artwork_uri, &mut urls);
        }

        let mut tasks = Vec::new();
        for url in urls {
            if self.artwork_cache.contains_key(&url) || self.artwork_inflight.contains(&url) {
                continue;
            }
            if tasks.len() >= 12 {
                break;
            }
            self.artwork_inflight.insert(url.clone());
            let client = self.http.clone();
            tasks.push(Task::perform(
                async move {
                    let pixels = fetch_artwork_rgba(&client, &url).await;
                    (url, pixels)
                },
                |(url, pixels)| Message::ArtworkLoaded { url, pixels },
            ));
        }
        if tasks.is_empty() {
            Task::none()
        } else {
            Task::batch(tasks)
        }
    }
}

fn color_danger() -> iced::Color {
    iced::color!(0xE5484D)
}
