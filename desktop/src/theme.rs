use iced::{color, Color, Font};
use serde::{Deserialize, Serialize};

pub const FONT_DISPLAY_BOLD: &[u8] =
    include_bytes!("../../android/app/src/main/res/font/plus_jakarta_sans_bold.ttf");
pub const FONT_DISPLAY_SEMIBOLD: &[u8] =
    include_bytes!("../../android/app/src/main/res/font/plus_jakarta_sans_semibold.ttf");
pub const FONT_BODY: &[u8] =
    include_bytes!("../../android/app/src/main/res/font/ibm_plex_sans_regular.ttf");
pub const FONT_MONO: &[u8] =
    include_bytes!("../../android/app/src/main/res/font/ibm_plex_mono_regular.ttf");

pub const DISPLAY_FONT: Font = Font::with_name("Plus Jakarta Sans");
pub const BODY_FONT: Font = Font::with_name("IBM Plex Sans");
pub const MONO_FONT: Font = Font::with_name("IBM Plex Mono");

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub enum AppTheme {
    #[default]
    Dark,
    Amoled,
    Light,
}

impl AppTheme {
    pub fn next(self) -> Self {
        match self {
            Self::Dark => Self::Amoled,
            Self::Amoled => Self::Light,
            Self::Light => Self::Dark,
        }
    }

