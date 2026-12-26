# Changelog

All notable changes to Sonora will be documented in this file.

## [0.0.13] - 2026-12-27

### Fixed
- Centered the offline QR code badge directly above `sonora.muaraai.com` across Wrapped Share Cards (`9:16`, `4:5`, `1:1`) and Lyric Quote Cards (`4:5`), sharing a horizontal center axis with right-edge overflow protection.
- Updated in-app **What's New** dialog strings (`EnStrings.whatsNewNotes` / `IdStrings.whatsNewNotes`) to match the latest release instead of `v0.0.11`.

## [0.0.12] - 2026-12-27

### Added
- Offline QR code badge (`res/drawable-nodpi/qr_sonora.png`, 11 KB, linking to `https://sonora.muaraai.com/`) on exported Wrapped Share Cards (`9:16`, `4:5`, `1:1`) and Lyric Quote Cards (`4:5`).
- Live total GitHub Releases APK download counter on `sonora.muaraai.com` (summing `*.apk` assets only, localized EN/ID).

### Improved
- Share Card footer layout: QR badge + `sonora.muaraai.com` right-aligned in the bottom-right corner, with optional User ID and compact ISO export timestamp (`yyyy-MM-dd HH:mm (ZoneId)`) in the bottom-left corner.
- Synced `README*`, `docs/features*`, and `sonora.muaraai.com` with `v0.0.11` measured benchmarks (`~69.8 MB` RAM, `1.75 s` steady-state cold start).

## [0.0.11] - 2026-12-27

### Added
- One-time **What's New** dialog on app upgrades (`last_seen_version_code` in DataStore, skipped on fresh installs) with a 1-tap **Changelog** button opening `CHANGELOG.md` / `CHANGELOG_ID.md` on GitHub.
- Measured `RMX2195` `v0.0.10` benchmarks and 9 cropped/redacted screenshots in `README*` and `sonora.muaraai.com`.
- Star on GitHub button with live stargazer count on `sonora.muaraai.com`.

### Improved
- Thin **4dp** Spotify-style seek bar track (buffered + active) with a crisp **12dp** circular thumb in `NowPlayingSheet`.
- Faster cold startup and lower RAM usage: lazy-loaded `MedioraBridge.getVersion()`, deferred non-critical startup IO by `350ms`, and capped Coil 3 memory cache (`12%`) and disk cache (`32 MB`).

### Fixed
- Rendered `1200x630` PNG `og-image.png` with full OG/Twitter meta tags so Threads, WhatsApp, X, and Discord display link previews properly.

## [0.0.10] - 2026-12-27

### Added
- Rebranded Sonora with the **S Equalizer** logo across `assets/logo.svg`, `assets/favicon.svg`, `assets/og-image.svg`, Android launcher icon, monochrome notification icon (`ic_stat_sonora`), and `ShareCardRenderer`.
- Added animated 5-bar `SonoraEqualizerIndicator` derived from the logo in `TrackRow`, `MiniPlayer`, and `NowPlayingSheet` buffering state.
- Polished `PlaylistDetailScreen` with 2x2 auto-mosaic hero cover, total duration readout, and scrollable header.
- Added rounded track cover thumbnails (with rank badge fallback) on exported Share Cards.
- Launched static landing page under `website/` (`https://sonora.muaraai.com`) with EN/ID toggle, `/download` route, live GitHub Releases APK sizes, and `vercel.json` ignoreCommand.
- Added `paths-ignore: ["website/**"]` to Android CI workflow to save build minutes.

### Fixed
- Locked playlist playback (`lockToQueue = true`) so playlists stop cleanly at the end instead of triggering YouTube autoplay radio outside the playlist.
- Simplified Share Card watermark to `sonora.muaraai.com`.

## [0.0.9] - 2026-12-26

### Added
- Monochrome white Sonora S-wave small icon (`ic_stat_sonora`) for the Android status bar and media notification via `DefaultMediaNotificationProvider`.
- Persistent YouTube artist avatar cache (`filesDir/artist_avatars.json`) with lazy background backfill for history artists.
- Live 1:1 cover preview inside the Edit info & cover dialog (`TrackActionSheet`) with instant Coil cache-busting (`?v=<timestamp>`).
- `ArtistDetailScreen` opened from Home Artists strip showing channel avatar, track count, Play/Shuffle buttons, and merged local + YouTube track list.
- `SmartDiscovery` personalized on-device recommendations (mixes top listened/liked/searched artists with a diverse explore pool, filters out compilations and tracks over 10 minutes) plus a Refresh button on Home.
- Inline EN/ID status hint pill inside `NowPlayingSheet` when tapping Shuffle, Repeat, Playback speed, or Sleep timer.

### Fixed
- Single-source Share Cards (`YouTube` or `Local`) now hide the opposing source split bar and label for a cleaner card layout.
- Eliminated remaining `1:1` Square `Top 5` Share Card row overlap with compact pixel-verified spacing (84px clear gap above footer).

## [0.0.8] - 2026-12-26

