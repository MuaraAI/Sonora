use crate::audio::cache::{
    clear_all_downloads, clear_stream_cache, download_hls_cached, download_stream_cached,
    downloads_size_bytes, fetch_artwork_rgba, fetch_hero_artwork_rgba, save_offline_copy,
    stream_cache_size_bytes,
};
use crate::audio::eq::{EqPreset, EqSettings};
use crate::audio::AudioEngine;
use crate::db::Database;
use crate::discord_rpc::{DiscordRpc, PresenceTrack};
use crate::ipc::{IpcCommand, IpcSnapshot, RunningIpcServer};
use crate::sync::{self, PairingBundle, PlayerSnapshot, RemoteControlCmd, RunningSyncServer};
use crate::db::SyncPeerRecord;
use crate::domain::discovery::{build_discovery_queries, filter_single_tracks};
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
use rand::seq::SliceRandom;
use std::collections::{HashMap, HashSet, VecDeque};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::Duration;

const ARTWORK_CACHE_CAP: usize = 64;
const MAX_CONCURRENT_DOWNLOADS: usize = 3;
const MAX_NAV_BACK: usize = 24;
pub const MAX_LIBRARY_VISIBLE_ROWS: usize = 250;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum QueueSource {
    HomeHistory,
    HomeDiscovery,
    SearchFallback,
    SearchLocal,
    SearchYouTube,
    LibraryFiltered,
    ArtistTracks,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NavTab {
    Home,
    Search,
    Library,
    Playlists,
    Stats,
    Settings,
    NowPlaying,
    ArtistDetail,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LibraryFilter {
    All,
    Liked,
    History,
    Downloads,
    Local,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LibrarySort {
    Recent,
    Title,
    Artist,
}

impl LibrarySort {
    pub fn next(self) -> Self {
        match self {
            Self::Recent => Self::Title,
            Self::Title => Self::Artist,
            Self::Artist => Self::Recent,
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::Recent => "Recent",
            Self::Title => "A–Z",
            Self::Artist => "Artist",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RightPanel {
    None,
    Queue,
    Lyrics,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum StatsSourceFilter {
    All,
    YouTube,
    Local,
}

#[derive(Debug, Clone)]
pub enum Message {
    Navigate(NavTab),
    NavBack,
    NavForward,
    ToggleSidebar(bool),
    ToggleEqModal,
    OpenTrackMenu(Option<Track>),
    CloseModals,
    Noop,
    LibrarySearchInput(String),
    ToggleMute,
    CopyUserId,
    UserIdCopied(bool),
    OpenNowPlaying,
    CloseNowPlaying,
    SetLibraryFilter(LibraryFilter),
    CycleLibrarySort,
    ToggleLibraryGrid,
    RefreshDiscovery,
    SetHomeGenre(Option<String>),
    DiscoveryLoaded {
        seq: u64,
        result: Result<Vec<Track>, String>,
    },
    OpenArtist(String, Option<String>),
    ArtistTracksLoaded {
        seq: u64,
        name: String,
        result: Result<Vec<Track>, String>,
    },
    RetryArtist,
    ShuffleArtistTracks,
    CloseArtist,
    OpenEditTrack(Option<Track>),
    EditTitleInput(String),
    EditArtistInput(String),
    EditAlbumInput(String),
    SaveEditTrack,
    SearchInput(String),
    ClearSearchInput,
    SubmitSearch,
    SuggestionsLoaded {
        seq: u64,
        orig: String,
        items: Vec<String>,
    },
    UseSuggestion(String),
    SearchFinished {
        seq: u64,
        result: Result<Vec<Track>, String>,
    },
    PlayTrackById(String),
    PlayFromContext {
        source: QueueSource,
        index: usize,
    },
    StreamResolved {
        seq: u64,
        track_id: String,
        client_name: String,
        result: Result<PathBuf, String>,
    },
    TogglePlayPause,
    SkipNext,
    SkipPrevious,
    Seek(f32),
    VolumeChanged(f32),
    VolumeStep(f32),
    ToggleShuffle,
    CycleRepeat,
    CycleSpeed,
    CycleSleepTimer,
    TogglePanel(RightPanel),
    JumpToQueueIndex(usize),
    MoveQueueItem(usize, usize),
    RemoveFromQueue(usize),
    UndoQueueRemove,
    ClearQueue,
    ToggleLike(Track),
    PlayNext(Track),
    AddToQueue(Track),
    DeleteLibraryTrack(String),
    ConfirmDeleteTrack(String),
    CancelConfirmDeleteTrack,
    ToggleSelectMode,
    ToggleSelectAll,
    ToggleSelectTrack(String),
    BulkLikeSelected,
    RequestBulkDelete,
    CancelBulkDelete,
    BulkDeleteSelected,
    CycleTimezone,
    ToggleCardPreview,
    SetCardFormat(crate::share_card::CardFormat),
    ToggleCardTopN,
    CycleCardBackdrop,
    ToggleCardShowId,
    ToggleCardShowData,
    SaveWrappedPreview,
    OpenPlaylistPicker(Option<Track>),
    ArtworkLoaded {
        url: String,
        pixels: Option<(u32, u32, Vec<u8>)>,
    },
    HeroArtworkLoaded {
        key: String,
        pixels: Option<(u32, u32, Vec<u8>)>,
    },
    LyricsLoaded {
        track_id: String,
        synced: Option<String>,
        plain: Option<String>,
    },
    AutoplayLoaded {
        seq: u64,
        items: Vec<Track>,
    },
    SeekToMs(u64),
    PlaylistNameInput(String),
    PlaylistRenameInput(String),
    OpenNewPlaylist,
    OpenImportModal,
    CloseImportModal,
    ImportUrlInput(String),
    ImportFromUrl,
    PickImportFile,
    ImportFilePicked(Option<String>),
    ImportFinished(Result<crate::importer::ImportSummary, String>),
    CreatePlaylist,
    RenameActivePlaylist,
    OpenPlaylist(Option<i64>),
    DeletePlaylist(i64),
    ConfirmDeletePlaylist(i64),
    CancelConfirmDelete,
    TogglePinPlaylist(i64),
    AddTrackToPlaylist(i64, Track),
    RemoveFromPlaylist(i64, String),
    UndoPlaylistRemove,
    DownloadPlaylistAll,
    RemoveSingleDownload(String),
    ClearSearchHistory,
    ResetDataUsage,
    PrefetchNextDone,
    CycleMinDurationSec,
    PickProfileAvatar,
    ProfileAvatarPicked(Option<String>),
    PickTrackCover,
    TrackCoverPicked(Option<String>),
    MovePlaylistItem(i64, usize, usize),
    ChangePlaylistRepeat(i64, String, u8),
    PlayPlaylistEntry { index: usize, shuffle: bool },
    SetStatsPeriod(StatsPeriod),
    SetStatsSource(StatsSourceFilter),
    CycleTheme,
    ToggleLanguage,
    CycleQuality,
    ToggleAutoplay,
    ToggleOfflineMode,
    ToggleDiscordRpc,
    ProfileNameInput(String),
    FolderInput(String),
    AddFolder,
    BrowseFolder,
    FolderPicked(Option<String>),
    AddDefaultMusicFolder,
    RemoveFolder(usize),
    CycleMinSizeKb,
    ExcludeInput(String),
    AddExcludedFolder,
    RemoveExcludedFolder(usize),
    RescanFolders,
    ScanFinished(Vec<Track>),
    ClearCache,
    DownloadTrackOffline(Track),
    OfflineDownloadDone {
        epoch: u64,
        track_id: String,
        result: Result<PathBuf, String>,
    },
    ClearDownloads,
    ToggleEqEnabled,
    SelectEqPreset(EqPreset),
    SetEqBand(usize, f32),
    BackupPassphraseInput(String),
    BackupPathInput(String),
    ExportBackup,
    ImportBackup,
    OpenUrl(&'static str),
    OpenLatestRelease,
    RequestClearAction(&'static str),
    ConfirmClearAction,
    CancelClearAction,
    CheckUpdates,
    UpdateCheckFinished {
        silent: bool,
        result: Result<(String, String, Option<String>), String>,
    },
    DismissUpdateModal,
    DismissWhatsNew,
    ToggleRomanizeLyrics,
    ExportLyricCard,
    BootSizesReady {
        cache_bytes: u64,
        downloads_bytes: u64,
    },
    CardPreviewReady {
        seq: u64,
        pixels: (u32, u32, Vec<u8>),
    },
    ToggleLanSync,
    ToggleAiControl,
    ToggleSyncQr,
    SyncServerStarted(Result<SyncStartPayload, String>),
    RegenerateSyncPin,
    CopySyncUri,
    RevokeSyncPeer(String),
    Tick,
    AnimTick,
    DismissStatus,
    StartSidebarResize,
    SidebarResizeMove(f32),
    EndSidebarResize,
}

#[derive(Clone)]
pub struct SyncStartPayload {
    pub server: Arc<Mutex<Option<RunningSyncServer>>>,
    pub bundle: PairingBundle,
    pub qr_png: Option<Vec<u8>>,
}

impl std::fmt::Debug for SyncStartPayload {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("SyncStartPayload")
            .field("port", &self.bundle.port)
            .finish()
    }
}

pub struct SonoraApp {
    pub db: Arc<Mutex<Database>>,
    pub http: reqwest::Client,
    pub audio: AudioEngine,
    pub discord_rpc: DiscordRpc,
    pub queue: QueueManager,
    pub tab: NavTab,
    pub prev_tab: NavTab,
    pub nav_back: Vec<NavTab>,
    pub nav_forward: Vec<NavTab>,
    pub sidebar_collapsed: Option<bool>,
    pub sidebar_width: f32,
    pub is_resizing_sidebar: bool,
    pub eq_modal_open: bool,
    pub menu_track: Option<Track>,
    pub library_search: String,
    pub muted: bool,
    pub prev_volume: f32,
    pub library_filter: LibraryFilter,
    pub library_sort: LibrarySort,
    pub library_grid: bool,
    pub right_panel: RightPanel,
    pub theme: AppTheme,
    pub lang: Language,
    pub quality: AudioQuality,
    pub volume: f32,
    pub speed: f32,
    pub sleep_remaining_sec: Option<u64>,
    pub sleep_end_of_track: bool,
    pub user_hash_id: String,
    pub user_number_id: String,
    pub data_usage_bytes: u64,
    pub search_history: Vec<String>,
    pub pinned_playlist_ids: Vec<i64>,
    pub last_removed_playlist: Option<(i64, Track, i64, u8)>,
    pub confirm_delete_playlist: Option<i64>,
    pub confirm_clear_action: Option<&'static str>,
    pub confirm_delete_track: Option<String>,
    pub select_mode: bool,
    pub selected_track_ids: HashSet<String>,
    pub confirm_bulk_delete: bool,
    pub downloaded_ids: HashSet<String>,
    pub downloads_epoch: u64,
    pub downloads_epoch_atomic: Arc<std::sync::atomic::AtomicU64>,
    pub artist_seq: u64,
    pub artist_error: Option<String>,
    pub timezone_offset_min: Option<i32>,
    pub card_preview_open: bool,
    pub card_format: crate::share_card::CardFormat,
    pub card_top_n: usize,
    pub card_backdrop: crate::share_card::CardBackdrop,
    pub card_show_id: bool,
    pub card_show_data: bool,
    pub card_preview_handle: Option<ImageHandle>,
    pub card_preview_seq: u64,
    pub anim_phase: f32,
    pub audio_level: f32,
    pub stats_top_artists: Vec<(String, u64, u64)>,
    pub prefetched_for_track_id: Option<String>,
    pub profile_name: String,
    pub autoplay_enabled: bool,
    pub offline_mode: bool,
    pub local_folders: Vec<String>,
    pub folder_input: String,
    pub min_size_kb: u64,
    pub min_duration_sec: u64,
    pub excluded_folders: Vec<String>,
    pub exclude_input: String,
    pub profile_avatar_uri: Option<String>,
    pub cache_bytes: u64,
    pub downloads_bytes: u64,
    pub eq: EqSettings,
    pub downloading_ids: HashSet<String>,
    pub pending_downloads: VecDeque<Track>,
    pub backup_passphrase: String,
    pub backup_path: String,
    pub update_status: Option<String>,
    pub update_tag: Option<String>,
    pub dismissed_update_tag: Option<String>,
    pub latest_release_url: Option<String>,
    pub latest_release_notes: Option<String>,
    pub show_update_modal: bool,
    pub show_whats_new: bool,
    pub show_import_modal: bool,
    pub import_url_input: String,
    pub is_importing: bool,
    pub search_query: String,
    pub search_seq: u64,
    pub search_suggest_seq: u64,
    pub search_error: Option<String>,
    pub suggestions: Vec<String>,
    pub search_results: Vec<Track>,
    pub local_search_results: Vec<Track>,
    pub discovery_tracks: Vec<Track>,
    pub discovery_loading: bool,
    pub discovery_seq: u64,
    pub discovery_error: Option<String>,
    pub discord_rpc_enabled: bool,
    pub sync_enabled: bool,
    pub show_sync_qr: bool,
    pub sync_server: Option<Arc<Mutex<Option<RunningSyncServer>>>>,
    pub sync_bundle: Option<PairingBundle>,
    pub sync_qr_handle: Option<iced::widget::image::Handle>,
    pub sync_peers: Vec<SyncPeerRecord>,
    pub sync_error: Option<String>,
    pub ai_control_enabled: bool,
    pub ipc_server: Option<RunningIpcServer>,
    pub ipc_error: Option<String>,
    pub home_genre: Option<String>,
    pub last_scrolled_lyric: Option<usize>,
    pub offline_count: usize,
    pub local_count: usize,
    pub is_searching: bool,
    pub is_loading_stream: bool,
    pub pending_audio_start: bool,
    pub stream_seq: u64,
    pub autoplay_seq: u64,
    pub last_error_seq: u64,
    pub active_stream_client: Option<String>,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub is_playing: bool,
    pub last_ended_seq: u64,
    pub session_accum_ms: u64,
    pub sleep_accum_ms: u64,
    pub last_discord_key: Option<(String, bool, u64)>,
    pub last_removed_queue: Option<(usize, Track, u8)>,
    pub picker_track: Option<Track>,
    pub edit_track_id: Option<String>,
    pub edit_title: String,
    pub edit_artist: String,
    pub edit_album: String,
    pub active_artist: String,
    pub active_artist_avatar: Option<String>,
    pub artist_tracks: Vec<Track>,
    pub artist_loading: bool,
    pub tracks: Vec<Track>,
    pub history: Vec<Track>,
    pub playlists: Vec<Playlist>,
    pub active_playlist_id: Option<i64>,
    pub playlist_entries: Vec<PlaylistEntry>,
    pub playlist_name_input: String,
    pub playlist_rename_input: String,
    pub stats_period: StatsPeriod,
    pub stats_source: StatsSourceFilter,
    pub stats_total_ms: u64,
    pub stats_yt_ms: u64,
    pub stats_local_ms: u64,
    pub stats_streak_days: u64,
    pub stats_date_range: String,
    pub stats_items: Vec<ListeningStat>,
    pub lyrics_track_id: Option<String>,
    pub lyrics_lines: Vec<LyricLine>,
    pub lyrics_romanized: Vec<Option<String>>,
    pub lyrics_has_romanizable: bool,
    pub lyrics_loading: bool,
    pub romanize_lyrics: bool,
    pub artwork_cache: HashMap<String, ImageHandle>,
    pub artwork_lru: VecDeque<String>,
    pub artwork_failed: HashSet<String>,
    pub artwork_inflight: HashSet<String>,
    pub now_playing_artwork: Option<(String, ImageHandle)>,
    pub now_playing_artwork_inflight: Option<String>,
    pub status_message: Option<String>,
    pub is_fetching_autoplay: bool,
}

impl SonoraApp {
    pub fn boot() -> (Self, Task<Message>) {
        let (db, _db_path) = Database::open_default().expect("open sonora sqlite database");
        let prefs = db.load_prefs();
        let tracks = db.list_tracks(None, false).unwrap_or_default();
        let history = db.list_history(30).unwrap_or_default();
        let playlists = db.list_playlists().unwrap_or_default();
        let stats_summary = db
            .list_stats(StatsPeriod::Week, None, prefs.timezone_offset_min)
            .unwrap_or_else(|_| crate::db::StatsSummary {
                total_ms: 0,
                yt_ms: 0,
                local_ms: 0,
                streak_days: 0,
                date_range: String::new(),
                items: Vec::new(),
            });
        let downloaded_ids = db.list_downloaded_ids();
        let sync_peers = db.list_sync_peers().unwrap_or_default();
        let offline_count = downloaded_ids.len();
        let local_count = tracks
            .iter()
            .filter(|t| t.source == TrackSource::Local)
            .count();
        let cur_version = env!("CARGO_PKG_VERSION");
        let show_whats_new = if prefs.last_seen_version != cur_version {
            let _ = db.set_pref("last_seen_version", cur_version);
            true
        } else {
            false
        };
        let audio = AudioEngine::spawn(prefs.volume, prefs.eq.clone());
        let discord_rpc = DiscordRpc::spawn(prefs.discord_rpc_enabled);
        let cache_bytes = 0u64;
        let downloads_bytes = 0u64;

        let mut app = Self {
            db: Arc::new(Mutex::new(db)),
            http: youtube::build_http_client(),
            audio,
            discord_rpc,
            queue: QueueManager::default(),
            tab: NavTab::Home,
            prev_tab: NavTab::Home,
            nav_back: Vec::new(),
            nav_forward: Vec::new(),
            sidebar_collapsed: None,
            sidebar_width: prefs.sidebar_width,
            is_resizing_sidebar: false,
            eq_modal_open: false,
            menu_track: None,
            library_search: String::new(),
            muted: prefs.volume <= 0.001,
            prev_volume: if prefs.volume > 0.001 { prefs.volume } else { 0.8 },
            library_filter: LibraryFilter::All,
            library_sort: LibrarySort::Recent,
            library_grid: false,
            right_panel: RightPanel::None,
            theme: prefs.theme,
            lang: prefs.language,
            quality: prefs.audio_quality,
            volume: prefs.volume,
            speed: 1.0,
            sleep_remaining_sec: None,
            sleep_end_of_track: false,
            user_hash_id: prefs.user_hash_id,
            user_number_id: prefs.user_number_id,
            data_usage_bytes: prefs.data_usage_bytes,
            search_history: prefs.search_history,
            pinned_playlist_ids: prefs.pinned_playlist_ids,
            last_removed_playlist: None,
            confirm_delete_playlist: None,
            confirm_clear_action: None,
            confirm_delete_track: None,
            select_mode: false,
            selected_track_ids: HashSet::new(),
            confirm_bulk_delete: false,
            downloaded_ids,
            downloads_epoch: 0,
            downloads_epoch_atomic: Arc::new(std::sync::atomic::AtomicU64::new(0)),
            artist_seq: 0,
            artist_error: None,
            timezone_offset_min: prefs.timezone_offset_min,
            card_preview_open: false,
            card_format: crate::share_card::CardFormat::Story9x16,
            card_top_n: 5,
            card_backdrop: crate::share_card::CardBackdrop::Rings,
            card_show_id: true,
            card_show_data: false,
            card_preview_handle: None,
            card_preview_seq: 0,
            anim_phase: 0.0,
            audio_level: 0.0,
            stats_top_artists: Vec::new(),
            prefetched_for_track_id: None,
            profile_name: prefs.profile_name,
            autoplay_enabled: prefs.autoplay_enabled,
            offline_mode: prefs.offline_mode,
            local_folders: prefs.local_folders,
            folder_input: String::new(),
            min_size_kb: prefs.min_size_kb,
            min_duration_sec: prefs.min_duration_sec,
            excluded_folders: prefs.excluded_folders,
            exclude_input: String::new(),
            profile_avatar_uri: prefs.profile_avatar_uri,
            cache_bytes,
            downloads_bytes,
            eq: prefs.eq,
            downloading_ids: HashSet::new(),
            pending_downloads: VecDeque::new(),
            backup_passphrase: String::new(),
            backup_path: dirs::home_dir()
                .unwrap_or_else(|| PathBuf::from("."))
                .join("sonora-backup.sonora")
                .to_string_lossy()
                .to_string(),
            update_status: None,
            update_tag: None,
            dismissed_update_tag: None,
            latest_release_url: None,
            latest_release_notes: None,
            show_update_modal: false,
            show_whats_new,
            show_import_modal: false,
            import_url_input: String::new(),
            is_importing: false,
            search_query: String::new(),
            search_seq: 0,
            search_suggest_seq: 0,
            search_error: None,
            suggestions: Vec::new(),
            search_results: Vec::new(),
            local_search_results: Vec::new(),
            discovery_tracks: Vec::new(),
            discovery_loading: false,
            discovery_seq: 0,
            discovery_error: None,
            discord_rpc_enabled: prefs.discord_rpc_enabled,
            sync_enabled: false,
            show_sync_qr: false,
            sync_server: None,
            sync_bundle: None,
            sync_qr_handle: None,
            sync_peers,
            sync_error: None,
            ai_control_enabled: false,
            ipc_server: None,
            ipc_error: None,
            home_genre: None,
            last_scrolled_lyric: None,
            offline_count,
            local_count,
            is_searching: false,
            is_loading_stream: false,
            pending_audio_start: false,
            stream_seq: 0,
            autoplay_seq: 0,
            last_error_seq: 0,
            active_stream_client: None,
            position_ms: 0,
            duration_ms: 0,
            is_playing: false,
            last_ended_seq: 0,
            session_accum_ms: 0,
            sleep_accum_ms: 0,
            last_discord_key: None,
            last_removed_queue: None,
            picker_track: None,
            edit_track_id: None,
            edit_title: String::new(),
            edit_artist: String::new(),
            edit_album: String::new(),
            active_artist: String::new(),
            active_artist_avatar: None,
            artist_tracks: Vec::new(),
            artist_loading: false,
            tracks,
            history,
            playlists,
            active_playlist_id: None,
            playlist_entries: Vec::new(),
            playlist_name_input: String::new(),
            playlist_rename_input: String::new(),
            stats_period: StatsPeriod::Week,
            stats_source: StatsSourceFilter::All,
            stats_total_ms: stats_summary.total_ms,
            stats_yt_ms: stats_summary.yt_ms,
            stats_local_ms: stats_summary.local_ms,
            stats_streak_days: stats_summary.streak_days,
            stats_date_range: stats_summary.date_range,
            stats_items: stats_summary.items,
            lyrics_track_id: None,
            lyrics_lines: Vec::new(),
            lyrics_romanized: Vec::new(),
            lyrics_has_romanizable: false,
            lyrics_loading: false,
            romanize_lyrics: false,
            artwork_cache: HashMap::new(),
            artwork_lru: VecDeque::new(),
            artwork_failed: HashSet::new(),
            artwork_inflight: HashSet::new(),
            now_playing_artwork: None,
            now_playing_artwork_inflight: None,
            status_message: None,
            is_fetching_autoplay: false,
        };
        let art_task = app.queue_visible_artworks();
        let boot_io_task = Task::perform(
            async {
                tokio::task::spawn_blocking(|| {
                    crate::audio::cache::cleanup_stale_part_files();
                    crate::audio::cache::enforce_artworks_cache_cap();
                    (stream_cache_size_bytes(), downloads_size_bytes())
                })
                .await
                .unwrap_or((0, 0))
            },
            |(cache_bytes, downloads_bytes)| Message::BootSizesReady {
                cache_bytes,
                downloads_bytes,
            },
        );
        let disc_task = if app.offline_mode {
            Task::none()
        } else {
            app.load_discovery()
        };
        let update_task = if app.offline_mode {
            Task::none()
        } else {
            let client = app.http.clone();
            Task::perform(
                async move {
                    tokio::time::sleep(Duration::from_millis(500)).await;
                    check_latest_release(&client).await
                },
                |result| Message::UpdateCheckFinished {
                    silent: true,
                    result,
                },
            )
        };
        (
            app,
            Task::batch([art_task, boot_io_task, disc_task, update_task]),
        )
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
                danger: if self.theme == AppTheme::Light {
                    iced::color!(0xC62828)
                } else {
                    iced::color!(0xF06469)
                },
            },
        )
    }

    pub fn subscription(&self) -> Subscription<Message> {
        let tick = if self.is_playing
            || self.is_loading_stream
            || self.pending_audio_start
            || self.sync_enabled
            || self.ai_control_enabled
        {
            iced::time::every(Duration::from_millis(250)).map(|_| Message::Tick)
        } else {
            Subscription::none()
        };
        let anim = if self.is_playing {
            iced::time::every(Duration::from_millis(50)).map(|_| Message::AnimTick)
        } else {
            Subscription::none()
        };
        let keys = iced::event::listen_with(|event, status, _window| {
            if let iced::Event::Keyboard(iced::keyboard::Event::KeyPressed {
                key, modifiers, ..
            }) = event
            {
                if key == iced::keyboard::Key::Named(iced::keyboard::key::Named::Escape) {
                    return Some(Message::CloseModals);
                }
                if status == iced::event::Status::Ignored && !modifiers.control() && !modifiers.alt() {
                    if key == iced::keyboard::Key::Named(iced::keyboard::key::Named::Space) {
                        return Some(Message::TogglePlayPause);
                    }
                    if let iced::keyboard::Key::Character(ref c) = key {
                        if c.eq_ignore_ascii_case("m") {
                            return Some(Message::ToggleMute);
                        }
                    }
                }
                if modifiers.control() {
                    return match key {
                        iced::keyboard::Key::Character(c)
                            if c.eq_ignore_ascii_case("f") || c.eq_ignore_ascii_case("k") =>
                        {
                            Some(Message::Navigate(NavTab::Search))
                        }
                        iced::keyboard::Key::Character(c) if c.eq_ignore_ascii_case("l") => {
                            Some(Message::TogglePanel(RightPanel::Lyrics))
                        }
                        iced::keyboard::Key::Character(c) if c.eq_ignore_ascii_case("q") => {
                            Some(Message::TogglePanel(RightPanel::Queue))
                        }
                        iced::keyboard::Key::Character(c) if c.eq_ignore_ascii_case("p") => {
                            Some(Message::TogglePlayPause)
                        }
                        iced::keyboard::Key::Named(iced::keyboard::key::Named::ArrowRight) => {
                            Some(Message::SkipNext)
                        }
                        iced::keyboard::Key::Named(iced::keyboard::key::Named::ArrowLeft) => {
                            Some(Message::SkipPrevious)
                        }
                        iced::keyboard::Key::Named(iced::keyboard::key::Named::ArrowUp) => {
                            Some(Message::VolumeStep(0.05))
                        }
                        iced::keyboard::Key::Named(iced::keyboard::key::Named::ArrowDown) => {
                            Some(Message::VolumeStep(-0.05))
                        }
                        _ => None,
                    };
                }
            }
            None
        });
        let drag = if self.is_resizing_sidebar {
            iced::event::listen_with(|event, _status, _window| match event {
                iced::Event::Mouse(iced::mouse::Event::CursorMoved { position }) => {
                    Some(Message::SidebarResizeMove(position.x))
                }
                iced::Event::Mouse(iced::mouse::Event::ButtonReleased(
                    iced::mouse::Button::Left,
                ))
                | iced::Event::Window(iced::window::Event::Unfocused) => {
                    Some(Message::EndSidebarResize)
                }
                _ => None,
            })
        } else {
            Subscription::none()
        };
        Subscription::batch([tick, anim, keys, drag])
    }

    pub fn update(&mut self, msg: Message) -> Task<Message> {
        match msg {
            Message::Navigate(tab) => {
                if self.tab != tab {
                    if self.tab != NavTab::NowPlaying && self.tab != NavTab::ArtistDetail {
                        self.prev_tab = self.tab;
                    }
                    self.push_nav_back(self.tab);
                    self.nav_forward.clear();
                }
                self.tab = tab;
                self.close_all_modals();
                self.confirm_delete_track = None;
                if tab != NavTab::Stats {
                    self.card_preview_handle = None;
                    self.card_preview_open = false;
                }
                if tab != NavTab::Library {
                    self.select_mode = false;
                    self.selected_track_ids.clear();
                    self.confirm_bulk_delete = false;
                }
                if tab == NavTab::Stats {
                    self.flush_session();
                    self.refresh_stats();
                } else if tab == NavTab::Library {
                    self.refresh_library();
                } else if tab == NavTab::Playlists {
                    self.refresh_playlists();
                } else if tab == NavTab::Search {
                    let focus = iced::widget::operation::focus(iced::widget::Id::new(
                        "sonora-search-input",
                    ));
                    let d = if self.discovery_tracks.is_empty()
                        && !self.discovery_loading
                        && !self.offline_mode
                    {
                        self.load_discovery()
                    } else {
                        Task::none()
                    };
                    let a = self.queue_visible_artworks();
                    return Task::batch([focus, d, a]);
                } else if tab == NavTab::Home
                    && self.discovery_tracks.is_empty()
                    && !self.discovery_loading
                    && !self.offline_mode
                {
                    let d = self.load_discovery();
                    let a = self.queue_visible_artworks();
                    return Task::batch([d, a]);
                }
                self.queue_visible_artworks()
            }
            Message::NavBack => {
                if let Some(prev) = self.nav_back.pop() {
                    self.nav_forward.push(self.tab);
                    if self.nav_forward.len() > MAX_NAV_BACK {
                        self.nav_forward.remove(0);
                    }
                    self.leave_tab_cleanup(prev);
                    self.tab = prev;
                    if prev == NavTab::Stats {
                        self.refresh_stats();
                    } else if prev == NavTab::Library {
                        self.refresh_library();
                    } else if prev == NavTab::Playlists {
                        self.refresh_playlists();
                    }
                    return self.queue_visible_artworks();
                }
                Task::none()
            }
            Message::NavForward => {
                if let Some(next) = self.nav_forward.pop() {
                    self.push_nav_back(self.tab);
                    self.leave_tab_cleanup(next);
                    self.tab = next;
                    if next == NavTab::Stats {
                        self.refresh_stats();
                    } else if next == NavTab::Library {
                        self.refresh_library();
                    } else if next == NavTab::Playlists {
                        self.refresh_playlists();
                    }
                    return self.queue_visible_artworks();
                }
                Task::none()
            }
            Message::ToggleSidebar(currently_compact) => {
                self.sidebar_collapsed = Some(!currently_compact);
                Task::none()
            }
            Message::ToggleEqModal => {
                let open = !self.eq_modal_open;
                self.close_all_modals();
                self.eq_modal_open = open;
                Task::none()
            }
            Message::OpenTrackMenu(opt) => {
                let had = opt.is_some();
                self.close_all_modals();
                if had {
                    self.menu_track = opt;
                }
                Task::none()
            }
            Message::CloseModals => {
                self.is_resizing_sidebar = false;
                self.close_all_modals();
                self.confirm_delete_track = None;
                self.confirm_delete_playlist = None;
                self.confirm_bulk_delete = false;
                self.confirm_clear_action = None;
                self.show_whats_new = false;
                if let Some(tag) = self.update_tag.clone() {
                    if self.show_update_modal {
                        self.dismissed_update_tag = Some(tag);
                    }
                }
                self.show_update_modal = false;
                self.show_import_modal = false;
                Task::none()
            }
            Message::Noop => Task::none(),
            Message::LibrarySearchInput(q) => {
                self.library_search = q;
                self.confirm_bulk_delete = false;
                let valid_ids: HashSet<String> = self
                    .visible_library_tracks()
                    .into_iter()
                    .take(MAX_LIBRARY_VISIBLE_ROWS)
                    .map(|t| t.id.clone())
                    .collect();
                self.selected_track_ids.retain(|id| valid_ids.contains(id));
                self.queue_visible_artworks()
            }
            Message::ToggleMute => {
                if self.muted || self.volume <= 0.001 {
                    let restored = self.prev_volume.clamp(0.1, 1.0);
                    self.muted = false;
                    self.volume = restored;
                    self.audio.set_volume(restored);
                } else {
                    self.prev_volume = self.volume;
                    self.muted = true;
                    self.volume = 0.0;
                    self.audio.set_volume(0.0);
                }
                Task::none()
            }
            Message::CopyUserId => iced::clipboard::write(self.formatted_user_id())
                .chain(Task::done(Message::UserIdCopied(true))),
            Message::UserIdCopied(ok) => {
                self.status_message = Some(if ok {
                    format!("Copied ID: {}", self.formatted_user_id())
                } else {
                    "Could not access clipboard".to_string()
                });
                Task::none()
            }
            Message::OpenNowPlaying => {
                if self.queue.current().is_some() {
                    if self.tab != NavTab::NowPlaying {
                        self.prev_tab = self.tab;
                    }
                    self.leave_tab_cleanup(NavTab::NowPlaying);
                    self.tab = NavTab::NowPlaying;
                    let lyrics_t = self.ensure_lyrics_loaded();
                    let hero_t = self.ensure_hero_artwork_loaded();
                    return Task::batch([lyrics_t, hero_t]);
                }
                Task::none()
            }
            Message::CloseNowPlaying => {
                self.tab = self.prev_tab;
                Task::none()
            }
            Message::SetLibraryFilter(f) => {
                if self.tab != NavTab::Library {
                    self.prev_tab = self.tab;
                    self.push_nav_back(self.tab);
                    self.nav_forward.clear();
                }
                self.leave_tab_cleanup(NavTab::Library);
                self.tab = NavTab::Library;
                self.library_filter = f;
                self.refresh_library();
                self.queue_visible_artworks()
            }
            Message::CycleLibrarySort => {
                self.library_sort = self.library_sort.next();
                if self.library_sort == LibrarySort::Recent {
                    self.refresh_library();
                } else {
                    self.apply_library_sort();
                }
                Task::none()
            }
            Message::ToggleLibraryGrid => {
                self.library_grid = !self.library_grid;
                Task::none()
            }
            Message::RefreshDiscovery => {
                if self.offline_mode {
                    self.status_message = Some("Offline mode is on".to_string());
                    Task::none()
                } else {
                    self.artwork_failed.clear();
                    self.load_discovery()
                }
            }
            Message::SetHomeGenre(genre) => {
                if self.offline_mode {
                    self.status_message = Some("Offline mode is on".to_string());
                    Task::none()
                } else {
                    self.home_genre = genre;
                    self.load_discovery()
                }
            }
            Message::DiscoveryLoaded { seq, result } => {
                if seq != self.discovery_seq || self.offline_mode {
                    return Task::none();
                }
                self.discovery_loading = false;
                match result {
                    Ok(items) => {
                        self.discovery_error = None;
                        self.discovery_tracks = items;
                        return self.queue_visible_artworks();
                    }
                    Err(err) => {
                        self.discovery_error = Some(err);
                    }
                }
                Task::none()
            }
            Message::OpenArtist(name, avatar) => {
                let clean_name = name.replace(" - Topic", "").trim().to_string();
                if self.tab != NavTab::ArtistDetail && self.tab != NavTab::NowPlaying {
                    self.prev_tab = self.tab;
                }
                if self.tab != NavTab::ArtistDetail {
                    self.push_nav_back(self.tab);
                    self.nav_forward.clear();
                }
                self.leave_tab_cleanup(NavTab::ArtistDetail);
                self.active_artist = clean_name.clone();
                self.active_artist_avatar = avatar;
                self.artist_error = None;
                self.tab = NavTab::ArtistDetail;
                let mut seen_keys: HashSet<(String, String)> = HashSet::new();
                let mut local_matches: Vec<Track> = self
                    .tracks
                    .iter()
                    .chain(self.history.iter())
                    .filter(|t| {
                        t.artist
                            .replace(" - Topic", "")
                            .trim()
                            .eq_ignore_ascii_case(&clean_name)
                    })
                    .filter(|t| {
                        seen_keys.insert((
                            t.title.trim().to_ascii_lowercase(),
                            t.artist.trim().to_ascii_lowercase(),
                        ))
                    })
                    .cloned()
                    .collect();
                local_matches.sort_by_key(|t| t.title.to_ascii_lowercase());
                self.artist_tracks = local_matches;
                let art_task = self.queue_visible_artworks();
                if self.offline_mode {
                    self.artist_loading = false;
                    return art_task;
                }
                self.artist_seq = self.artist_seq.wrapping_add(1);
                let seq = self.artist_seq;
                self.artist_loading = true;
                let client = self.http.clone();
                let query = clean_name.clone();
                let fetch_task = Task::perform(
                    async move { (seq, clean_name, youtube::search(&client, &query, 16).await) },
                    |(seq, name, result)| Message::ArtistTracksLoaded { seq, name, result },
                );
                Task::batch([art_task, fetch_task])
            }
            Message::ShuffleArtistTracks => {
                if self.artist_tracks.is_empty() {
                    return Task::none();
                }
                let mut list = self.artist_tracks.clone();
                let mut rng = rand::rng();
                list.shuffle(&mut rng);
                let first = list[0].clone();
                self.flush_session();
                self.last_removed_queue = None;
                self.queue.set_queue(list, 0, Vec::new());
                self.start_current_track(first)
            }
            Message::RetryArtist => {
                let name = self.active_artist.clone();
                let avatar = self.active_artist_avatar.clone();
                self.update(Message::OpenArtist(name, avatar))
            }
            Message::ArtistTracksLoaded { seq, name, result } => {
                if seq != self.artist_seq || self.active_artist != name {
                    return Task::none();
                }
                self.artist_loading = false;
                match result {
                    Ok(items) => {
                        self.artist_error = None;
                        let mut seen: HashSet<(String, String)> = self
                            .artist_tracks
                            .iter()
                            .map(|t| {
                                (
                                    t.title.trim().to_ascii_lowercase(),
                                    t.artist.trim().to_ascii_lowercase(),
                                )
                            })
                            .collect();
                        for t in items {
                            let key = (
                                t.title.trim().to_ascii_lowercase(),
                                t.artist.trim().to_ascii_lowercase(),
                            );
                            if seen.insert(key) {
                                self.artist_tracks.push(t);
                            }
                        }
                        return self.queue_visible_artworks();
                    }
                    Err(err) => {
                        self.artist_error = Some(err);
                    }
                }
                Task::none()
            }
            Message::CloseArtist => {
                if let Some(prev) = self.nav_back.pop() {
                    self.tab = prev;
                } else {
                    self.tab = self.prev_tab;
                }
                Task::none()
            }
            Message::OpenEditTrack(opt) => {
                self.close_all_modals();
                if let Some(t) = opt {
                    self.edit_track_id = Some(t.id);
                    self.edit_title = t.title;
                    self.edit_artist = t.artist;
                    self.edit_album = t.album.unwrap_or_default();
                }
                Task::none()
            }
            Message::EditTitleInput(v) => {
                self.edit_title = v;
                Task::none()
            }
            Message::EditArtistInput(v) => {
                self.edit_artist = v;
                Task::none()
            }
            Message::EditAlbumInput(v) => {
                self.edit_album = v;
                Task::none()
            }
            Message::SaveEditTrack => {
                if let Some(tid) = self.edit_track_id.clone() {
                    let t = self.edit_title.trim().to_string();
                    let a = self.edit_artist.trim().to_string();
                    let al = self.edit_album.trim().to_string();
                    if t.is_empty() || a.is_empty() {
                        self.status_message =
                            Some("Title and artist cannot be empty".to_string());
                        return Task::none();
                    }
                    self.edit_track_id = None;
                    if let Ok(db) = self.db.lock() {
                        let _ = db.update_track_metadata(
                            &tid,
                            &t,
                            &a,
                            (!al.is_empty()).then_some(al.as_str()),
                        );
                    }
                    self.sync_track_metadata(&tid, &t, &a, (!al.is_empty()).then_some(al.as_str()));
                    self.refresh_library();
                    self.refresh_active_playlist();
                    self.status_message = Some("Track info updated".to_string());
                }
                Task::none()
            }
            Message::SearchInput(q) => {
                self.search_query = q.clone();
                self.search_error = None;
                if q.trim().is_empty() {
                    self.search_seq = self.search_seq.wrapping_add(1);
                    self.is_searching = false;
                    self.search_results.clear();
                    self.local_search_results.clear();
                    self.suggestions.clear();
                    return Task::none();
                }
                if let Ok(db) = self.db.lock() {
                    self.local_search_results = db.search_local(&q).unwrap_or_default();
                }
                let art_task = self.queue_visible_artworks();
                if !self.offline_mode && q.trim().len() >= 2 {
                    self.search_suggest_seq = self.search_suggest_seq.wrapping_add(1);
                    let seq = self.search_suggest_seq;
                    let client = self.http.clone();
                    let query = q.clone();
                    let sug_task = Task::perform(
                        async move {
                            tokio::time::sleep(Duration::from_millis(220)).await;
                            let items = youtube::fetch_suggestions(&client, &query).await;
                            (seq, query, items)
                        },
                        |(seq, orig, items)| Message::SuggestionsLoaded { seq, orig, items },
                    );
                    return Task::batch([art_task, sug_task]);
                } else {
                    self.search_suggest_seq = self.search_suggest_seq.wrapping_add(1);
                    self.suggestions.clear();
                }
                art_task
            }
            Message::ClearSearchInput => {
                self.search_query.clear();
                self.search_seq = self.search_seq.wrapping_add(1);
                self.search_suggest_seq = self.search_suggest_seq.wrapping_add(1);
                self.is_searching = false;
                self.search_error = None;
                self.search_results.clear();
                self.local_search_results.clear();
                self.suggestions.clear();
                Task::none()
            }
            Message::SuggestionsLoaded { seq, orig, items } => {
                if seq == self.search_suggest_seq && self.search_query == orig {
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
            Message::SearchFinished { seq, result } => {
                if seq != self.search_seq || self.offline_mode || self.search_query.trim().is_empty() {
                    return Task::none();
                }
                self.is_searching = false;
                match result {
                    Ok(items) => {
                        self.search_error = None;
                        self.search_results = items;
                        self.status_message = None;
                        return self.queue_visible_artworks();
                    }
                    Err(err) => {
                        self.search_results.clear();
                        self.search_error = Some(err);
                    }
                }
                Task::none()
            }
            Message::PlayTrackById(track_id) => {
                let found = self
                    .db
                    .lock()
                    .ok()
                    .and_then(|db| db.get_track_by_id(&track_id));
                if let Some(track) = found {
                    self.flush_session();
                    self.last_removed_queue = None;
                    self.queue.set_queue(vec![track.clone()], 0, Vec::new());
                    return self.start_current_track(track);
                }
                self.status_message = Some("Track no longer exists in library".to_string());
                Task::none()
            }
            Message::PlayFromContext { source, index } => {
                let queue = self.build_queue_for_source(source);
                let Some(track) = queue.get(index).cloned() else {
                    return Task::none();
                };
                self.flush_session();
                self.last_removed_queue = None;
                self.queue.set_queue(queue, index, Vec::new());
                self.start_current_track(track)
            }
            Message::StreamResolved {
                seq,
                track_id,
                client_name,
                result,
            } => {
                if seq != self.stream_seq {
                    return Task::none();
                }
                let current_id = self.queue.current().map(|t| t.id.as_str());
                if current_id != Some(track_id.as_str()) {
                    return Task::none();
                }
                self.is_loading_stream = false;
                let cache_task = Task::perform(
                    async { tokio::task::spawn_blocking(stream_cache_size_bytes).await.unwrap_or(0) },
                    |bytes| Message::BootSizesReady {
                        cache_bytes: bytes,
                        downloads_bytes: u64::MAX,
                    },
                );
                match result {
                    Ok(path) => {
                        self.active_stream_client = Some(client_name);
                        self.is_playing = true;
                        self.pending_audio_start = true;
                        self.audio.play_file(path, 0, self.speed);
                        self.status_message = None;
                        self.sync_discord_presence();
                    }
                    Err(err) => {
                        self.is_playing = false;
                        self.pending_audio_start = false;
                        self.active_stream_client = None;
                        self.status_message = Some(err);
                    }
                }
                cache_task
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
                self.sync_discord_presence();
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
                self.muted = clamped <= 0.001;
                if !self.muted {
                    self.prev_volume = clamped;
                }
                self.audio.set_volume(clamped);
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("volume", &format!("{clamped:.2}"));
                }
                Task::none()
            }
            Message::VolumeStep(delta) => {
                let target = (self.volume + delta).clamp(0.0, 1.0);
                self.update(Message::VolumeChanged(target))
            }
            Message::ToggleShuffle => {
                self.queue.shuffle = !self.queue.shuffle;
                Task::none()
            }
            Message::CycleRepeat => {
                self.queue.repeat_mode = self.queue.repeat_mode.next();
                Task::none()
            }
            Message::CycleSpeed => {
                let speeds = [0.75f32, 1.0, 1.25, 1.5, 2.0];
                let idx = speeds
                    .iter()
                    .position(|s| (*s - self.speed).abs() < 0.01)
                    .map(|i| (i + 1) % speeds.len())
                    .unwrap_or(1);
                self.speed = speeds[idx];
                self.audio.set_speed(self.speed);
                Task::none()
            }
            Message::CycleSleepTimer => {
                self.sleep_accum_ms = 0;
                match (self.sleep_remaining_sec, self.sleep_end_of_track) {
                    (None, false) => self.sleep_remaining_sec = Some(15 * 60),
                    (Some(s), false) if s > 0 && s <= 15 * 60 => {
                        self.sleep_remaining_sec = Some(30 * 60)
                    }
                    (Some(s), false) if s > 15 * 60 && s <= 30 * 60 => {
                        self.sleep_remaining_sec = Some(60 * 60)
                    }
                    (Some(_), false) => {
                        self.sleep_remaining_sec = None;
                        self.sleep_end_of_track = true;
                    }
                    _ => {
                        self.sleep_remaining_sec = None;
                        self.sleep_end_of_track = false;
                    }
                }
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
            Message::MoveQueueItem(from, to) => {
                self.queue.move_item(from, to);
                Task::none()
            }
            Message::RemoveFromQueue(idx) => {
                let removing_current = self.queue.current_index == Some(idx);
                let rep = self.queue.repeat_targets.get(idx).copied().unwrap_or(1);
                if let Some(removed) = self.queue.remove_at(idx) {
                    self.last_removed_queue = Some((idx, removed, rep));
                }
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
            Message::UndoQueueRemove => {
                if let Some((idx, track, rep)) = self.last_removed_queue.take() {
                    self.queue.insert_at(idx, track, rep);
                }
                Task::none()
            }
            Message::ClearQueue => {
                self.flush_session();
                self.audio.stop();
                self.discord_rpc.clear();
                self.queue.clear();
                self.last_removed_queue = None;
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
            Message::PlayNext(track) => {
                self.close_all_modals();
                let was_empty = self.queue.items.is_empty();
                self.queue.play_next(track.clone());
                if was_empty {
                    return self.start_current_track(track);
                }
                self.status_message = Some(format!("Playing next: {}", track.title));
                Task::none()
            }
            Message::AddToQueue(track) => {
                self.close_all_modals();
                let was_empty = self.queue.items.is_empty();
                self.queue.add_to_end(track.clone());
                if was_empty {
                    return self.start_current_track(track);
                }
                self.status_message = Some(format!("Queued: {}", track.title));
                Task::none()
            }
            Message::DeleteLibraryTrack(track_id) => {
                self.close_all_modals();
                self.confirm_delete_track = Some(track_id);
                Task::none()
            }
            Message::CancelConfirmDeleteTrack => {
                self.confirm_delete_track = None;
                Task::none()
            }
            Message::ConfirmDeleteTrack(track_id) => {
                self.confirm_delete_track = None;
                self.selected_track_ids.remove(&track_id);
                let _ = self.remove_single_download_checked(&track_id);
                if let Ok(db) = self.db.lock() {
                    let _ = db.delete_track(&track_id);
                }
                self.downloads_bytes = downloads_size_bytes();
                self.refresh_library();
                self.refresh_playlists();
                self.refresh_active_playlist();
                self.status_message = Some("Removed from library".to_string());
                Task::none()
            }
            Message::ToggleSelectMode => {
                self.select_mode = !self.select_mode;
                self.confirm_bulk_delete = false;
                if !self.select_mode {
                    self.selected_track_ids.clear();
                }
                Task::none()
            }
            Message::ToggleSelectAll => {
                self.confirm_bulk_delete = false;
                let visible_ids: Vec<String> = self
                    .visible_library_tracks()
                    .into_iter()
                    .take(MAX_LIBRARY_VISIBLE_ROWS)
                    .map(|t| t.id.clone())
                    .collect();
                let all_selected = !visible_ids.is_empty()
                    && visible_ids.iter().all(|id| self.selected_track_ids.contains(id));
                if all_selected {
                    self.selected_track_ids.clear();
                } else {
                    self.selected_track_ids = visible_ids.into_iter().collect();
                }
                Task::none()
            }
            Message::ToggleSelectTrack(track_id) => {
                self.confirm_bulk_delete = false;
                if !self.selected_track_ids.remove(&track_id) {
                    self.selected_track_ids.insert(track_id);
                }
                Task::none()
            }
            Message::BulkLikeSelected => {
                let ids: Vec<String> = self.selected_track_ids.iter().cloned().collect();
                let selected: Vec<Track> = self
                    .tracks
                    .iter()
                    .filter(|t| ids.contains(&t.id))
                    .cloned()
                    .collect();
                let target_like = selected.iter().any(|t| !t.is_liked);
                let mut count = 0usize;
                for t in selected {
                    if t.is_liked != target_like {
                        let liked = self.db.lock().ok().and_then(|db| db.toggle_like(&t).ok());
                        if let Some(flag) = liked {
                            self.sync_like_flag(&t.id, flag);
                            count += 1;
                        }
                    }
                }
                self.selected_track_ids.clear();
                self.select_mode = false;
                self.refresh_library();
                self.status_message = Some(if target_like {
                    format!("Liked {count} selected tracks")
                } else {
                    format!("Removed like from {count} tracks")
                });
                Task::none()
            }
            Message::RequestBulkDelete => {
                if !self.selected_track_ids.is_empty() {
                    self.confirm_bulk_delete = true;
                }
                Task::none()
            }
            Message::CancelBulkDelete => {
                self.confirm_bulk_delete = false;
                Task::none()
            }
            Message::BulkDeleteSelected => {
                self.confirm_bulk_delete = false;
                let ids: Vec<String> = self.selected_track_ids.drain().collect();
                let count = ids.len();
                let downloads_only = self.library_filter == LibraryFilter::Downloads;
                for id in &ids {
                    if downloads_only {
                        let _ = self.remove_single_download_checked(id);
                    } else {
                        let _ = self.remove_single_download_checked(id);
                        if let Ok(db) = self.db.lock() {
                            let _ = db.delete_track(id);
                        }
                    }
                }
                self.downloads_bytes = downloads_size_bytes();
                self.select_mode = false;
                self.confirm_delete_track = None;
                self.refresh_library();
                self.refresh_playlists();
                self.refresh_active_playlist();
                self.status_message = Some(if downloads_only {
                    format!("Removed {count} offline downloads")
                } else {
                    format!("Removed {count} tracks from library")
                });
                Task::none()
            }
            Message::CycleTimezone => {
                let next = match self.timezone_offset_min {
                    None => Some(420),
                    Some(420) => Some(480),
                    Some(480) => Some(540),
                    Some(540) => Some(0),
                    Some(0) => Some(-300),
                    Some(-300) => Some(-480),
                    _ => None,
                };
                self.timezone_offset_min = next;
                if let Ok(db) = self.db.lock() {
                    let val = next.map(|m| m.to_string()).unwrap_or_default();
                    let _ = db.set_pref("timezone_offset_min", &val);
                }
                self.refresh_stats();
                Task::none()
            }
            Message::ToggleCardPreview => {
                self.card_preview_open = !self.card_preview_open;
                if self.card_preview_open {
                    return self.rebuild_card_preview_task();
                } else {
                    self.card_preview_handle = None;
                }
                Task::none()
            }
            Message::SetCardFormat(fmt) => {
                self.card_format = fmt;
                self.rebuild_card_preview_task()
            }
            Message::ToggleCardTopN => {
                self.card_top_n = if self.card_top_n == 5 { 3 } else { 5 };
                self.rebuild_card_preview_task()
            }
            Message::CycleCardBackdrop => {
                self.card_backdrop = self.card_backdrop.next();
                self.rebuild_card_preview_task()
            }
            Message::ToggleCardShowId => {
                self.card_show_id = !self.card_show_id;
                self.rebuild_card_preview_task()
            }
            Message::ToggleCardShowData => {
                self.card_show_data = !self.card_show_data;
                self.rebuild_card_preview_task()
            }
            Message::SaveWrappedPreview => {
                let fmt = self.card_format;
                let opts = self.wrapped_options(fmt);
                let uid = self.formatted_user_id();
                let img = crate::share_card::render_wrapped_png(
                    &opts,
                    self.stats_period_label(),
                    self.stats_total_ms,
                    self.stats_streak_days,
                    &uid,
                    &self.stats_items,
                );
                match crate::share_card::save_card_png(&img, &format!("wrapped_{}", fmt.slug())) {
                    Ok(p) => {
                        self.status_message = Some(format!("Saved share card: {}", p.display()));
                    }
                    Err(e) => self.status_message = Some(e),
                }
                Task::none()
            }
            Message::OpenPlaylistPicker(track) => {
                let had = track.is_some();
                self.close_all_modals();
                if had {
                    self.picker_track = track;
                    self.refresh_playlists();
                }
                Task::none()
            }
            Message::HeroArtworkLoaded { key, pixels } => {
                if self.now_playing_artwork_inflight.as_deref() == Some(key.as_str()) {
                    self.now_playing_artwork_inflight = None;
                }
                let matches_cur = self
                    .queue
                    .current()
                    .and_then(|t| t.artwork_uri.as_deref())
                    == Some(key.as_str());
                if matches_cur {
                    if let Some((w, h, rgba)) = pixels {
                        self.now_playing_artwork = Some((key, ImageHandle::from_rgba(w, h, rgba)));
                    }
                }
                Task::none()
            }
            Message::ArtworkLoaded { url, pixels } => {
                self.artwork_inflight.remove(&url);
                if let Some((w, h, rgba)) = pixels {
                    self.artwork_failed.remove(&url);
                    self.insert_artwork_lru(url, ImageHandle::from_rgba(w, h, rgba));
                } else {
                    if self.artwork_failed.len() >= ARTWORK_CACHE_CAP * 2 {
                        self.artwork_failed.clear();
                    }
                    self.artwork_failed.insert(url);
                }
                self.queue_visible_artworks()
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
                    self.last_scrolled_lyric = None;
                    let raw = synced.or(plain).unwrap_or_default();
                    self.set_lyrics_lines(parse_lrc(&raw));
                }
                Task::none()
            }
            Message::AutoplayLoaded { seq, items } => {
                self.is_fetching_autoplay = false;
                if seq != self.autoplay_seq || !self.autoplay_enabled {
                    return Task::none();
                }
                let existing: HashSet<String> =
                    self.queue.items.iter().map(|t| t.id.clone()).collect();
                let fresh: Vec<Track> = items
                    .into_iter()
                    .filter(|t| !existing.contains(&t.id))
                    .collect();
                if fresh.is_empty() {
                    return Task::none();
                }
                for t in fresh {
                    self.queue.add_to_end(t);
                }
                if let Some(next) = self.queue.next(true).cloned() {
                    return self.start_current_track(next);
                }
                Task::none()
            }
            Message::PlaylistNameInput(v) => {
                self.playlist_name_input = v.chars().take(50).collect();
                Task::none()
            }
            Message::PlaylistRenameInput(v) => {
                self.playlist_rename_input = v.chars().take(50).collect();
                Task::none()
            }
            Message::OpenNewPlaylist => {
                if self.tab != NavTab::Playlists {
                    self.prev_tab = self.tab;
                    self.push_nav_back(self.tab);
                    self.nav_forward.clear();
                }
                self.leave_tab_cleanup(NavTab::Playlists);
                self.tab = NavTab::Playlists;
                self.active_playlist_id = None;
                self.refresh_playlists();
                iced::widget::operation::focus(iced::widget::Id::new(
                    "sonora-playlist-name-input",
                ))
            }
            Message::OpenImportModal => {
                self.close_all_modals();
                self.show_import_modal = true;
                Task::none()
            }
            Message::CloseImportModal => {
                self.show_import_modal = false;
                Task::none()
            }
            Message::ImportUrlInput(v) => {
                self.import_url_input = v;
                Task::none()
            }
            Message::ImportFromUrl => {
                if self.is_importing {
                    return Task::none();
                }
                if self.offline_mode {
                    self.status_message =
                        Some("Disable Offline mode to import a YouTube playlist".to_string());
                    return Task::none();
                }
                let Some(pid) = crate::importer::extract_playlist_id(&self.import_url_input) else {
                    self.status_message =
                        Some("Paste a valid YouTube / YouTube Music playlist URL".to_string());
                    return Task::none();
                };
                self.is_importing = true;
                self.status_message = Some("Fetching playlist from YouTube Music...".to_string());
                let client = self.http.clone();
                let db = self.db.clone();
                Task::perform(
                    async move {
                        let pl = crate::importer::fetch_youtube_playlist(&client, &pid).await?;
                        let summary = tokio::task::spawn_blocking(move || {
                            let guard = db.lock().map_err(|_| "Database busy".to_string())?;
                            Ok::<_, String>(crate::importer::apply_import_to_db(&guard, &[pl]))
                        })
                        .await
                        .map_err(|e| e.to_string())??;
                        Ok(summary)
                    },
                    Message::ImportFinished,
                )
            }
            Message::PickImportFile => {
                if self.is_importing {
                    return Task::none();
                }
                Task::perform(
                    async move {
                        tokio::task::spawn_blocking(scanner::pick_import_file_native)
                            .await
                            .ok()
                            .flatten()
                    },
                    Message::ImportFilePicked,
                )
            }
            Message::ImportFilePicked(None) => Task::none(),
            Message::ImportFilePicked(Some(path_str)) => {
                if self.is_importing {
                    return Task::none();
                }
                self.is_importing = true;
                self.status_message = Some("Importing playlist file...".to_string());
                let client = self.http.clone();
                let db = self.db.clone();
                let offline = self.offline_mode;
                Task::perform(
                    async move {
                        let path = PathBuf::from(&path_str);
                        let mut playlists = tokio::task::spawn_blocking(move || {
                            crate::importer::parse_import_file(&path)
                        })
                        .await
                        .map_err(|e| e.to_string())??;

                        // Resolve CSV/M3U rows without video IDs via YouTube Music search (capped at 60 per import).
                        if !offline {
                            let mut searched = 0usize;
                            for pl in &mut playlists {
                                for item in &mut pl.items {
                                    if searched >= 60 {
                                        break;
                                    }
                                    if let crate::importer::ImportItem::NeedsSearch {
                                        title,
                                        artist,
                                        ..
                                    } = item
                                    {
                                        let q = if artist == "Unknown Artist" {
                                            title.clone()
                                        } else {
                                            format!("{artist} {title}")
                                        };
                                        searched += 1;
                                        if let Ok(hits) = youtube::search(&client, &q, 1).await {
                                            if let Some(first) = hits.into_iter().next() {
                                                *item = crate::importer::ImportItem::Resolved(first);
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        let summary = tokio::task::spawn_blocking(move || {
                            let guard = db.lock().map_err(|_| "Database busy".to_string())?;
                            Ok::<_, String>(crate::importer::apply_import_to_db(
                                &guard,
                                &playlists,
                            ))
                        })
                        .await
                        .map_err(|e| e.to_string())??;
                        Ok(summary)
                    },
                    Message::ImportFinished,
                )
            }
            Message::ImportFinished(res) => {
                self.is_importing = false;
                match res {
                    Ok(summary) => {
                        self.import_url_input.clear();
                        self.show_import_modal = false;
                        self.refresh_playlists();
                        self.refresh_library();
                        let skip_note = if summary.unresolved_skipped > 0 {
                            format!(" ({} skipped)", summary.unresolved_skipped)
                        } else {
                            String::new()
                        };
                        self.status_message = Some(format!(
                            "Imported {} tracks into {} playlists{}",
                            summary.tracks_added, summary.playlists_created, skip_note
                        ));
                    }
                    Err(e) => {
                        self.status_message = Some(format!("Import failed: {e}"));
                    }
                }
                Task::none()
            }
            Message::CreatePlaylist => {
                let name = self.playlist_name_input.trim().to_string();
                if name.is_empty() {
                    self.status_message = Some("Enter a playlist name first".to_string());
                    return iced::widget::operation::focus(iced::widget::Id::new(
                        "sonora-playlist-name-input",
                    ));
                }
                let pending_track = self.picker_track.take();
                let res = self
                    .db
                    .lock()
                    .map_err(|_| "Database busy".to_string())
                    .and_then(|db| db.create_playlist(&name).map_err(|e| e.to_string()));
                match res {
                    Ok(id) => {
                        self.playlist_name_input.clear();
                        if let Some(t) = pending_track {
                            if let Ok(db) = self.db.lock() {
                                let _ = db.add_track_to_playlist(id, &t);
                            }
                            self.status_message = Some(format!("Added to \"{name}\""));
                        } else {
                            self.active_playlist_id = Some(id);
                            self.playlist_rename_input = name.clone();
                            self.status_message = Some(format!("Created playlist \"{name}\""));
                        }
                        self.refresh_playlists();
                        self.refresh_active_playlist();
                    }
                    Err(e) => {
                        self.picker_track = pending_track;
                        self.status_message = Some(format!("Could not create playlist: {e}"));
                    }
                }
                Task::none()
            }
            Message::RenameActivePlaylist => {
                if let Some(pid) = self.active_playlist_id {
                    let new_name = self.playlist_rename_input.trim().to_string();
                    if !new_name.is_empty() {
                        if let Ok(db) = self.db.lock() {
                            let _ = db.rename_playlist(pid, &new_name);
                        }
                        self.refresh_playlists();
                        self.status_message = Some(format!("Renamed to \"{new_name}\""));
                    }
                }
                Task::none()
            }
            Message::OpenPlaylist(id) => {
                if id.is_some() {
                    if self.tab != NavTab::Playlists {
                        self.push_nav_back(self.tab);
                        self.nav_forward.clear();
                    }
                    self.leave_tab_cleanup(NavTab::Playlists);
                    self.tab = NavTab::Playlists;
                }
                self.active_playlist_id = id;
                self.confirm_delete_playlist = None;
                self.playlist_rename_input = id
                    .and_then(|pid| self.playlists.iter().find(|p| p.id == pid))
                    .map(|p| p.name.clone())
                    .unwrap_or_default();
                self.refresh_active_playlist();
                self.queue_visible_artworks()
            }
            Message::DeletePlaylist(id) => {
                self.confirm_delete_playlist = Some(id);
                Task::none()
            }
            Message::CancelConfirmDelete => {
                self.confirm_delete_playlist = None;
                Task::none()
            }
            Message::ConfirmDeletePlaylist(id) => {
                self.confirm_delete_playlist = None;
                if let Ok(db) = self.db.lock() {
                    let _ = db.delete_playlist(id);
                }
                self.pinned_playlist_ids.retain(|x| *x != id);
                if let Ok(db) = self.db.lock() {
                    let _ = db.save_pinned_playlists(&self.pinned_playlist_ids);
                }
                if self.active_playlist_id == Some(id) {
                    self.active_playlist_id = None;
                    self.playlist_entries.clear();
                }
                self.refresh_playlists();
                Task::none()
            }
            Message::TogglePinPlaylist(id) => {
                if let Some(pos) = self.pinned_playlist_ids.iter().position(|x| *x == id) {
                    self.pinned_playlist_ids.remove(pos);
                } else {
                    self.pinned_playlist_ids.insert(0, id);
                    if self.pinned_playlist_ids.len() > 4 {
                        let evicted_id = self.pinned_playlist_ids.pop();
                        if let Some(eid) = evicted_id {
                            if let Some(name) =
                                self.playlists.iter().find(|p| p.id == eid).map(|p| p.name.clone())
                            {
                                self.status_message =
                                    Some(format!("Max 4 pinned — unpinned \"{name}\""));
                            }
                        }
                    }
                }
                if let Ok(db) = self.db.lock() {
                    let _ = db.save_pinned_playlists(&self.pinned_playlist_ids);
                }
                self.refresh_playlists();
                Task::none()
            }
            Message::AddTrackToPlaylist(pid, track) => {
                let inserted = self
                    .db
                    .lock()
                    .ok()
                    .and_then(|db| db.add_track_to_playlist(pid, &track).ok())
                    .unwrap_or(false);
                self.picker_track = None;
                self.refresh_playlists();
                if self.active_playlist_id == Some(pid) {
                    self.refresh_active_playlist();
                }
                self.status_message = Some(if inserted {
                    format!("Added \"{}\" to playlist", track.title)
                } else {
                    format!("\"{}\" is already in playlist", track.title)
                });
                Task::none()
            }
            Message::RemoveFromPlaylist(pid, track_id) => {
                let removed = self
                    .playlist_entries
                    .iter()
                    .find(|e| e.track.id == track_id)
                    .map(|e| (e.track.clone(), e.position, e.repeat_count));
                if let Ok(db) = self.db.lock() {
                    let _ = db.remove_from_playlist(pid, &track_id);
                }
                if let Some((t, pos, rep)) = removed {
                    self.status_message = Some(format!("Removed \"{}\"", t.title));
                    self.last_removed_playlist = Some((pid, t, pos, rep));
                }
                self.refresh_playlists();
                self.refresh_active_playlist();
                Task::none()
            }
            Message::UndoPlaylistRemove => {
                if let Some((pid, track, pos, rep)) = self.last_removed_playlist.take() {
                    if let Ok(db) = self.db.lock() {
                        let _ = db.add_track_to_playlist_at(pid, &track, pos, rep);
                    }
                    self.refresh_playlists();
                    if self.active_playlist_id == Some(pid) {
                        self.refresh_active_playlist();
                    }
                    self.status_message = Some(format!("Restored \"{}\"", track.title));
                }
                Task::none()
            }
            Message::DownloadPlaylistAll => {
                let yt_tracks: Vec<Track> = self
                    .playlist_entries
                    .iter()
                    .map(|e| e.track.clone())
                    .filter(|t| {
                        t.source == TrackSource::YouTube
                            && !self.downloading_ids.contains(&t.id)
                            && self
                                .db
                                .lock()
                                .ok()
                                .and_then(|db| db.get_downloaded_path(&t.id))
                                .map(|p| !std::path::Path::new(&p).exists())
                                .unwrap_or(true)
                    })
                    .collect();
                if yt_tracks.is_empty() {
                    self.status_message =
                        Some("All playlist tracks are already offline".to_string());
                    return Task::none();
                }
                let queued = yt_tracks.len();
                for t in yt_tracks {
                    if !self.pending_downloads.iter().any(|p| p.id == t.id) {
                        self.pending_downloads.push_back(t);
                    }
                }
                self.status_message = Some(format!("Queued {queued} offline downloads"));
                self.drain_pending_downloads()
            }
            Message::RemoveSingleDownload(track_id) => {
                self.close_all_modals();
                let _ = self.remove_single_download_checked(&track_id);
                self.downloads_bytes = downloads_size_bytes();
                self.refresh_library();
                self.status_message = Some("Offline download removed".to_string());
                Task::none()
            }
            Message::ClearSearchHistory => {
                self.search_history.clear();
                if let Ok(db) = self.db.lock() {
                    let _ = db.save_search_history(&self.search_history);
                }
                Task::none()
            }
            Message::ResetDataUsage => {
                self.data_usage_bytes = 0;
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("data_usage_bytes", "0");
                }
                self.status_message = Some("Data usage counter reset".to_string());
                Task::none()
            }
            Message::PrefetchNextDone => Task::none(),
            Message::CycleMinDurationSec => {
                self.min_duration_sec = match self.min_duration_sec {
                    0 => 30,
                    30 => 60,
                    60 => 120,
                    _ => 0,
                };
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("min_duration_sec", &self.min_duration_sec.to_string());
                }
                self.trigger_scan()
            }
            Message::PickProfileAvatar => Task::perform(
                async move {
                    tokio::task::spawn_blocking(scanner::pick_image_native)
                        .await
                        .ok()
                        .flatten()
                },
                Message::ProfileAvatarPicked,
            ),
            Message::ProfileAvatarPicked(Some(src)) => {
                match scanner::save_square_image(&src, "profile_avatar") {
                    Ok(uri) => {
                        if let Ok(db) = self.db.lock() {
                            let _ = db.set_pref("profile_avatar_uri", &uri);
                        }
                        self.profile_avatar_uri = Some(uri.clone());
                        self.artwork_cache.remove(&uri);
                        self.artwork_lru.retain(|k| k != &uri);
                        self.status_message = Some("Profile avatar updated".to_string());
                        return self.queue_visible_artworks();
                    }
                    Err(e) => self.status_message = Some(e),
                }
                Task::none()
            }
            Message::ProfileAvatarPicked(None) => Task::none(),
            Message::PickTrackCover => Task::perform(
                async move {
                    tokio::task::spawn_blocking(scanner::pick_image_native)
                        .await
                        .ok()
                        .flatten()
                },
                Message::TrackCoverPicked,
            ),
            Message::TrackCoverPicked(Some(src)) => {
                if let Some(tid) = self.edit_track_id.clone() {
                    let key = format!("cover_{}", tid.replace(':', "_"));
                    match scanner::save_square_image(&src, &key) {
                        Ok(uri) => {
                            if let Ok(db) = self.db.lock() {
                                let _ = db.update_track_artwork(&tid, &uri);
                            }
                            self.artwork_cache.remove(&uri);
                            self.artwork_lru.retain(|k| k != &uri);
                            self.artwork_inflight.remove(&uri);
                            self.sync_track_artwork(&tid, &uri);
                            self.refresh_library();
                            self.refresh_active_playlist();
                            self.status_message = Some("Custom track cover saved".to_string());
                            return self.queue_visible_artworks();
                        }
                        Err(e) => self.status_message = Some(e),
                    }
                }
                Task::none()
            }
            Message::TrackCoverPicked(None) => Task::none(),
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
            Message::PlayPlaylistEntry { index, shuffle } => {
                if self.playlist_entries.is_empty() {
                    return Task::none();
                }
                let mut tracks: Vec<Track> =
                    self.playlist_entries.iter().map(|e| e.track.clone()).collect();
                let mut repeats: Vec<u8> =
                    self.playlist_entries.iter().map(|e| e.repeat_count).collect();
                let start = if shuffle {
                    let mut pairs: Vec<(Track, u8)> =
                        tracks.into_iter().zip(repeats).collect();
                    pairs.shuffle(&mut rand::rng());
                    tracks = pairs.iter().map(|(t, _)| t.clone()).collect();
                    repeats = pairs.iter().map(|(_, r)| *r).collect();
                    0
                } else {
                    index.min(tracks.len() - 1)
                };
                let first = tracks[start].clone();
                self.flush_session();
                self.queue.set_queue(tracks, start, repeats);
                self.start_current_track(first)
            }
            Message::SetStatsPeriod(p) => {
                self.stats_period = p;
                self.refresh_stats();
                self.queue_visible_artworks()
            }
            Message::SetStatsSource(s) => {
                self.stats_source = s;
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
            Message::ToggleAutoplay => {
                self.autoplay_enabled = !self.autoplay_enabled;
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("autoplay_enabled", if self.autoplay_enabled { "1" } else { "0" });
                }
                Task::none()
            }
            Message::ToggleOfflineMode => {
                self.offline_mode = !self.offline_mode;
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("offline_mode", if self.offline_mode { "1" } else { "0" });
                }
                if self.offline_mode {
                    self.search_seq = self.search_seq.wrapping_add(1);
                    self.discovery_seq = self.discovery_seq.wrapping_add(1);
                    self.is_searching = false;
                    self.discovery_loading = false;
                    self.search_results.clear();
                    self.suggestions.clear();
                    self.search_error = None;
                    self.discovery_error = None;
                    return Task::none();
                }
                self.load_discovery()
            }
            Message::ToggleDiscordRpc => {
                self.discord_rpc_enabled = !self.discord_rpc_enabled;
                self.discord_rpc.set_enabled(self.discord_rpc_enabled);
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref(
                        "discord_rpc_enabled",
                        if self.discord_rpc_enabled { "1" } else { "0" },
                    );
                }
                if self.discord_rpc_enabled {
                    self.sync_discord_presence();
                }
                Task::none()
            }
            Message::ProfileNameInput(v) => {
                let capped: String = v.chars().take(40).collect();
                self.profile_name = capped.clone();
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("profile_name", capped.trim());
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
            Message::BrowseFolder => Task::perform(
                async move {
                    tokio::task::spawn_blocking(scanner::pick_folder_native)
                        .await
                        .ok()
                        .flatten()
                },
                Message::FolderPicked,
            ),
            Message::FolderPicked(Some(path)) => {
                if !self.local_folders.contains(&path) {
                    self.local_folders.push(path);
                    if let Ok(db) = self.db.lock() {
                        let _ = db.save_folders(&self.local_folders);
                    }
                    return self.trigger_scan();
                }
                Task::none()
            }
            Message::FolderPicked(None) => Task::none(),
            Message::CycleMinSizeKb => {
                self.min_size_kb = match self.min_size_kb {
                    0 => 50,
                    50 => 100,
                    100 => 250,
                    250 => 500,
                    _ => 0,
                };
                if let Ok(db) = self.db.lock() {
                    let _ = db.set_pref("min_size_kb", &self.min_size_kb.to_string());
                }
                self.trigger_scan()
            }
            Message::ExcludeInput(v) => {
                self.exclude_input = v;
                Task::none()
            }
            Message::AddExcludedFolder => {
                let raw = self.exclude_input.trim().to_string();
                if !raw.is_empty() && !self.excluded_folders.contains(&raw) {
                    self.excluded_folders.push(raw);
                    self.exclude_input.clear();
                    if let Ok(db) = self.db.lock() {
                        let _ = db.save_excluded_folders(&self.excluded_folders);
                    }
                }
                Task::none()
            }
            Message::RemoveExcludedFolder(idx) => {
                if idx < self.excluded_folders.len() {
                    self.excluded_folders.remove(idx);
                    if let Ok(db) = self.db.lock() {
                        let _ = db.save_excluded_folders(&self.excluded_folders);
                    }
                }
                Task::none()
            }
            Message::AddDefaultMusicFolder => {
                if let Some(music_dir) = dirs::audio_dir() {
                    let p = music_dir.to_string_lossy().to_string();
                    if !self.local_folders.contains(&p) {
                        self.local_folders.push(p);
                        if let Ok(db) = self.db.lock() {
                            let _ = db.save_folders(&self.local_folders);
                        }
                    }
                    return self.trigger_scan();
                }
                self.status_message = Some("No default Music folder found".to_string());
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
                    let _ = db.upsert_tracks_batch(&found);
                }
                self.refresh_library();
                self.status_message = Some(format!("Scanned {count} local audio files"));
                Task::perform(
                    async {
                        let _ = tokio::task::spawn_blocking(
                            crate::audio::cache::enforce_artworks_cache_cap,
                        )
                        .await;
                    },
                    |_| Message::Noop,
                )
            }
            Message::ClearCache => {
                self.cache_bytes = 0;
                self.status_message = Some("Stream cache cleared".to_string());
                Task::perform(
                    async {
                        let _ = tokio::task::spawn_blocking(clear_stream_cache).await;
                    },
                    |_| Message::Noop,
                )
            }
            Message::DownloadTrackOffline(track) => {
                self.close_all_modals();
                let Some(vid) = track.video_id().map(String::from) else {
                    return Task::none();
                };
                if self.downloading_ids.contains(&track.id) {
                    return Task::none();
                }
                if let Ok(db) = self.db.lock() {
                    let _ = db.upsert_track(&track);
                }
                self.downloading_ids.insert(track.id.clone());
                self.status_message = Some(format!("Downloading \"{}\"...", track.title));
                let client = self.http.clone();
                let quality = self.quality;
                let tid = track.id.clone();
                let cache_id = format!("{vid}|{}", quality.as_str());
                let epoch = self.downloads_epoch;
                let epoch_ref = Arc::clone(&self.downloads_epoch_atomic);
                Task::perform(
                    async move {
                        let stream = youtube::extract_audio_excluding(&client, &vid, quality, &[]).await?;
                        let cached = download_stream_cached(
                            &client,
                            &cache_id,
                            &stream.stream_url,
                            &stream.user_agent,
                            &stream.ext,
                        )
                        .await?;
                        if epoch_ref.load(std::sync::atomic::Ordering::Relaxed) != epoch {
                            return Err("Download cancelled".to_string());
                        }
                        tokio::task::spawn_blocking(move || save_offline_copy(&cached, &tid))
                            .await
                            .unwrap_or_else(|_| Err("Download worker failed".to_string()))
                    },
                    move |result| Message::OfflineDownloadDone {
                        epoch,
                        track_id: track.id,
                        result,
                    },
                )
            }
            Message::OfflineDownloadDone {
                epoch,
                track_id,
                result,
            } => {
                self.downloading_ids.remove(&track_id);
                if epoch != self.downloads_epoch {
                    return self.drain_pending_downloads();
                }
                self.downloads_bytes = downloads_size_bytes();
                match result {
                    Ok(path) => {
                        if let Ok(db) = self.db.lock() {
                            let _ = db.set_downloaded_path(&track_id, Some(&path.to_string_lossy()));
                        }
                        self.downloaded_ids.insert(track_id);
                        self.refresh_library();
                        self.status_message = Some("Saved for offline playback".to_string());
                    }
                    Err(e) => {
                        self.status_message = Some(format!("Download failed: {e}"));
                    }
                }
                self.drain_pending_downloads()
            }
            Message::ClearDownloads => {
                self.downloads_epoch = self.downloads_epoch.wrapping_add(1);
                self.downloads_epoch_atomic
                    .store(self.downloads_epoch, std::sync::atomic::Ordering::Relaxed);
                self.pending_downloads.clear();
                if let Ok(db) = self.db.lock() {
                    let _ = db.clear_all_downloaded_paths();
                }
                self.downloaded_ids.clear();
                self.downloads_bytes = 0;
                self.refresh_library();
                self.status_message = Some("Offline downloads cleared".to_string());
                Task::perform(
                    async {
                        let _ = tokio::task::spawn_blocking(clear_all_downloads).await;
                    },
                    |_| Message::Noop,
                )
            }
            Message::ToggleEqEnabled => {
                self.eq.enabled = !self.eq.enabled;
                self.audio.update_eq(self.eq.clone());
                if let Ok(db) = self.db.lock() {
                    let _ = db.save_eq(&self.eq);
                }
                Task::none()
            }
            Message::SelectEqPreset(preset) => {
                self.eq.preset = preset;
                if preset != EqPreset::Custom {
                    self.eq.bands_db = preset.gains_db();
                }
                self.eq.enabled = preset != EqPreset::Flat;
                self.audio.update_eq(self.eq.clone());
                if let Ok(db) = self.db.lock() {
                    let _ = db.save_eq(&self.eq);
                }
                Task::none()
            }
            Message::SetEqBand(idx, val) => {
                if let Some(slot) = self.eq.bands_db.get_mut(idx) {
                    *slot = val.clamp(-12.0, 12.0);
                    self.eq.preset = EqPreset::Custom;
                    self.eq.enabled = true;
                    self.audio.update_eq(self.eq.clone());
                    if let Ok(db) = self.db.lock() {
                        let _ = db.save_eq(&self.eq);
                    }
                }
                Task::none()
            }
            Message::BackupPassphraseInput(v) => {
                self.backup_passphrase = v;
                Task::none()
            }
            Message::BackupPathInput(v) => {
                self.backup_path = v;
                Task::none()
            }
            Message::ExportBackup => {
                let path = PathBuf::from(self.backup_path.trim());
                let res = self
                    .db
                    .lock()
                    .ok()
                    .map(|db| crate::backup::export_to_file(&db, &path, &self.backup_passphrase))
                    .unwrap_or_else(|| Err("Database busy".to_string()));
                match res {
                    Ok(n) => {
                        self.backup_passphrase.clear();
                        self.status_message = Some(format!("Exported {n} tracks to encrypted backup"));
                    }
                    Err(e) => self.status_message = Some(e),
                }
                Task::none()
            }
            Message::ImportBackup => {
                let path = PathBuf::from(self.backup_path.trim());
                let res = self
                    .db
                    .lock()
                    .ok()
                    .map(|db| crate::backup::import_from_file(&db, &path, &self.backup_passphrase))
                    .unwrap_or_else(|| Err("Database busy".to_string()));
                match res {
                    Ok(n) => {
                        self.backup_passphrase.clear();
                        if let Ok(db) = self.db.lock() {
                            let prefs = db.load_prefs();
                            self.user_hash_id = prefs.user_hash_id;
                            self.user_number_id = prefs.user_number_id;
                            self.profile_name = prefs.profile_name;
                            self.theme = prefs.theme;
                            self.lang = prefs.language;
                            self.autoplay_enabled = prefs.autoplay_enabled;
                            self.search_history = prefs.search_history;
                            self.min_duration_sec = prefs.min_duration_sec;
                            self.min_size_kb = prefs.min_size_kb;
                            self.timezone_offset_min = prefs.timezone_offset_min;
                        }
                        self.refresh_library();
                        self.refresh_playlists();
                        self.refresh_stats();
                        self.status_message = Some(format!("Restored {n} tracks from backup"));
                    }
                    Err(e) => self.status_message = Some(e),
                }
                Task::none()
            }
            Message::OpenUrl(url) => {
                open_safe_https_url(url);
                Task::none()
            }
            Message::OpenLatestRelease => {
                if let Some(url) = self.latest_release_url.clone() {
                    open_safe_https_url(&url);
                }
                self.show_update_modal = false;
                self.show_import_modal = false;
                Task::none()
            }
            Message::RequestClearAction(kind) => {
                self.confirm_clear_action = Some(kind);
                Task::none()
            }
            Message::CancelClearAction => {
                self.confirm_clear_action = None;
                Task::none()
            }
            Message::ConfirmClearAction => {
                let kind = self.confirm_clear_action.take();
                match kind {
                    Some("cache") => self.update(Message::ClearCache),
                    Some("downloads") => self.update(Message::ClearDownloads),
                    Some("data") => self.update(Message::ResetDataUsage),
                    _ => Task::none(),
                }
            }
            Message::CheckUpdates => {
                self.update_status = Some("Checking GitHub Releases...".to_string());
                let client = self.http.clone();
                Task::perform(
                    async move { check_latest_release(&client).await },
                    |result| Message::UpdateCheckFinished {
                        silent: false,
                        result,
                    },
                )
            }
            Message::UpdateCheckFinished { silent, result } => {
                match result {
                    Ok((tag, html_url, notes)) => {
                        let current = env!("CARGO_PKG_VERSION");
                        if is_newer_version(current, &tag) {
                            self.update_status =
                                Some(format!("Update available: {tag} (current: v{current})"));
                            self.update_tag = Some(tag.clone());
                            self.latest_release_url = Some(html_url);
                            self.latest_release_notes = notes;
                            let already_dismissed =
                                self.dismissed_update_tag.as_deref() == Some(tag.as_str());
                            if !self.show_whats_new && (!silent || !already_dismissed) {
                                self.show_update_modal = true;
                            }
                        } else {
                            self.update_tag = None;
                            self.latest_release_url = None;
                            self.latest_release_notes = None;
                            self.show_update_modal = false;
                            if !silent {
                                self.update_status = Some(format!("Up to date (v{current})"));
                            }
                        }
                    }
                    Err(e) => {
                        if !silent {
                            self.update_status = Some(format!("Update check failed: {e}"));
                        }
                    }
                }
                Task::none()
            }
            Message::DismissUpdateModal => {
                self.dismissed_update_tag = self.update_tag.clone();
                self.show_update_modal = false;
                self.show_import_modal = false;
                Task::none()
            }
            Message::DismissWhatsNew => {
                self.show_whats_new = false;
                if let Some(tag) = self.update_tag.as_deref() {
                    if self.latest_release_url.is_some()
                        && self.dismissed_update_tag.as_deref() != Some(tag)
                    {
                        self.show_update_modal = true;
                    }
                }
                Task::none()
            }
            Message::ToggleRomanizeLyrics => {
                self.romanize_lyrics = !self.romanize_lyrics;
                Task::none()
            }
            Message::ExportLyricCard => {
                let Some(track) = self.queue.current() else {
                    return Task::none();
                };
                let quote = self
                    .active_lyric_index()
                    .and_then(|i| self.lyrics_lines.get(i))
                    .or_else(|| self.lyrics_lines.first())
                    .map(|l| l.text.as_str())
                    .unwrap_or(track.title.as_str());
                let img = crate::share_card::render_lyric_png(
                    quote,
                    &track.title,
                    &track.artist,
                    &self.formatted_user_id(),
                );
                match crate::share_card::save_card_png(&img, "lyric") {
                    Ok(p) => {
                        self.status_message = Some(format!("Saved lyric card: {}", p.display()));
                    }
                    Err(e) => self.status_message = Some(e),
                }
                Task::none()
            }
            Message::BootSizesReady {
                cache_bytes,
                downloads_bytes,
            } => {
                self.cache_bytes = cache_bytes;
                if downloads_bytes != u64::MAX {
                    self.downloads_bytes = downloads_bytes;
                }
                Task::none()
            }
            Message::CardPreviewReady { seq, pixels } => {
                if seq == self.card_preview_seq && self.card_preview_open {
                    let (w, h, rgba) = pixels;
                    self.card_preview_handle = Some(ImageHandle::from_rgba(w, h, rgba));
                }
                Task::none()
            }
            Message::Tick => {
                if self.sync_enabled {
                    let mut pending_cmds: Vec<RemoteControlCmd> = Vec::new();
                    if let Some(holder) = &self.sync_server {
                        if let Ok(guard) = holder.lock() {
                            if let Some(srv) = guard.as_ref() {
                                let cur = srv.state.current_bundle();
                                let rotated = self
                                    .sync_bundle
                                    .as_ref()
                                    .map(|b| b.pin != cur.pin)
                                    .unwrap_or(true);
                                if rotated || sync::now_secs() > cur.expires_at {
                                    let active = if sync::now_secs() > cur.expires_at {
                                        srv.state.regenerate_bundle()
                                    } else {
                                        cur
                                    };
                                    self.sync_qr_handle = sync::render_qr_png(&active.qr_uri, 220)
                                        .map(iced::widget::image::Handle::from_bytes);
                                    self.sync_bundle = Some(active);
                                    if let Ok(db) = self.db.lock() {
                                        let next_peers = db.list_sync_peers().unwrap_or_default();
                                        if next_peers.len() > self.sync_peers.len() {
                                            self.show_sync_qr = false;
                                        }
                                        self.sync_peers = next_peers;
                                    }
                                }
                                let (title, artist) = self
                                    .queue
                                    .current()
                                    .map(|t| (t.title.clone(), t.artist.clone()))
                                    .unwrap_or_default();
                                srv.state.update_snapshot(PlayerSnapshot {
                                    title,
                                    artist,
                                    position_ms: self.position_ms,
                                    duration_ms: self.duration_ms,
                                    is_playing: self.is_playing,
                                });
                                pending_cmds = srv.state.drain_commands();
                            }
                        }
                    }
                    for cmd in pending_cmds {
                        match cmd {
                            RemoteControlCmd::Play => {
                                if !self.is_playing {
                                    let _ = self.update(Message::TogglePlayPause);
                                }
                            }
                            RemoteControlCmd::Pause => {
                                if self.is_playing {
                                    let _ = self.update(Message::TogglePlayPause);
                                }
                            }
                            RemoteControlCmd::TogglePlay => {
                                let _ = self.update(Message::TogglePlayPause);
                            }
                            RemoteControlCmd::Next => {
                                return self.update(Message::SkipNext);
                            }
                            RemoteControlCmd::Prev => {
                                return self.update(Message::SkipPrevious);
                            }
                            RemoteControlCmd::Seek(ms) => {
                                let clamped = ms.min(self.duration_ms);
                                return self.update(Message::SeekToMs(clamped));
                            }
                        }
                    }
                }
                if self.ai_control_enabled {
                    let mut pending_ipc: Vec<IpcCommand> = Vec::new();
                    if let Some(srv) = &self.ipc_server {
                        let current = self.queue.current();
                        let (title, artist, is_liked) = current
                            .map(|t| (t.title.clone(), t.artist.clone(), t.is_liked))
                            .unwrap_or_default();
                        srv.state.update_snapshot(IpcSnapshot {
                            title,
                            artist,
                            position_ms: self.position_ms,
                            duration_ms: self.duration_ms,
                            is_playing: self.is_playing,
                            volume: self.volume,
                            queue_len: self.queue.items.len(),
                            is_liked,
                            lyrics: self.lyrics_lines.iter().map(|l| l.text.clone()).collect(),
                            stats_total_ms: self.stats_total_ms,
                            stats_streak_days: self.stats_streak_days,
                            stats_date_range: self.stats_date_range.clone(),
                            stats_top_count: self.stats_items.len(),
                        });
                        pending_ipc = srv.state.drain_commands();
                    }
                    for cmd in pending_ipc {
                        match cmd {
                            IpcCommand::Play => {
                                if !self.is_playing {
                                    let _ = self.update(Message::TogglePlayPause);
                                }
                            }
                            IpcCommand::Pause => {
                                if self.is_playing {
                                    let _ = self.update(Message::TogglePlayPause);
                                }
                            }
                            IpcCommand::Toggle => {
                                let _ = self.update(Message::TogglePlayPause);
                            }
                            IpcCommand::Next => {
                                return self.update(Message::SkipNext);
                            }
                            IpcCommand::Previous => {
                                return self.update(Message::SkipPrevious);
                            }
                            IpcCommand::Seek(ms) => {
                                let clamped = ms.min(self.duration_ms);
                                return self.update(Message::SeekToMs(clamped));
                            }
                            IpcCommand::SetVolume(v) => {
                                let _ = self.update(Message::VolumeChanged(v));
                            }
                            IpcCommand::ToggleLike => {
                                if let Some(track) = self.queue.current().cloned() {
                                    let _ = self.update(Message::ToggleLike(track));
                                }
                            }
                            IpcCommand::RefreshPlaylists => {
                                self.refresh_playlists();
                            }
                            IpcCommand::ForwardToAndroid { cmd, position_ms } => {
                                if let Some(holder) = &self.sync_server {
                                    if let Ok(guard) = holder.lock() {
                                        if let Some(srv) = guard.as_ref() {
                                            srv.state.queue_android_cmd(cmd, position_ms);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if let Some(rem) = self.sleep_remaining_sec {
                    if rem > 0 && self.is_playing {
                        self.sleep_accum_ms += 250;
                        if self.sleep_accum_ms >= 1000 {
                            self.sleep_accum_ms -= 1000;
                            let next = rem.saturating_sub(1);
                            if next == 0 {
                                self.sleep_remaining_sec = None;
                                self.sleep_accum_ms = 0;
                                self.audio.pause();
                                self.flush_session();
                                self.is_playing = false;
                            } else {
                                self.sleep_remaining_sec = Some(next);
                            }
                        }
                    }
                } else {
                    self.sleep_accum_ms = 0;
                }

                let snap = self.audio.snapshot();
                let had_new_error = snap.error_seq != self.last_error_seq;
                if had_new_error {
                    self.last_error_seq = snap.error_seq;
                    if let Some(err) = snap.error {
                        self.status_message = Some(err);
                    }
                    self.pending_audio_start = false;
                }
                if self.pending_audio_start {
                    if snap.is_playing {
                        self.pending_audio_start = false;
                        self.is_playing = true;
                    } else if had_new_error {
                        self.is_playing = false;
                    }
                } else {
                    self.is_playing = snap.is_playing;
                }
                self.position_ms = snap.position_ms;
                if snap.duration_ms > 0 {
                    self.duration_ms = snap.duration_ms;
                }
                self.sync_discord_presence();
                if self.is_playing {
                    self.session_accum_ms += 250;
                    if self.tab == NavTab::NowPlaying || self.right_panel == RightPanel::Lyrics {
                        if let Some(active) = self.active_lyric_index() {
                            if self.last_scrolled_lyric != Some(active) && self.lyrics_lines.len() > 4 {
                                self.last_scrolled_lyric = Some(active);
                                let denom = (self.lyrics_lines.len() - 1) as f32;
                                let ratio = ((active as f32 - 2.0).max(0.0) / denom).clamp(0.0, 1.0);
                                let scroll_id = if self.tab == NavTab::NowPlaying {
                                    "sonora-lyrics-scroll"
                                } else {
                                    "sonora-right-panel-scroll"
                                };
                                return iced::widget::operation::snap_to(
                                    iced::widget::Id::new(scroll_id),
                                    iced::widget::scrollable::RelativeOffset {
                                        x: Some(0.0),
                                        y: Some(ratio),
                                    },
                                );
                            }
                        }
                    }
                    if self.duration_ms > 10_000 && self.position_ms >= (self.duration_ms * 7) / 10 {
                        let cur_id = self.queue.current().map(|t| t.id.clone());
                        if cur_id.is_some() && self.prefetched_for_track_id != cur_id && !self.offline_mode {
                            if let Some(next_idx) = self.queue.current_index.map(|i| i + 1) {
                                if let Some(next_track) = self.queue.items.get(next_idx).cloned() {
                                    if let Some(vid) = next_track.video_id().map(String::from) {
                                        self.prefetched_for_track_id = cur_id;
                                        let client = self.http.clone();
                                        let q = self.quality;
                                        let cid = format!("{vid}|{}", q.as_str());
                                        return Task::perform(
                                            async move {
                                                let _ok = match youtube::extract_audio_excluding(&client, &vid, q, &[]).await {
                                                    Ok(st) => download_stream_cached(&client, &cid, &st.stream_url, &st.user_agent, &st.ext).await.is_ok(),
                                                    Err(_) => false,
                                                };
                                            },
                                            |_| Message::PrefetchNextDone,
                                        );
                                    }
                                }
                            }
                        }
                    }
                }

                if snap.ended_seq != self.last_ended_seq {
                    self.last_ended_seq = snap.ended_seq;
                    self.flush_session();
                    if self.sleep_end_of_track {
                        self.sleep_end_of_track = false;
                        self.is_playing = false;
                        self.position_ms = 0;
                        return Task::none();
                    }
                    if let Some(next) = self.queue.next(true).cloned() {
                        return self.start_current_track(next);
                    }
                    if self.autoplay_enabled && !self.offline_mode && !self.is_fetching_autoplay {
                        if let Some(vid) = self.queue.current().and_then(|t| t.video_id()).map(String::from) {
                            self.autoplay_seq = self.autoplay_seq.wrapping_add(1);
                            let seq = self.autoplay_seq;
                            self.is_fetching_autoplay = true;
                            let client = self.http.clone();
                            return Task::perform(
                                async move { (seq, youtube::fetch_related_tracks(&client, &vid, 8).await) },
                                |(seq, items)| Message::AutoplayLoaded { seq, items },
                            );
                        }
                    }
                }
                Task::none()
            }
            Message::AnimTick => {
                if self.is_playing {
                    self.anim_phase = (self.anim_phase + 0.22).rem_euclid(std::f32::consts::TAU);
                    let raw = (self.audio.audio_level() * 3.0).clamp(0.0, 1.0);
                    self.audio_level = self.audio_level * 0.55 + raw * 0.45;
                } else {
                    self.audio_level *= 0.6;
                }
                Task::none()
            }
            Message::ToggleLanSync => {
                if self.sync_enabled {
                    self.sync_enabled = false;
                    self.show_sync_qr = false;
                    if let Some(holder) = self.sync_server.take() {
                        if let Ok(mut guard) = holder.lock() {
                            if let Some(srv) = guard.take() {
                                srv.stop();
                            }
                        }
                    }
                    self.sync_bundle = None;
                    self.sync_qr_handle = None;
                    self.sync_error = None;
                    Task::none()
                } else {
                    self.sync_error = None;
                    let db = Arc::clone(&self.db);
                    let host_snr_id = self.formatted_user_id();
                    let host_name = std::env::var("HOSTNAME")
                        .or_else(|_| std::env::var("COMPUTERNAME"))
                        .ok()
                        .filter(|s| !s.trim().is_empty())
                        .unwrap_or_else(|| "Sonora Desktop".to_string());
                    Task::perform(
                        async move {
                            let srv =
                                RunningSyncServer::start(db, host_name, host_snr_id).await?;
                            let bundle = srv.state.current_bundle();
                            let qr_png = sync::render_qr_png(&bundle.qr_uri, 220);
                            Ok(SyncStartPayload {
                                server: Arc::new(Mutex::new(Some(srv))),
                                bundle,
                                qr_png,
                            })
                        },
                        Message::SyncServerStarted,
                    )
                }
            }
            Message::ToggleSyncQr => {
                self.show_sync_qr = !self.show_sync_qr;
                Task::none()
            }
            Message::ToggleAiControl => {
                if self.ai_control_enabled {
                    self.ai_control_enabled = false;
                    self.ipc_error = None;
                    if let Some(srv) = self.ipc_server.take() {
                        srv.stop();
                    }
                } else {
                    match RunningIpcServer::start(Arc::clone(&self.db)) {
                        Ok(srv) => {
                            self.ai_control_enabled = true;
                            self.ipc_server = Some(srv);
                            self.ipc_error = None;
                        }
                        Err(err) => {
                            self.ai_control_enabled = false;
                            self.ipc_error = Some(err);
                        }
                    }
                }
                Task::none()
            }
            Message::SyncServerStarted(res) => {
                match res {
                    Ok(payload) => {
                        self.sync_enabled = true;
                        self.sync_server = Some(payload.server);
                        self.sync_qr_handle = payload
                            .qr_png
                            .map(iced::widget::image::Handle::from_bytes);
                        self.sync_bundle = Some(payload.bundle);
                        self.sync_error = None;
                        if let Ok(db) = self.db.lock() {
                            self.sync_peers = db.list_sync_peers().unwrap_or_default();
                        }
                        self.show_sync_qr = self.sync_peers.is_empty();
                    }
                    Err(err) => {
                        self.sync_enabled = false;
                        self.sync_error = Some(err);
                    }
                }
                Task::none()
            }
            Message::RegenerateSyncPin => {
                if let Some(holder) = &self.sync_server {
                    if let Ok(guard) = holder.lock() {
                        if let Some(srv) = guard.as_ref() {
                            let bundle = srv.state.regenerate_bundle();
                            self.sync_qr_handle = sync::render_qr_png(&bundle.qr_uri, 220)
                                .map(iced::widget::image::Handle::from_bytes);
                            self.sync_bundle = Some(bundle);
                        }
                    }
                }
                Task::none()
            }
            Message::CopySyncUri => {
                if let Some(bundle) = &self.sync_bundle {
                    let uri = bundle.qr_uri.clone();
                    self.status_message = Some("Copied pairing link".to_string());
                    return iced::clipboard::write(uri);
                }
                Task::none()
            }
            Message::RevokeSyncPeer(peer_id) => {
                if let Some(holder) = &self.sync_server {
                    if let Ok(guard) = holder.lock() {
                        if let Some(srv) = guard.as_ref() {
                            srv.state.clear_commands();
                        }
                    }
                }
                if let Ok(db) = self.db.lock() {
                    let _ = db.revoke_sync_peer(&peer_id);
                    self.sync_peers = db.list_sync_peers().unwrap_or_default();
                }
                self.status_message = Some("Device revoked".to_string());
                Task::none()
            }
            Message::DismissStatus => {
                self.status_message = None;
                Task::none()
            }
            Message::StartSidebarResize => {
                self.is_resizing_sidebar = true;
                Task::none()
            }
            Message::SidebarResizeMove(x) => {
                if self.is_resizing_sidebar {
                    // Subtract 8px outer gutter + 2px spacing + half of 6px resize handle.
                    self.sidebar_width = (x - 13.0).clamp(180.0, 360.0);
                }
                Task::none()
            }
            Message::EndSidebarResize => {
                if self.is_resizing_sidebar {
                    self.is_resizing_sidebar = false;
                    let w = self.sidebar_width.clamp(180.0, 360.0);
                    if let Ok(db) = self.db.lock() {
                        let _ = db.set_pref("sidebar_width", &format!("{w:.0}"));
                    }
                }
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

    pub fn close_all_modals(&mut self) {
        self.picker_track = None;
        self.edit_track_id = None;
        self.menu_track = None;
        self.eq_modal_open = false;
    }

    pub fn home_artists(&self) -> Vec<(String, Option<String>)> {
        let mut idx_by_key: HashMap<String, usize> = HashMap::new();
        let mut out: Vec<(String, Option<String>)> = Vec::new();
        let ignored = [
            "",
            "youtube",
            "youtube music",
            "local audio",
            "local folder",
            "unknown artist",
        ];
        for t in self.history.iter().chain(self.discovery_tracks.iter()) {
            let clean = t.artist.replace(" - Topic", "");
            let name = clean.trim();
            let key = name.to_ascii_lowercase();
            if name.len() < 2 || ignored.contains(&key.as_str()) {
                continue;
            }
            if let Some(&idx) = idx_by_key.get(&key) {
                if out[idx].1.is_none() && t.artwork_uri.is_some() {
                    out[idx].1 = t.artwork_uri.clone();
                }
                continue;
            }
            if out.len() >= 10 {
                continue;
            }
            idx_by_key.insert(key, out.len());
            out.push((name.to_string(), t.artwork_uri.clone()));
        }
        out
    }

    fn sync_discord_presence(&mut self) {
        if !self.discord_rpc_enabled {
            self.last_discord_key = None;
            return;
        }
        if let Some(track) = self.queue.current() {
            let bucket = self.position_ms / 2000;
            let key = (track.id.clone(), self.is_playing, bucket);
            if self.last_discord_key.as_ref() == Some(&key) {
                return;
            }
            self.last_discord_key = Some(key);
            self.discord_rpc.update(PresenceTrack {
                title: track.title.clone(),
                artist: track.artist.replace(" - Topic", "").trim().to_string(),
                artwork_url: track.artwork_uri.clone(),
                position_ms: self.position_ms,
                duration_ms: self.duration_ms,
                is_playing: self.is_playing,
            });
        } else if self.last_discord_key.take().is_some() {
            self.discord_rpc.clear();
        }
    }

    fn load_discovery(&mut self) -> Task<Message> {
        self.discovery_seq = self.discovery_seq.wrapping_add(1);
        let seq = self.discovery_seq;
        self.discovery_loading = true;
        self.discovery_error = None;
        let queries = if let Some(genre) = self.home_genre.clone() {
            let enriched = if genre.to_ascii_lowercase().contains("hits")
                || genre.to_ascii_lowercase().contains("music")
            {
                genre
            } else {
                format!("{genre} music")
            };
            vec![enriched]
        } else {
            let (top_artists, liked_artists) = self
                .db
                .lock()
                .ok()
                .map(|db| (db.top_artists_for_discovery(), db.list_liked_artist_names()))
                .unwrap_or_default();
            build_discovery_queries(&top_artists, &liked_artists)
        };
        let client = self.http.clone();
        Task::perform(
            async move {
                let mut combined = Vec::new();
                let mut last_err = None;
                for q in queries {
                    match youtube::search(&client, &q, 14).await {
                        Ok(items) => combined.extend(items),
                        Err(e) => last_err = Some(e),
                    }
                }
                let filtered: Vec<Track> =
                    filter_single_tracks(combined).into_iter().take(16).collect();
                if filtered.is_empty() {
                    if let Some(err) = last_err {
                        return (seq, Err(err));
                    }
                }
                (seq, Ok(filtered))
            },
            |(seq, result)| Message::DiscoveryLoaded { seq, result },
        )
    }

    fn run_search(&mut self) -> Task<Message> {
        let q = self.search_query.trim().to_string();
        if q.is_empty() {
            return Task::none();
        }
        self.tab = NavTab::Search;
        self.search_error = None;
        if q.chars().count() >= 2 {
            self.search_history.retain(|h| !h.eq_ignore_ascii_case(&q));
            self.search_history.insert(0, q.clone());
            self.search_history.truncate(10);
            if let Ok(db) = self.db.lock() {
                let _ = db.save_search_history(&self.search_history);
            }
        }
        if let Ok(db) = self.db.lock() {
            self.local_search_results = db.search_local(&q).unwrap_or_default();
        }
        if self.offline_mode {
            self.search_results.clear();
            self.is_searching = false;
            return self.queue_visible_artworks();
        }
        self.search_seq = self.search_seq.wrapping_add(1);
        let seq = self.search_seq;
        self.is_searching = true;
        let client = self.http.clone();
        Task::perform(
            async move { (seq, youtube::search(&client, &q, 18).await) },
            |(seq, result)| Message::SearchFinished { seq, result },
        )
    }

    fn trigger_scan(&self) -> Task<Message> {
        let folders = self.local_folders.clone();
        let min_kb = self.min_size_kb;
        let min_dur = self.min_duration_sec;
        let excluded = self.excluded_folders.clone();
        Task::perform(
            async move {
                tokio::task::spawn_blocking(move || {
                    scanner::scan_folders(&folders, min_kb, min_dur, &excluded)
                })
                .await
                .unwrap_or_default()
            },
            Message::ScanFinished,
        )
    }

    fn start_current_track(&mut self, track: Track) -> Task<Message> {
        if let Ok(db) = self.db.lock() {
            let _ = db.upsert_track(&track);
        }
        self.stream_seq = self.stream_seq.wrapping_add(1);
        self.autoplay_seq = self.autoplay_seq.wrapping_add(1);
        let stream_seq = self.stream_seq;
        self.duration_ms = track.duration_ms;
        self.position_ms = 0;
        self.session_accum_ms = 0;
        self.active_stream_client = None;
        self.prefetched_for_track_id = None;
        self.status_message = None;

        let art_task = self.queue_visible_artworks();
        let hero_task = self.ensure_hero_artwork_loaded();
        let lyrics_task = if self.right_panel == RightPanel::Lyrics || self.tab == NavTab::NowPlaying
        {
            self.ensure_lyrics_loaded()
        } else {
            self.lyrics_track_id = None;
            self.clear_lyrics_lines();
            Task::none()
        };

        let offline_path = self
            .db
            .lock()
            .ok()
            .and_then(|db| db.get_downloaded_path(&track.id))
            .filter(|p| std::path::Path::new(p).exists());

        let play_task = if let Some(path) = offline_path {
            self.is_loading_stream = false;
            self.is_playing = true;
            self.pending_audio_start = true;
            self.active_stream_client = Some("OFFLINE".to_string());
            self.audio.play_file(PathBuf::from(path), 0, self.speed);
            self.sync_discord_presence();
            Task::none()
        } else if let Some(path) = track.local_path.clone() {
            self.is_loading_stream = false;
            self.is_playing = true;
            self.pending_audio_start = true;
            self.active_stream_client = Some("LOCAL".to_string());
            self.audio.play_file(PathBuf::from(path), 0, self.speed);
            self.sync_discord_presence();
            Task::none()
        } else if self.offline_mode {
            self.is_loading_stream = false;
            self.is_playing = false;
            self.pending_audio_start = false;
            self.audio.stop();
            self.status_message = Some("Offline mode is on. Choose a local track.".to_string());
            Task::none()
        } else if let Some(vid) = track.video_id().map(String::from) {
            self.is_loading_stream = true;
            self.pending_audio_start = false;
            let client = self.http.clone();
            let quality = self.quality;
            let track_id = track.id.clone();
            let cache_id = format!("{vid}|{}", quality.as_str());
            Task::perform(
                async move {
                    let mut excluded: Vec<String> = Vec::new();
                    let mut last_err = String::from("No audio stream available");
                    for _ in 0..4 {
                        let stream =
                            match youtube::extract_audio_excluding(&client, &vid, quality, &excluded)
                                .await
                            {
                                Ok(s) => s,
                                Err(e) => {
                                    last_err = e;
                                    break;
                                }
                            };
                        let client_name = stream.client_name.clone();
                        match download_stream_cached(
                            &client,
                            &cache_id,
                            &stream.stream_url,
                            &stream.user_agent,
                            &stream.ext,
                        )
                        .await
                        {
                            Ok(path) => return Ok((client_name, path)),
                            Err(direct_err) => {
                                if let Some(hls_url) = stream.hls_url.as_deref() {
                                    if let Ok(path) = download_hls_cached(
                                        &client,
                                        &cache_id,
                                        hls_url,
                                        &stream.user_agent,
                                    )
                                    .await
                                    {
                                        return Ok((format!("{client_name} HLS"), path));
                                    }
                                }
                                last_err = youtube::friendly_playback_error(&direct_err);
                                excluded.push(client_name);
                            }
                        }
                    }
                    Err(last_err)
                },
                move |res: Result<(String, PathBuf), String>| match res {
                    Ok((client_name, path)) => Message::StreamResolved {
                        seq: stream_seq,
                        track_id,
                        client_name,
                        result: Ok(path),
                    },
                    Err(e) => Message::StreamResolved {
                        seq: stream_seq,
                        track_id,
                        client_name: String::new(),
                        result: Err(e),
                    },
                },
            )
        } else {
            self.status_message = Some("Unsupported track source".to_string());
            Task::none()
        };

        Task::batch([art_task, hero_task, lyrics_task, play_task])
    }

    fn ensure_hero_artwork_loaded(&mut self) -> Task<Message> {
        let Some(url) = self
            .queue
            .current()
            .and_then(|t| t.artwork_uri.clone())
        else {
            self.now_playing_artwork = None;
            self.now_playing_artwork_inflight = None;
            return Task::none();
        };
        if !url.starts_with("https://") && !url.starts_with("file://") {
            return Task::none();
        }
        if self.now_playing_artwork.as_ref().map(|(k, _)| k.as_str()) == Some(url.as_str())
            || self.now_playing_artwork_inflight.as_deref() == Some(url.as_str())
        {
            return Task::none();
        }
        self.now_playing_artwork_inflight = Some(url.clone());
        let client = self.http.clone();
        Task::perform(
            async move {
                let pixels = fetch_hero_artwork_rgba(&client, &url).await;
                (url, pixels)
            },
            |(key, pixels)| Message::HeroArtworkLoaded { key, pixels },
        )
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
        self.clear_lyrics_lines();

        let cached_lyrics = self
            .db
            .lock()
            .ok()
            .and_then(|db| db.get_cached_lyrics(&track.id));
        if let Some((synced, plain)) = cached_lyrics {
            let raw = synced.or(plain).unwrap_or_default();
            if !raw.is_empty() {
                self.set_lyrics_lines(parse_lrc(&raw));
                self.lyrics_loading = false;
                return Task::none();
            }
        }
        if self.offline_mode {
            self.lyrics_loading = false;
            return Task::none();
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
                let found =
                    lyrics::fetch_lyrics(&client, &title, &artist, dur_sec, vid.as_deref()).await;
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
                if track.source == TrackSource::YouTube
                    && self.active_stream_client.as_deref() != Some("OFFLINE")
                {
                    let kbps = match self.quality {
                        AudioQuality::Low => 64u64,
                        AudioQuality::Medium => 128u64,
                        AudioQuality::High => 256u64,
                    };
                    self.data_usage_bytes = self.data_usage_bytes.saturating_add((ms * kbps) / 8);
                    if let Ok(db) = self.db.lock() {
                        let _ = db.set_pref("data_usage_bytes", &self.data_usage_bytes.to_string());
                    }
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

    fn sync_track_metadata(&mut self, id: &str, title: &str, artist: &str, album: Option<&str>) {
        for list in [
            &mut self.search_results,
            &mut self.local_search_results,
            &mut self.discovery_tracks,
            &mut self.tracks,
            &mut self.queue.items,
            &mut self.history,
            &mut self.artist_tracks,
        ] {
            for t in list.iter_mut() {
                if t.id == id {
                    t.title = title.to_string();
                    t.artist = artist.to_string();
                    t.album = album.map(String::from);
                }
            }
        }
    }

    fn sync_track_artwork(&mut self, id: &str, uri: &str) {
        for list in [
            &mut self.search_results,
            &mut self.local_search_results,
            &mut self.discovery_tracks,
            &mut self.tracks,
            &mut self.queue.items,
            &mut self.history,
            &mut self.artist_tracks,
        ] {
            for t in list.iter_mut() {
                if t.id == id {
                    t.artwork_uri = Some(uri.to_string());
                }
            }
        }
    }

    fn remove_single_download_checked(&mut self, track_id: &str) -> bool {
        let mut removed = false;
        let dl_root = crate::audio::cache::downloads_dir().canonicalize().ok();
        if let Ok(db) = self.db.lock() {
            if let Some(raw_path) = db.get_downloaded_path(track_id) {
                if let (Some(root), Ok(canon)) = (&dl_root, PathBuf::from(&raw_path).canonicalize())
                {
                    if canon.starts_with(root) && canon.is_file() {
                        let _ = std::fs::remove_file(canon);
                        removed = true;
                    }
                }
            }
            let _ = db.set_downloaded_path(track_id, None);
        }
        self.downloaded_ids.remove(track_id);
        removed
    }

    fn sync_like_flag(&mut self, id: &str, liked: bool) {
        for list in [
            &mut self.search_results,
            &mut self.local_search_results,
            &mut self.discovery_tracks,
            &mut self.tracks,
            &mut self.queue.items,
            &mut self.history,
        ] {
            for t in list.iter_mut() {
                if t.id == id {
                    t.is_liked = liked;
                }
            }
        }
        for e in self.playlist_entries.iter_mut() {
            if e.track.id == id {
                e.track.is_liked = liked;
            }
        }
        if let Some(m) = self.menu_track.as_mut() {
            if m.id == id {
                m.is_liked = liked;
            }
        }
    }

    fn apply_library_sort(&mut self) {
        match self.library_sort {
            LibrarySort::Recent => {}
            LibrarySort::Title => self
                .tracks
                .sort_by_key(|t| t.title.to_ascii_lowercase()),
            LibrarySort::Artist => self
                .tracks
                .sort_by_key(|t| (t.artist.to_ascii_lowercase(), t.title.to_ascii_lowercase())),
        }
    }

    fn refresh_library(&mut self) {
        if let Ok(db) = self.db.lock() {
            self.tracks = match self.library_filter {
                LibraryFilter::All => db.list_tracks(None, false).unwrap_or_default(),
                LibraryFilter::Liked => db.list_tracks(None, true).unwrap_or_default(),
                LibraryFilter::History => db.list_history(50).unwrap_or_default(),
                LibraryFilter::Downloads => db.list_downloads().unwrap_or_default(),
                LibraryFilter::Local => {
                    db.list_tracks(Some(TrackSource::Local), false).unwrap_or_default()
                }
            };
            self.history = db.list_history(30).unwrap_or_default();
            self.downloaded_ids = db.list_downloaded_ids();
            self.offline_count = self.downloaded_ids.len();
            self.local_count = db.count_tracks_by_source(TrackSource::Local);
        }
        self.apply_library_sort();
    }

    fn refresh_playlists(&mut self) {
        if let Ok(db) = self.db.lock() {
            let mut list = db.list_playlists().unwrap_or_default();
            let pinned = &self.pinned_playlist_ids;
            list.sort_by_key(|pl| {
                if let Some(idx) = pinned.iter().position(|x| *x == pl.id) {
                    (0usize, idx)
                } else {
                    (1usize, 0usize)
                }
            });
            self.playlists = list;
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
        let src = match self.stats_source {
            StatsSourceFilter::All => None,
            StatsSourceFilter::YouTube => Some(TrackSource::YouTube),
            StatsSourceFilter::Local => Some(TrackSource::Local),
        };
        if let Ok(db) = self.db.lock() {
            if let Ok(summary) = db.list_stats(self.stats_period, src, self.timezone_offset_min) {
                self.stats_total_ms = summary.total_ms;
                self.stats_yt_ms = summary.yt_ms;
                self.stats_local_ms = summary.local_ms;
                self.stats_streak_days = summary.streak_days;
                self.stats_date_range = summary.date_range;
                self.stats_items = summary.items;
            }
            self.stats_top_artists =
                db.top_artists_stats(self.stats_period, src, self.timezone_offset_min);
        }
    }

    pub fn timezone_label(&self) -> &'static str {
        match self.timezone_offset_min {
            None => "Local",
            Some(420) => "WIB (+7)",
            Some(480) => "WITA (+8)",
            Some(540) => "WIT (+9)",
            Some(0) => "UTC",
            Some(-300) => "US-E (-5)",
            Some(-480) => "US-W (-8)",
            Some(_) => "Custom",
        }
    }

    fn stats_period_label(&self) -> &'static str {
        match self.stats_period {
            StatsPeriod::Today => "Today",
            StatsPeriod::Week => "This Week",
            StatsPeriod::Month => "This Month",
            StatsPeriod::AllTime => "All Time",
        }
    }

    fn wrapped_options(&self, format: crate::share_card::CardFormat) -> crate::share_card::WrappedOptions {
        crate::share_card::WrappedOptions {
            format,
            top_n: self.card_top_n,
            backdrop: self.card_backdrop,
            show_user_id: self.card_show_id,
            show_data_usage_mb: self
                .card_show_data
                .then_some((self.data_usage_bytes as f64) / (1024.0 * 1024.0)),
            date_range: self.stats_date_range.clone(),
            yt_ms: self.stats_yt_ms,
            local_ms: self.stats_local_ms,
            timezone_label: self.timezone_label().to_string(),
        }
    }

    fn formatted_user_id(&self) -> String {
        format!("{} · #{}", self.user_hash_id, self.user_number_id)
    }

    fn leave_tab_cleanup(&mut self, next: NavTab) {
        self.close_all_modals();
        self.confirm_delete_track = None;
        self.confirm_delete_playlist = None;
        self.confirm_bulk_delete = false;
        if next != NavTab::Stats {
            self.card_preview_handle = None;
            self.card_preview_open = false;
        }
        if next != NavTab::Library {
            self.select_mode = false;
            self.selected_track_ids.clear();
        }
    }

    fn push_nav_back(&mut self, tab: NavTab) {
        self.nav_back.push(tab);
        if self.nav_back.len() > MAX_NAV_BACK {
            self.nav_back.remove(0);
        }
    }

    pub fn visible_library_tracks(&self) -> Vec<&Track> {
        let q = self.library_search.trim().to_ascii_lowercase();
        if q.is_empty() {
            return self.tracks.iter().collect();
        }
        self.tracks
            .iter()
            .filter(|t| {
                t.title.to_ascii_lowercase().contains(&q)
                    || t.artist.to_ascii_lowercase().contains(&q)
                    || t.album
                        .as_deref()
                        .unwrap_or("")
                        .to_ascii_lowercase()
                        .contains(&q)
            })
            .collect()
    }

    fn build_queue_for_source(&self, source: QueueSource) -> Vec<Track> {
        match source {
            QueueSource::HomeHistory => self.history.clone(),
            QueueSource::HomeDiscovery => self.discovery_tracks.clone(),
            QueueSource::SearchFallback => {
                if !self.discovery_tracks.is_empty() {
                    self.discovery_tracks.iter().take(12).cloned().collect()
                } else {
                    self.history.iter().take(12).cloned().collect()
                }
            }
            QueueSource::SearchLocal => self.local_search_results.clone(),
            QueueSource::SearchYouTube => {
                let local_ids: HashSet<&str> = self
                    .local_search_results
                    .iter()
                    .map(|t| t.id.as_str())
                    .collect();
                self.search_results
                    .iter()
                    .filter(|t| !local_ids.contains(t.id.as_str()))
                    .cloned()
                    .collect()
            }
            QueueSource::LibraryFiltered => self
                .visible_library_tracks()
                .into_iter()
                .cloned()
                .collect(),
            QueueSource::ArtistTracks => self.artist_tracks.clone(),
        }
    }

    fn set_lyrics_lines(&mut self, lines: Vec<LyricLine>) {
        self.lyrics_has_romanizable = lines
            .iter()
            .any(|l| crate::domain::romanize::has_romanizable_script(&l.text));
        self.lyrics_romanized = if self.lyrics_has_romanizable {
            lines
                .iter()
                .map(|l| crate::domain::romanize::romanize_line(&l.text))
                .collect()
        } else {
            Vec::new()
        };
        self.lyrics_lines = lines;
    }

    fn clear_lyrics_lines(&mut self) {
        self.lyrics_lines.clear();
        self.lyrics_romanized.clear();
        self.lyrics_has_romanizable = false;
    }

    fn insert_artwork_lru(&mut self, url: String, handle: ImageHandle) {
        if self.artwork_cache.contains_key(&url) {
            self.artwork_lru.retain(|k| k != &url);
        } else if self.artwork_cache.len() >= ARTWORK_CACHE_CAP {
            if let Some(oldest) = self.artwork_lru.pop_front() {
                self.artwork_cache.remove(&oldest);
            }
        }
        self.artwork_lru.push_back(url.clone());
        self.artwork_cache.insert(url, handle);
    }

    fn touch_artwork_lru(&mut self, url: &str) {
        if self.artwork_cache.contains_key(url) {
            self.artwork_lru.retain(|k| k != url);
            self.artwork_lru.push_back(url.to_string());
        }
    }

    fn drain_pending_downloads(&mut self) -> Task<Message> {
        let mut tasks = Vec::new();
        while self.downloading_ids.len() < MAX_CONCURRENT_DOWNLOADS {
            let Some(next) = self.pending_downloads.pop_front() else {
                break;
            };
            if self.downloading_ids.contains(&next.id) || self.downloaded_ids.contains(&next.id) {
                continue;
            }
            tasks.push(self.update(Message::DownloadTrackOffline(next)));
        }
        if tasks.is_empty() {
            Task::none()
        } else {
            Task::batch(tasks)
        }
    }

    fn rebuild_card_preview_task(&mut self) -> Task<Message> {
        if !self.card_preview_open {
            return Task::none();
        }
        self.card_preview_seq = self.card_preview_seq.wrapping_add(1);
        let seq = self.card_preview_seq;
        let opts = self.wrapped_options(self.card_format);
        let period_label = self.stats_period_label();
        let total_ms = self.stats_total_ms;
        let streak_days = self.stats_streak_days;
        let uid = self.formatted_user_id();
        let items = self.stats_items.clone();
        Task::perform(
            async move {
                let pixels = tokio::task::spawn_blocking(move || {
                    let img = crate::share_card::render_wrapped_png(
                        &opts,
                        period_label,
                        total_ms,
                        streak_days,
                        &uid,
                        &items,
                    );
                    crate::share_card::preview_rgba(&img, 300)
                })
                .await
                .unwrap_or((1, 1, vec![0, 0, 0, 0]));
                (seq, pixels)
            },
            |(seq, pixels)| Message::CardPreviewReady { seq, pixels },
        )
    }

    fn queue_visible_artworks(&mut self) -> Task<Message> {
        let mut urls = Vec::new();
        let push_opt = |u: &Option<String>, list: &mut Vec<String>| {
            if let Some(s) = u.as_deref() {
                if s.starts_with("https://") || s.starts_with("file://") {
                    list.push(s.to_string());
                }
            }
        };
        push_opt(&self.profile_avatar_uri, &mut urls);
        if let Some(cur) = self.queue.current() {
            push_opt(&cur.artwork_uri, &mut urls);
        }
        match self.tab {
            NavTab::Home => {
                for t in self.history.iter().take(18) {
                    push_opt(&t.artwork_uri, &mut urls);
                }
                for t in self.discovery_tracks.iter().take(16) {
                    push_opt(&t.artwork_uri, &mut urls);
                }
            }
            NavTab::Search => {
                for t in self.local_search_results.iter().take(18) {
                    push_opt(&t.artwork_uri, &mut urls);
                }
                for t in self.search_results.iter().take(18) {
                    push_opt(&t.artwork_uri, &mut urls);
                }
                if self.search_query.trim().is_empty() {
                    for t in self.discovery_tracks.iter().take(12) {
                        push_opt(&t.artwork_uri, &mut urls);
                    }
                    for t in self.history.iter().take(12) {
                        push_opt(&t.artwork_uri, &mut urls);
                    }
                }
            }
            NavTab::Library => {
                for t in self.visible_library_tracks().into_iter().take(64) {
                    push_opt(&t.artwork_uri, &mut urls);
                }
            }
            NavTab::Playlists => {
                for pl in self.playlists.iter().take(12) {
                    for a in &pl.artworks {
                        if a.starts_with("https://") || a.starts_with("file://") {
                            urls.push(a.clone());
                        }
                    }
                }
                for e in self.playlist_entries.iter().take(32) {
                    push_opt(&e.track.artwork_uri, &mut urls);
                }
            }
            NavTab::ArtistDetail => {
                push_opt(&self.active_artist_avatar, &mut urls);
                for t in self.artist_tracks.iter().take(24) {
                    push_opt(&t.artwork_uri, &mut urls);
                }
            }
            NavTab::Stats => {
                for s in self.stats_items.iter().take(25) {
                    push_opt(&s.artwork_uri, &mut urls);
                }
            }
            NavTab::NowPlaying | NavTab::Settings => {}
        }

        // Mark visible URLs as recently used so LRU never evicts the active view
        let mut seen = HashSet::new();
        let unique_urls: Vec<String> = urls
            .into_iter()
            .filter(|u| seen.insert(u.clone()))
            .collect();
        for u in &unique_urls {
            self.touch_artwork_lru(u);
        }

        let mut tasks = Vec::new();
        for url in unique_urls.into_iter().take(ARTWORK_CACHE_CAP) {
            if self.artwork_cache.contains_key(&url)
                || self.artwork_inflight.contains(&url)
                || self.artwork_failed.contains(&url)
            {
                continue;
            }
            if tasks.len() >= 14 {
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

pub const RELEASES_URL: &str = "https://github.com/MuaraAI/Sonora/releases/";
pub const LICENSE_URL: &str = "https://github.com/MuaraAI/Sonora/blob/main/LICENSE";
pub const WEBSITE_URL: &str = "https://sonora.muaraai.com";
pub const GITHUB_URL: &str = "https://github.com/MuaraAI/Sonora";
pub const BUG_REPORT_URL: &str = if cfg!(target_os = "windows") {
    concat!("https://github.com/MuaraAI/Sonora/issues/new?template=bug_report.yml&app-version=v", env!("CARGO_PKG_VERSION"), "&device=Desktop%20Windows")
} else if cfg!(target_os = "macos") {
    concat!("https://github.com/MuaraAI/Sonora/issues/new?template=bug_report.yml&app-version=v", env!("CARGO_PKG_VERSION"), "&device=Desktop%20macOS")
} else {
    concat!("https://github.com/MuaraAI/Sonora/issues/new?template=bug_report.yml&app-version=v", env!("CARGO_PKG_VERSION"), "&device=Desktop%20Linux")
};
pub const FEATURE_REQUEST_URL: &str =
    "https://github.com/MuaraAI/Sonora/issues/new?template=feature_request.yml";
pub const SAWERIA_URL: &str = "https://saweria.co/MuaraAI";
pub const SOCIABUZZ_URL: &str = "https://sociabuzz.com/muaraai";

fn is_allowed_external_url(url: &str) -> bool {
    let Ok(parsed) = reqwest::Url::parse(url.trim()) else {
        return false;
    };
    if parsed.scheme() != "https" || !parsed.username().is_empty() || parsed.password().is_some() {
        return false;
    }
    if let Some(port) = parsed.port() {
        if port != 443 {
            return false;
        }
    }
    let Some(host) = parsed.host_str().map(|h| h.to_ascii_lowercase()) else {
        return false;
    };
    let path = parsed.path();
    match host.as_str() {
        "sonora.muaraai.com" => true,
        "github.com" => path == "/MuaraAI/Sonora" || path.starts_with("/MuaraAI/Sonora/"),
        "saweria.co" => path == "/MuaraAI" || path.starts_with("/MuaraAI/"),
        "sociabuzz.com" => path == "/muaraai" || path.starts_with("/muaraai/"),
        _ => false,
    }
}

fn open_safe_https_url(url: &str) {
    if !is_allowed_external_url(url) {
        return;
    }
    #[cfg(target_os = "linux")]
    let _ = std::process::Command::new("xdg-open").arg(url).spawn();
    #[cfg(target_os = "macos")]
    let _ = std::process::Command::new("open").arg(url).spawn();
    #[cfg(target_os = "windows")]
    let _ = std::process::Command::new("rundll32")
        .args(["url.dll,FileProtocolHandler", url])
        .spawn();
}

pub fn is_newer_version(current: &str, remote: &str) -> bool {
    let parse = |s: &str| -> (Vec<u64>, bool) {
        let trimmed = s.trim().trim_start_matches(['v', 'V']);
        let (core, is_pre) = match trimmed.split_once('-') {
            Some((c, _)) => (c, true),
            None => (trimmed, false),
        };
        let parts: Vec<u64> = core
            .split('.')
            .take(3)
            .map(|p| p.parse::<u64>().unwrap_or(0))
            .collect();
        let mut padded = [0u64; 3];
        for (i, v) in parts.iter().enumerate() {
            padded[i] = *v;
        }
        (padded.to_vec(), is_pre)
    };
    let (cur, cur_pre) = parse(current);
    let (rem, rem_pre) = parse(remote);
    if rem != cur {
        return rem > cur;
    }
    cur_pre && !rem_pre
}

#[cfg(test)]
mod tests {
    use super::{is_allowed_external_url, is_newer_version};
    use crate::domain::models::{Track, TrackSource};
    use crate::remote::youtube::is_allowed_artwork_url;

    #[test]
    fn semver_comparison_handles_v_prefix_and_downgrade() {
        assert!(!is_newer_version("0.0.22", "v0.0.21"));
        assert!(!is_newer_version("0.0.22", "v0.0.22"));
        assert!(is_newer_version("0.0.22", "v0.0.23"));
        assert!(is_newer_version("0.0.22-rc1", "v0.0.22"));
        assert!(is_newer_version("0.0.22", "v0.1.0"));
    }

    #[test]
    fn url_and_video_id_allowlists_block_prefix_bypass() {
        assert!(is_allowed_external_url("https://github.com/MuaraAI/Sonora/releases/"));
        assert!(is_allowed_external_url("https://sonora.muaraai.com/"));
        assert!(!is_allowed_external_url("https://sonora.muaraai.com.evil.com/"));
        assert!(!is_allowed_external_url("https://github.com/MuaraAI/SonoraEvil"));
        assert!(!is_allowed_external_url("https://user@sonora.muaraai.com/"));
        assert!(!is_allowed_external_url("http://sonora.muaraai.com/"));
        assert!(is_allowed_artwork_url("https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg"));
        assert!(!is_allowed_artwork_url("https://evil.example.com/tracker.png"));
        let bad = Track {
            id: "yt:bad/../id".into(),
            source: TrackSource::YouTube,
            title: "x".into(),
            artist: "y".into(),
            album: None,
            duration_ms: 0,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        };
        assert!(bad.video_id().is_none());
        let ok = Track {
            id: "yt:dQw4w9WgXcQ".into(),
            ..bad
        };
        assert_eq!(ok.video_id(), Some("dQw4w9WgXcQ"));
    }
}

async fn check_latest_release(
    client: &reqwest::Client,
) -> Result<(String, String, Option<String>), String> {
    let resp = client
        .get("https://api.github.com/repos/MuaraAI/Sonora/releases/latest")
        .header("User-Agent", format!("Sonora-Desktop/{}", env!("CARGO_PKG_VERSION")))
        .header("Accept", "application/vnd.github+json")
        .send()
        .await
        .map_err(|e| format!("Network error: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status().as_u16()));
    }
    let text = youtube::read_text_capped(resp, 1024 * 1024).await?;
    let val: serde_json::Value =
        serde_json::from_str(&text).map_err(|e| format!("JSON error: {e}"))?;
    let tag = val
        .get("tag_name")
        .and_then(serde_json::Value::as_str)
        .ok_or_else(|| "Missing tag_name".to_string())?
        .to_string();
    let html_url = val
        .get("html_url")
        .and_then(serde_json::Value::as_str)
        .filter(|u| is_allowed_external_url(u))
        .unwrap_or(RELEASES_URL)
        .to_string();
    let notes = val
        .get("body")
        .and_then(serde_json::Value::as_str)
        .map(|b| {
            let trimmed = b.trim();
            if trimmed.chars().count() > 800 {
                let mut s: String = trimmed.chars().take(799).collect();
                s.push('…');
                s
            } else {
                trimmed.to_string()
            }
        })
        .filter(|s| !s.is_empty());
    Ok((tag, html_url, notes))
}
