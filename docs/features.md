# Features Guide (0.0.22)

[English](features.md) | [Bahasa Indonesia](features_ID.md)

## Desktop (New in `0.0.22` — Windows · Linux · macOS)

- **Native Rust + `iced 0.14`**: Spotify-inspired 3-panel UX with Android visual parity, zero Electron/WebView/Python/FFmpeg, and `649` Apache-2.0/MIT crates.
- **Full parity**: Home (shortcuts, 9 genre chips, Quick Picks, Artists, Discover), Search (browse grid, local + YouTube dedup, live suggestions), Library (filters, grid/list, bulk select, metadata/cover editor), Playlists (mosaic covers, pin up to 4, reorder, per-track repeat counts, Undo, batch offline downloads), Queue (shuffle history & autoplay), sticky Now Playing (synced LRCLIB + `MPLYt_` lyrics, clickable `UP NEXT`, compact `<680px` horizontal header), 5-band biquad EQ + soft limiter, Stats (timezone, ISO week, YT/Local split bar, Top Artists, Share/Lyric Cards with QR), Encrypted v2 backup/restore, local folder scanner, Dark/AMOLED/Light themes, and EN/ID i18n.
- **Dual-tier HD square artwork**: `256×256` list thumbnails and `720×720` Now Playing hero covers (`CatmullRom` resampling, `maxresdefault.jpg` → `sddefault.jpg` → `hqdefault.jpg`, center square crop).
- **Real audio RMS visualizer**: Lock-free `AtomicU32` RMS metering driving a smooth 20 FPS animated logo, `eq_bars`, and 18-bar Now Playing visualizer only while playing (0% idle CPU).
- **Discord Rich Presence (default On)**: Pure-Rust local IPC (`Listening` status, toggleable in Settings → General, never leaks local `file://` paths).
- **Startup auto-update modal**: Silent 1× GitHub Releases check when not offline, displaying release notes with `Later` and `Download` (defers cleanly behind `What's New`).
- **One-line installers**: `install.sh` (Linux/macOS) and `install.ps1` (Windows PowerShell) with SHA-256 verification.

## Android (`0.0.22`) — Home, Search, and Library

- **Three-tab navigation with horizontal swipe**: `Home` (Continue listening, Artists strip with persistent avatars & `ArtistDetailScreen`, `SmartDiscovery` personalized/explore pool with refresh, More from history), `Search` (YouTube + local search, quick category chips, recent search history), and `Library`.
- **Library tabs & multi-select**: `All`, `Liked`, `History`, `Downloads`, `Local`, and `Playlists`. Long-press any track row or grid card to enter multi-select mode for bulk **Add to playlist**, **Like**, or safe **Delete** (removes offline downloads, history, likes, or DB entries without deleting original device audio files).
- **Live download progress**: Animated `CircularProgressIndicator` with percentage readout across `TrackRow`, `NowPlayingSheet`, and `TrackActionSheet` (tap to cancel while downloading), plus completion/failure snackbars.
- **Sorting & views**: Sort by `Recent`, `A-Z`, or `Artist`, and switch between `LIST` and `GRID` views (persisted in DataStore).
- **Playlists**: Create local playlists, pin up to 4 at the top, view auto-mosaic 2x2 playlist covers built from the first 4 unique track artworks, toggle reorder mode (`↑`/`↓`) persisted to Room v4, set **per-track repeat counts (`1–20×`)** with instant replay before advancing, and open playlist detail for Play (`lockToQueue`), Shuffle, Download all, Rename, full `TrackActionSheet`, and exact-position Undo removal.
- **Track action sheet**: Long-press or tap `⋮` on any track row for Like, Add to playlist / Create playlist & add, Play next, Add to queue, **View artist**, **Share**, Download offline / **Remove offline download**, **Edit info & cover** (non-destructive Room `hasCustomMetadata` + 1:1 custom cover preview via `SquareImageHelper`), and confirmed safe delete (only shown for saved library entries).
- **Motion & skeletons**: Animated 5-bar `SonoraEqualizerIndicator` on active tracks, calm pulse skeletons (`SonoraSkeletonBox`, `TrackRowSkeleton`), reduced-motion support (`ANIMATOR_DURATION_SCALE == 0f`), portrait-locked layout, and `Palette`-tinted Now Playing background.