### Added
- Live animated download progress (`CircularProgressIndicator` + `%`) across `TrackRow`, `NowPlayingSheet`, and `TrackActionSheet` with tap-to-cancel and start/complete/failure snackbars (`DownloadRepository.observeAllDownloads` + `LocalActiveDownloads`).
- Library long-press multi-select mode (`LIST` & `GRID`) with bulk **Add to playlist**, **Like**, and safe **Delete** actions, plus single-track **Remove from library** in `TrackActionSheet`.
- Per-track **play counts**, **cover artwork thumbnails**, and **`All` / `YouTube` / `Local`** source filter in `StatsScreen` and Share Cards.
- 4 shuffleable matte generative card backdrops (`Acoustic Rings`, `Sound Bars`, `Diagonal Contours`, `Dot Matrix`) in `ShareCardRenderer`.
- Re-enabled horizontal swipe between `Home`, `Search`, and `Library` tabs.
- Added Malaysia (`Asia/Kuala_Lumpur`) and US (`America/New_York`, `America/Chicago`, `America/Los_Angeles`) timezone presets in Settings.

### Fixed
- Fixed `ShareCardRenderer` `1:1` Square `Top 5` footer overlap using dynamic row spacing.
- Fixed Share Card preview dialog overflow on `9:16` Story (added vertical scrolling and `heightIn(max = 340.dp)`).
- Fixed `maybePrefetchNext()` to respect shuffle/repeat order, key by `(videoId, quality)`, and enforce a 15-minute TTL.
- Added `MediaItem` custom cache key (`id|quality`) so `SimpleCache` hits across YouTube signed-URL re-extractions.
- Allowed app-private `file://` artwork URIs in `PlaybackController.safeArtworkUri` for lockscreen/notification covers.
- Fixed replay after `STATE_ENDED` to re-arm listening session tracking for history and stats.
- Fixed `BackupManager` to preserve local `hasCustomMetadata` on merge and validate `ListeningEventEntity.source`.
- Replaced hardcoded `LyricsRepository` `User-Agent` version with `BuildConfig.VERSION_NAME`.
- Throttled `DownloadWorker` progress updates to emit only when percentage changes.

## [0.0.7] - 2026-12-26

### Added
- `History` tab in Library showing recently played tracks.
- 256 MB LRU streaming audio cache (`SimpleCache` + `CacheDataSource`) in `SonoraPlaybackService`.
- Embedded artwork extraction for SAF local folders in `FolderTreeScanner`.
- LRCLIB `/api/search` lyrics fallback after cleaning `(Official Video)`/`[Lyrics]` tags.
- English / Indonesian (`EN` / `ID`) language selector in Settings.
- Streaming audio quality selector (`64 kbps`, `128 kbps`, `Best`) wired to `YouTubeClient`.
- Estimated data usage tracker (downloads + streamed playback) in Settings with reset button and optional show/hide toggle on Share Cards.
- Edit track info & custom 1:1 cover photo for any track (local, downloaded, or YouTube) stored safely in Room v3 without modifying original audio files.
- 1:1 Profile Avatar picker in Settings (displayed circularly on Share Cards).
- Offline unique User ID (`SNR-XXXXXXXXXX` Hash ID + 10-digit Number ID) generated on first launch, preserved in encrypted `.sonora` backups, with show/hide toggle on Share Cards.
- `4:5` Share Card format and `Top 3` / `Top 5` track count selector.
- Lyric Quote Card (long-press any lyric line or tap Share in `LyricsSheet`).
- Background next-track prefetch at 70% playback progress for faster transitions.
- Auto-mosaic 2x2 playlist covers built from the first 4 track artworks.
- `SHA256SUMS.txt` checksum file published alongside release APKs in GitHub Actions.

### Fixed
- Chunked local track deletions per 500 IDs to avoid SQLite's 999 bind-parameter crash on API 26-29.
- Canceled superseded `resolveJob` on fast skip, added auto-retry on network drops, and scoped YouTube autoplay to YouTube tracks.
- Fixed Light Mode contrast (`NowPlayingSheet` uses `getLightMutedColor`, darkened Light `accent` and `warn` tokens for WCAG AA).
- Disabled `HorizontalPager` swipe conflict with `TrackRow` swipe, switched swipe thresholds to `dp`, constrained `Palette` bitmap decode to `64x64`, enlarged touch targets to `44dp`, and improved font-scale wrapping.
- Security audit fixes: update APK signature/package/version verification, disabled cross-protocol redirects, bounded `errorStream` and lyrics reads, and validated backup `source`.
- Library `Local` tab now displays songs from user-selected SAF folders immediately even when broad MediaStore audio permission is not granted.
- Added `X-YouTube-Client-Name`/`X-YouTube-Client-Version` headers, unescaped `visitorData`, and a `Range: bytes=0-` stream probe in `YouTubeClient` so Sonora skips clients returning HTTP 403 and logs exact InnerTube HTTP error bodies.

## [0.0.6] - 2026-12-26