    pub fn label(self, lang: Language) -> &'static str {
        match (self, lang) {
            (Self::Dark, _) => "Dark",
            (Self::Amoled, _) => "AMOLED",
            (Self::Light, Language::En) => "Light",
            (Self::Light, Language::Id) => "Terang",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub enum Language {
    #[default]
    En,
    Id,
}

impl Language {
    pub fn toggle(self) -> Self {
        match self {
            Self::En => Self::Id,
            Self::Id => Self::En,
        }
    }

    pub fn code(self) -> &'static str {
        match self {
            Self::En => "EN",
            Self::Id => "ID",
        }
    }
}

#[derive(Debug, Clone, Copy)]
pub struct Palette {
    pub bg: Color,
    pub surface: Color,
    pub surface_alt: Color,
    pub text: Color,
    pub muted: Color,
    pub accent: Color,
    pub accent_ink: Color,
    pub warn: Color,
    pub border: Color,
}

impl Palette {
    pub fn for_theme(theme: AppTheme) -> Self {
        match theme {
            AppTheme::Dark => Self {
                bg: color!(0x0F1115),
                surface: color!(0x171A20),
                surface_alt: color!(0x1E232B),
                text: color!(0xF0EEE9),
                muted: color!(0xA3A8B2),
                accent: color!(0x2DC49A),
                accent_ink: color!(0x0B0E11),
                warn: color!(0xF59E0B),
                border: color!(0x3B4250),
            },
            AppTheme::Amoled => Self {
                bg: color!(0x000000),
                surface: color!(0x0D0F12),
                surface_alt: color!(0x16191F),
                text: color!(0xF0EEE9),
                muted: color!(0xA3A8B2),
                accent: color!(0x2DC49A),
                accent_ink: color!(0x0B0E11),
                warn: color!(0xF59E0B),
                border: color!(0x2A2F3A),
            },
            AppTheme::Light => Self {
                bg: color!(0xF5F3EE),
                surface: color!(0xFFFFFF),
                surface_alt: color!(0xEAE6DD),
                text: color!(0x14171D),
                muted: color!(0x4B5260),
                accent: color!(0x0B6B50),
                accent_ink: color!(0xFFFFFF),
                warn: color!(0xA14308),
                border: color!(0xD2CDC2),
            },
        }
    }
}

pub struct Strings {
    pub home: &'static str,
    pub search: &'static str,
    pub library: &'static str,
    pub playlists: &'static str,
    pub stats: &'static str,
    pub settings: &'static str,
    pub search_placeholder: &'static str,
    pub queue: &'static str,
    pub lyrics: &'static str,
    pub now_playing: &'static str,
    pub discover: &'static str,
    pub artists: &'static str,
    pub continue_listening: &'static str,
    pub empty_home: &'static str,
    pub empty_library: &'static str,
    pub empty_queue: &'static str,
    pub no_lyrics: &'static str,
    pub liked: &'static str,
    pub history: &'static str,
    pub local: &'static str,
    pub all: &'static str,
    pub appearance: &'static str,
    pub language: &'static str,
    pub audio_quality: &'static str,
    pub autoplay_radio: &'static str,
    pub offline_mode: &'static str,
    pub profile_name: &'static str,
    pub local_folders: &'static str,
    pub add_folder: &'static str,
    pub scan_music: &'static str,
    pub rescan: &'static str,
    pub cache_size: &'static str,
    pub clear_cache: &'static str,
    pub new_playlist: &'static str,
    pub create: &'static str,
    pub rename: &'static str,
    pub play_all: &'static str,
    pub shuffle: &'static str,
    pub add_to_playlist: &'static str,
    pub user_id: &'static str,
    pub today: &'static str,
    pub this_week: &'static str,
    pub this_month: &'static str,
    pub all_time: &'static str,
    pub streak_days: &'static str,
    pub top_artists: &'static str,
    pub data_usage: &'static str,
    pub downloads: &'static str,
    pub equalizer: &'static str,
    pub backup: &'static str,
    pub about: &'static str,
    pub sync_soon: &'static str,
    pub recent_searches: &'static str,
    pub download_all: &'static str,
    pub pin: &'static str,
    pub unpin: &'static str,
}

impl Strings {
    pub fn for_lang(lang: Language) -> Self {
        match lang {
            Language::En => Self {
                home: "Home",
                search: "Search",
                library: "Library",
                playlists: "Playlists",
                stats: "Stats",
                settings: "Settings",
                search_placeholder: "Search songs, artists, or local files...",
                queue: "Queue",
                lyrics: "Lyrics",
                now_playing: "Now Playing",
                discover: "Discover",
                artists: "Artists",
                continue_listening: "Continue listening",
                empty_home: "Loading picks from YouTube Music or add a local folder in Settings.",
                empty_library: "No tracks here yet.",
                empty_queue: "Queue is empty. Play a track to begin.",
                no_lyrics: "No lyrics found for this track.",
                liked: "Liked",
                history: "History",
                local: "Local",
                all: "All",
                appearance: "Appearance",
                language: "Language",
                audio_quality: "Streaming quality",
                autoplay_radio: "Autoplay radio",
                offline_mode: "Offline mode",
                profile_name: "Profile name",
                local_folders: "Local music folders",
                add_folder: "Add folder",
                scan_music: "Add ~/Music",
                rescan: "Rescan",
                cache_size: "Stream cache",
                clear_cache: "Clear",
                new_playlist: "New playlist name...",
                create: "Create",
                rename: "Rename",
                play_all: "Play all",
                shuffle: "Shuffle",
                add_to_playlist: "Add to playlist",
                user_id: "Offline User ID",
                today: "Today",
                this_week: "This Week",
                this_month: "This Month",
                all_time: "All Time",
                streak_days: "day streak",
                top_artists: "Top artists",
                data_usage: "Estimated data usage",
                downloads: "Downloads",
                equalizer: "5-Band Equalizer",
                backup: "Encrypted Backup (.sonora v2)",
                about: "About",
                sync_soon: "LAN Wi-Fi Sync (QR / PIN + Handoff) lands in v0.0.23.",
                recent_searches: "Recent searches",
                download_all: "Download all",
                pin: "Pin",
                unpin: "Unpin",
            },
            Language::Id => Self {
                home: "Beranda",
                search: "Cari",
                library: "Pustaka",
                playlists: "Playlist",
                stats: "Statistik",
                settings: "Pengaturan",
                search_placeholder: "Cari lagu, artis, atau file lokal...",
                queue: "Antrean",
                lyrics: "Lirik",
                now_playing: "Sedang Diputar",
                discover: "Jelajahi",
                artists: "Artis",
                continue_listening: "Lanjutkan dengar",
                empty_home: "Memuat rekomendasi YouTube Music atau tambahkan folder lokal di Pengaturan.",
                empty_library: "Belum ada lagu di sini.",
                empty_queue: "Antrean kosong. Putar lagu untuk memulai.",
                no_lyrics: "Lirik tidak ditemukan untuk lagu ini.",
                liked: "Disukai",
                history: "Riwayat",
                local: "Lokal",
                all: "Semua",
                appearance: "Tampilan",
                language: "Bahasa",
                audio_quality: "Kualitas streaming",
                autoplay_radio: "Autoplay radio",
                offline_mode: "Mode offline",
                profile_name: "Nama profil",
                local_folders: "Folder musik lokal",
                add_folder: "Tambah",
                scan_music: "Scan ~/Music",
                rescan: "Pindai ulang",
                cache_size: "Cache stream",
                clear_cache: "Hapus",
                new_playlist: "Nama playlist baru...",
                create: "Buat",
                rename: "Ganti nama",
                play_all: "Putar semua",
                shuffle: "Acak",
                add_to_playlist: "Tambah ke playlist",
                user_id: "User ID Offline",
                today: "Hari Ini",
                this_week: "Minggu Ini",
                this_month: "Bulan Ini",
                all_time: "Semua Waktu",
                streak_days: "hari streak",
                top_artists: "Artis teratas",
                data_usage: "Estimasi kuota data",
                downloads: "Unduhan",
                equalizer: "Equalizer 5-Band",
                backup: "Backup Terenkripsi (.sonora v2)",
                about: "Tentang",
                sync_soon: "Sinkronisasi Wi-Fi LAN (QR / PIN + Handoff) hadir di v0.0.23.",
                recent_searches: "Riwayat cari",
                download_all: "Unduh semua",
                pin: "Sematkan",
                unpin: "Lepas semat",
            },
        }
    }
}