## Playback, Cache, and Lyrics

- **Media3 ExoPlayer `MediaSessionService`** with background playback, monochrome Sonora notification icon (`ic_stat_sonora`), audio focus, becoming-noisy handling, thin `4dp` seek bar with `12dp` circular thumb, inline EN/ID status hint pill (Shuffle/Repeat/Speed/Sleep), and sleep timer (15m / 30m / 60m / End of song).
- **YouTube streaming**: Song-first YouTube Music `WEB_REMIX` search (HD `=w800-h800` / `sddefault` / `maxresdefault` covers with fallback, `LIVE` filter, `" - Topic"` / `" and X more"` cleanup, HTML fallback) and Up-Next related tracks for autoplay; streams resolved in-process via native BoringSSL `YouTubeClient.kt` (`VISIONOS 1.02` -> `IOS` -> `ANDROID` -> `ANDROID_VR` -> `WATCH_HTML` fallback chain with matching `User-Agent` and `hlsManifestUrl` fallback via `media3-exoplayer-hls`), `ExtractionCooldown` (429/403), and per-client health tracking.
- **Live search suggestions**: Debounced YouTube Music `WEB_REMIX` (`music/get_search_suggestions`) suggestions displayed beneath the Search pill bar.
- **5-band Audio Equalizer**: Native Android `android.media.audiofx.Equalizer` attached to ExoPlayer's audio session with `Flat`, `Bass`, `Vocal`, `Pop`, `Rock`, and `Custom` presets persisted in DataStore (Settings & Now Playing).
- **Offline Mode & Wi-Fi only downloads**: Settings toggles restricting playback/search/autoplay to local & downloaded tracks and keeping WorkManager downloads on `NetworkType.UNMETERED`.
- **Audio quality selector**: Choose `64 kbps` (`LOW`), `128 kbps` (`MEDIUM`), or `Best` (`HIGH`) in Settings.
- **256 MB LRU streaming cache**: `SimpleCache` + `CacheDataSource` in `cacheDir/stream_cache` with buffered progress bar on `NowPlayingSheet` and safe fallback when unavailable. Coil 3 artwork caches are capped at `12%` RAM / `64 MB` disk.
- **Background next-track prefetch**: Pre-resolves the next YouTube track at 70% playback progress for faster transitions.
- **Autoplay radio**: Optional toggle in Settings to queue similar YouTube tracks when the queue ends.
- **Playback history**: Tracks enter History only after at least 1 second of real playback.
- **Queue sheet**: Reorder, tap-to-jump, remove with Undo, or clear the queue; swipe right on any row for Play next.
- **Lyrics & Lyric Quote Card**: Synced or plain lyrics from LRCLIB (with `/api/search` fallback, noise-tag stripping, **offline Room cache `cached_lyrics`**, and **official YouTube Music `MPLYt_` lyrics fallback**). Smart auto-scroll pauses during manual drag with a **"Jump to current"** pill; tap any synced line to seek; long-press a line or tap Share to export a `1080×1350` Lyric Quote Card with a larger scannable offline QR badge.

## Local Audio and Offline Downloads

- **MediaStore + SAF multi-folder**: Index device audio via `MediaStore` or pick one or more custom folders via Storage Access Framework (`FolderTreeScanner` extracts embedded artwork up to 2 MB). SAF tracks appear immediately in `Library -> Local` even without broad MediaStore permission.
- **Smart scan filters**: Configure minimum duration (default `60s`), minimum file size (default `100 KB`), and excluded folders.
- **Offline downloads without FFmpeg**: Streams native `.m4a`/`.opus`/`.webm` into `filesDir/downloads/` via `.part` temp file, `Content-Range` resume check, 200 MB cap, and atomic swap. Clear downloads anytime from Settings without touching local MP3s.

## Profile, Stats, and Share Cards