### Fixed
- Put `VISIONOS 0.1` first in `YouTubeClient` InnerTube fallback chain to eliminate `googlevideo.com` HTTP 403 errors on direct ExoPlayer streaming.
- Stopped recording playback history before audio actually plays; tracks now enter history only after at least 1 second of real playback.

### Added
- `About` card in Settings with Sonora version, Mediora engine version, clickable Website and GitHub links, and Donate buttons (`saweria.co/MuaraAI` and `sociabuzz.com/muaraai`).

## [0.0.5] - 2026-12-26

### Added
- Long-press and `⋮` More action sheet on every track row (`Home`, `Search`, `Library`) with Save to Liked Songs, Add to playlist, Play next, Add to queue, and Download offline.
- Heart/like icon directly on track rows synced live across YouTube and local lists.

### Fixed
- Fixed YouTube direct streaming (`Could not load audio stream`) by sending `visitorData` + `playbackContext` with updated `ANDROID_VR 1.65.10`, `IOS 20.10.4`, and `ANDROID 20.10.38` InnerTube clients.
- Locked app orientation to portrait (`screenOrientation="portrait"`) to prevent horizontal layout bugs.
- Included `libraryViewMode`, `autoplayEnabled`, `pinnedPlaylistIds`, and `searchHistory` in encrypted `.sonora` backups.

## [0.0.4] - 2026-12-26

### Added
- Liked Songs (Room v1 to v2 migration, heart toggle in Now Playing, MiniPlayer, TrackRow, and Library `Liked` tab).
- Autoplay radio toggle in Settings to queue similar YouTube tracks when the queue ends.
- Sleep timer live `MM:SS` countdown and `End of song` mode.
- Queue tap-to-jump with artwork thumbnails, duration, and empty state.
- Bundled `DESIGN.md` fonts (`Plus Jakarta Sans`, `IBM Plex Sans`, `IBM Plex Mono`) in `res/font/`.
- `SonoraPrimaryButton`, `SonoraSecondaryButton`, and `SonoraSegmentedControl` components.
- PlaylistDetail Play, Shuffle, Download all, Rename, and Undo removal menu.
- Stats Save to Gallery, date range label, export timestamp, legend dots, and full-width preview dialog.

### Fixed
- Android `BackHandler` navigation for `Stats`, `Settings`, and `Playlist` screens.
- Duplicate speed and sleep timer row in `NowPlayingSheet`.
- Live search history now saves only on submit/tap instead of every debounced keystroke.
- Auto-refresh lyrics when the active track changes while `LyricsSheet` is open.
- `PlaybackController.undoLastRemove()` index restoration, `sleepTimerJob` cleanup, and YouTube desktop UA parsing.
- Security hardening across `BackupCrypto` (v2 PBKDF2 210k + GCM AAD + key zeroing), `BackupManager` (25 MB cap, URI/timezone validation, FK-safe restore, playlist dedupe), `UpdateChecker` (versionTag sanitization + canonical path check), `YouTubeClient` (bounded reads + `disconnect()` + `buildJsonObject`), `LocalScanFilter` (segment matching), `FolderTreeScanner` (SHA-256 IDs + 5000 file cap), and `DownloadWorker` (`isInsideDirectory`).

## [0.0.3] - 2026-12-26

### Fixed
- Routed Android YouTube HTTPS requests through native BoringSSL `YouTubeClient` to fix `libmediora.so` `libssl.so.1.1` / `exit(1)` crash on launch.

## [0.0.2] - 2026-12-26

### Added
- Home discovery sections (`Artists` strip and `Popular on YouTube` via Mediora) and Search quick category chips.
- Smart local audio scan filters (skip tracks shorter than 60s, files smaller than 100 KB, excluded folders, auto-skip WhatsApp/Ringtones/Alarms).
- Live stats checkpointing (updates on pause and when opening Stats) and Share Card preview dialog before sharing.
- Profile display name in Settings (shown on Wrapped share cards) and AES-256-GCM encrypted backup/restore (`.sonora`).

### Fixed
- `libmediora.so` dynamic SONAME linking (`DT_NEEDED`), double status-bar top inset, and `FileProvider` `ClipData` permissions when sharing PNG cards.

## [0.0.1] - 2026-12-26

### Added
- Initial Sonora repository scaffold (`AGENTS.md`, `DESIGN.md`, `LICENSE`, `NOTICE`, bilingual `README`/`CHANGELOG`, `docs/architecture.md`, `desktop/` placeholder).
- Brand SVG assets (`assets/logo.svg`, `assets/favicon.svg`, `assets/og-image.svg`).
- Native Mediora YouTube C-ABI bridge (`native/mediora_bridge/bridge.mr`, `build-android.sh`, offline tests).
- Android app scaffold (`com.muaraai.sonora`) with Kotlin, Jetpack Compose, Media3, Room, DataStore, WorkManager, Coil 3, and JNI wrapper.
- Timezone-aware Listening Stats (`StatsAggregator`) and offline Wrapped PNG share cards (`sonora.muaraai.com · github.com/MuaraAI/Sonora`).
- GitHub Actions workflow for bridge tests, Android build, and APK releases.