- **Offline User ID**: Generated once on first launch via 128-bit `SecureRandom` + `SHA-256` (`SNR-XXXXXXXXXX` Hash ID + 10-digit Number ID), preserved across encrypted `.sonora` backups.
- **1:1 Profile Avatar**: Pick a custom avatar in Settings (center-cropped 512px JPEG, 12 MB input cap), rendered circularly on Share Cards.
- **Timezone-aware Listening Stats**: Aggregates active playback only across Today, This Week, This Month, and All Time using the configured `ZoneId` (e.g. `Asia/Jakarta` / WIB, `Asia/Makassar` / WITA, `Asia/Jayapura` / WIT, `Asia/Kuala_Lumpur` / MYT, US zones, `UTC`), complete with per-track **play counts**, **cover artwork thumbnails**, and **All / YouTube / Local** source filter.
- **Wrapped Share Cards**: Export offline PNG cards in `9:16` Story (`1080×1920`), `4:5` Portrait (`1080×1350`), or `1:1` Square (`1080×1080`), with `Top 3` / `Top 5` selector, `All / YouTube / Local` single-source filter, rounded track cover thumbnails, 4 shuffleable matte generative backdrops (`Acoustic Rings`, `Sound Bars`, `Diagonal Contours`, `Dot Matrix`), scrollable preview dialog, optional toggles for Data Usage and User ID, Save to Gallery (`Pictures/Sonora`), offline QR code badge + `sonora.muaraai.com` (bottom-right), and compact ISO export timestamp (bottom-left).

## Settings, Backup, Updates, and i18n

- **Language & theme**: Switch between English (`EN`) and Indonesian (`ID`), and between `Dark` (default), **`AMOLED` (`#000000`)**, `Light`, and `System` themes.
- **Estimated data usage**: Tracks streaming and download bytes with a Reset button in Settings.
- **Encrypted Backup & Restore (`.sonora`)**: `BackupCrypto` v2 uses PBKDF2-HMAC-SHA256 (`210,000` iterations) + AES-256-GCM with 33-byte header AAD and key zeroing (legacy v1 decrypt compatible). Covers tracks, playlists, history, listening events, preferences, and User IDs.
- **Auto-Update & What's New**: Checks `https://api.github.com/repos/MuaraAI/Sonora/releases/latest` on startup or manually in Settings. Verifies HTTPS host allowlist, package name, higher `versionCode`, and SHA-256 signing certificate pin before launching the system installer. CI also publishes `SHA256SUMS.txt`. Upgrading users see a one-time **What's New** dialog (`last_seen_version_code` in DataStore, skipped on fresh installs) with a 1-tap **Changelog** button opening `CHANGELOG.md` / `CHANGELOG_ID.md`.
- **About & Donate**: Displays Sonora version, lazy-loaded Mediora bridge version, Website/GitHub links, and Saweria / SociaBuzz links.

## Known Limitations (`0.0.22`)

- On Android, YouTube extraction uses `YouTubeClient.kt` (InnerTube); `libmediora.so` is retained for version display and URL/header policy. On Desktop, YouTube extraction is pure Rust (`desktop/src/remote/youtube.rs`).
- Discord Rich Presence on Desktop requires a native Discord desktop app (or Vesktop) providing `discord-ipc-0` / Named Pipe; browser web apps do not expose IPC sockets.
- macOS Desktop builds (`desktop-macos.yml`) run decoupled and auto-attach to the release after Linux/Windows finish.
- Public YouTube does not serve 320 kbps audio (highest is typically Opus ~160 kbps `itag 251` or AAC ~128 kbps `itag 140`).
- Custom track covers, profile avatars, and SAF embedded artworks (`file://`) are local-only and not embedded inside `.sonora` backups across devices.
- SAF embedded artwork larger than 2 MB is skipped and stored in `cacheDir/artworks/`.
- Removing all SAF folders without granting MediaStore permission does not auto-purge previously scanned local entries (empty-scan safety guard).
- The data usage meter is an estimate based on bitrate and listening duration and does not subtract `SimpleCache` hits.
- English/Indonesian i18n currently covers primary navigation, tabs, and core Settings labels; secondary sheets and share cards remain English.
