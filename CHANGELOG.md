# Changelog

All notable changes to Sonora will be documented in this file.

## [0.0.24] - 2026-12-31

### Added
- **Desktop CLI (`sonora ctl`) & Lazy MCP Server (`sonora mcp`)** (`#92`, `#94`, `#96`): control Sonora from terminals or AI agents (Antigravity, Claude Code, Cursor) using zero extra crates.
  - Pure `std` Unix Domain Socket (`$XDG_RUNTIME_DIR/sonora.sock`, mode `0600`, zero open TCP ports), **Off by default** in **Settings → AI & CLI Control (MCP)** (0 thread/RAM overhead when disabled).
  - 13 scoped MCP JSON-RPC 2.0 tools over stdio (`sonora_status`, `sonora_play`, `sonora_pause`, `sonora_toggle`, `sonora_next`, `sonora_previous`, `sonora_seek`, `sonora_set_volume`, `sonora_toggle_like`, `sonora_list_playlists`, `sonora_create_playlist`, `sonora_get_stats`, `sonora_get_lyrics`). Never exposes pairing tokens, backup passwords, or destructive delete actions.
  - **`--target android`** remote command queue via encrypted `sonora-sync` (`poll_android_cmds` / `android_cmd_batch`, HMAC-SHA256 + anti-replay), with lightweight 3s foreground polling on Android (`LaunchedEffect`, zero open ports on phone, zero traffic when unpaired).
- **Zero-QR UDP LAN Auto-Discovery** (`#84`): `sonora-sync` automatically rediscovers paired Desktop IP/port changes on RFC1918 LAN (`port 54322`, zero secrets broadcast) without re-scanning QR codes.
- **Android `SyncSnapshot` Room Persistence** (`#91`): pulling library sync from Desktop now persists liked tracks & playlists atomically into Android Room DB (`withTransaction`), preserving existing downloads, custom metadata, and likes.
- **Homebrew Tap & CI Performance Budget Gates** (`#85`, `#90`, `#95`): automated `brew install muaraai/tap/sonora` updates on release, CI hard size gates (`APK <= 5.0 MB`, Desktop binary `<= 35 MiB`, `.deb <= 15 MiB`), `docs/performance-budget.md`, `AGENTS.md` rule #9, and local `scripts/bench.sh`.

### Performance & Security Hardening
- **Memory & CPU optimizations** (`#89`): lowered Desktop `ARTWORK_CACHE_CAP` `160 → 64`, precomputed romanized lyrics once on load (zero per-frame allocations), tightened Android Coil `MemoryCache` `0.12 → 0.08`, and added streaming `MAX_CSV_ROWS` (`501`) early-return caps on both platforms.
- **At-rest security hardening** (`#93`): encrypted Android `sonora_sync_prefs` `device_token` via Android Keystore (`AES-256-GCM`, transparent legacy plaintext migration) and restricted Desktop `sonora.db`, `-wal`, and `-shm` to mode `0600` on Unix.

### Docs & Website
- Updated Android & Desktop benchmarks to measured `v0.0.23` numbers across `README.md`, `README_ID.md`, `website/index.html`, and `website/script.js` (`#88`).

## [0.0.23] - 2026-12-30

### Added
- **Universal Playlist Migrator (Desktop & Android, zero login)** (`#80`): import public YouTube Music playlist URLs, Metrolist/InnerTune/OuterTune `.backup`/`.zip`/`.db` archives, Spotify/Exportify `.csv`, and `.m3u`/`.m3u8` playlists directly into Sonora without signing in or losing existing downloads/likes.
- **`sonora-sync` Encrypted LAN Wi-Fi Sync & Remote Control** (`#79`, `#82`): zero-cloud, zero-new-dependency pairing between Android and Desktop over **RFC1918 LAN only** (default fixed port `54321`, fallback `:0`) using **AES-256-GCM** encrypted frames, **HMAC-SHA256** (`±30s` anti-replay), and one-time 6-digit PINs embedded inside QR codes.
  - **Android QR Scanner (`play-services-code-scanner:16.1.0`, zero `CAMERA` permission)**: clean `Scan QR Code` primary CTA with collapsible *"Or paste pairing link"* fallback, remote `Prev / Play-Pause / Next` playback controls, `Sync Library` liked/playlist pull, and 1-click `Revoke`.
  - **Desktop calm paired UX**: hides QR automatically once at least one trusted device is paired (`+ Pair Device` toggle, `Copy Link`, `Regenerate QR`, and 1-click `Revoke`), polling remote commands & peer state while idle only when LAN Sync is enabled (default OFF).
- **Offline Korean & Japanese Lyrics Romanization (Desktop & Android)** (`#78`): zero-dependency offline Hangul (Revised Romanization) and Hiragana/Katakana (Hepburn Romaji) transliterator with a dual-line **`Rom`** toggle chip (only displayed when lyrics contain romanizable script).
- **Desktop UX Quick Wins** (`#81`): parallel `WEB_REMIX` + YouTube HTML search with Unicode relevance ranking, resizable persisted sidebar (`180–360px`), and right-click context menu on track rows.

### Security & Performance Hardening (`#83`)
- **Dual read-only security & memory/performance audit** (0 P0 Critical, 0 memory leaks found); resolved all **5 P1 High** and key P2 Medium findings:
  - Bounded `seen_nonces` replay cache (`±30s`, max 512 entries), `Semaphore(16)` connection cap, `5s` write timeout, `MAX_FRAME_BYTES` outbound guard, `cmd_queue` cap (16), `MAX_TRUSTED_PEERS` (16), strict `peer_id` binding, and queue clearing on `RevokeSyncPeer` (`desktop/src/sync.rs`, `desktop/src/app.rs`).
  - Numeric-only RFC1918 IPv4 / link-local IPv6 literal validation in Android `SonoraSyncClient` (eliminates DNS rebinding / TOCTOU and main-thread DNS ANR risk), plus strict 6-digit PIN & 64-hex key checks.
  - M3U import rejects UNC/network paths (`\\`, `//`) and allowlists audio extensions only before `Path::is_file()`; SQLite imports enforce `PRAGMA trusted_schema = OFF; PRAGMA query_only = ON;`, verify `sqlite_master.type = 'table'`, and add SQL `LIMIT` caps (`10000` songs / `50000` mappings).
  - Temp SQLite backup files created with `create_new(true)` + mode `0600` (Unix) and raw archive buffers dropped immediately after extraction to halve peak RAM; Android `isAllowedArtworkUrl` now requires empty `userInfo` and port `-1`/`443`.

## [0.0.22] - 2026-12-30

### New Platform — Desktop (Windows · Linux · macOS)
- **Sonora Desktop is here (`desktop/`, Rust + `iced 0.14`)**: a lightweight native desktop music player with zero Electron, WebView, Python, or FFmpeg and 100% Apache-2.0/MIT-compatible dependencies (`649` crates, zero GPLv3/AGPL).
- **Measured footprint (official `v0.0.22` Linux x86_64 release)**: `9.90 MiB` `.deb` / `12.96 MiB` `.tar.gz` (`30.68 MiB` single binary), **`321 ms`** cold start to live window, `104.6 MiB` PSS / `114.6 MiB` RSS settled idle (`~47.6 MiB` app `[anon]`+`[heap]`; rest is mapped binary & shared GPU/Vulkan drivers), and `0.33%–0.67%` idle CPU (`23` threads, `79` FDs).
- **Distribution & one-line installers**:
  - **Windows:** standalone `.exe` + portable `.zip`, plus PowerShell installer (`irm https://sonora.muaraai.com/install.ps1 | iex`) with SHA-256 verification, user `PATH`, and Start Menu shortcut; hides console window on release builds (`windows_subsystem = "windows"`), `CREATE_NO_WINDOW` for native pickers, and Named Pipe Discord IPC.
  - **Linux:** `.deb` + `.tar.gz`, plus shell installer (`curl -fsSL https://sonora.muaraai.com/install.sh | sh`) with SHA-256 verification and `.desktop` launcher/icon; Wayland support and Flatpak/Snap Discord IPC socket paths.
  - **macOS (`arm64`):** `.tar.gz` + shared `install.sh` installer, packaged via decoupled `.github/workflows/desktop-macos.yml` so Linux/Windows releases are never blocked by macOS runners (macOS assets auto-attach to the release).

### Desktop — Added & Improved
- **Full Android feature parity**: Spotify-inspired 3-panel UX with Android visual parity (Home shortcuts, 9 genre chips, Quick Picks, Artists, Discover; Search browse grid, local + YouTube dedup, live suggestions; Library filters, grid/list, bulk select, metadata/cover editor; Playlists mosaic covers, pin up to 4, per-track repeat counts, Undo, batch offline downloads; Queue shuffle history & autoplay; sticky Now Playing with synced LRCLIB + YouTube `MPLYt_` lyrics; 5-band EQ with soft limiter; Stats with timezone, ISO week, YT/Local split bar, Top Artists & Share/Lyric Cards with QR; Encrypted v2 backup/restore; Local folder scanner; Dark/AMOLED/Light themes & EN/ID i18n).
- **Discord Rich Presence (default On)**: pure-Rust zero-dependency local IPC (`Listening` activity, toggleable in Settings → General, never leaks local `file://` paths).
- **Dual-tier HD square artwork & `CatmullRom` resampling**: strips query/fragment params before checking `i.ytimg.com` suffixes, tries `maxresdefault.jpg` → `sddefault.jpg` → `hqdefault.jpg`, adds `center_crop_square_rgba()`, and separates `256×256` list thumbnails from `720×720` Now Playing hero artwork (skipping tiny placeholders).
- **Real audio RMS visualizer & smooth 20 FPS animations**: lock-free `AtomicU32` RMS metering in the audio EQ path drives a smooth `sin()` animated logo, `eq_bars`, and an 18-bar Now Playing visualizer **only while playing** (0% idle CPU).
- **Now Playing UX polish**: added clickable **UP NEXT** card (next 3 tracks) under the visualizer on wide screens and a compact horizontal header (`96px` cover) on narrow windows (`<680px`).
- **Auto-update check & modal**: single silent startup check against GitHub Releases when `!offline_mode`, opening an **Update available** modal (EN/ID) with release notes, `Later`, and `Download` (defers cleanly behind `What's New` and remembers per-session dismissal).
- **Playlist & responsive UI fixes**: wired sidebar `+` and `+ Create playlist` CTA to `OpenNewPlaylist` with automatic input focus (`sonora-playlist-name-input`), added explicit empty/error/success toasts on creation, pinned the playlist picker modal header/input above scrolling chips, stacked Stats **Share Card** header below `460px`, and added `Wrapping::None` on buttons so labels never wrap awkwardly.
- **Playback & security hardening**: `VISIONOS` primary client with `hls_url` `#EXT-X-MAP` init segment fallback, strict HTTPS/video-ID allowlists, managed `file://` artwork checks, streaming size caps, and safe external URL validation.
- **Memory & performance optimization**: eliminated `O(N²)` per-frame queue cloning (`QueueSource`), gated idle 250ms tick & Discord RPC updates, LRU artwork cache with `spawn_blocking` & `image::Limits`, cached SVG icon handles, 5 SQLite indexes + WAL PRAGMAs + batched transactions, `reqwest` `gzip`/`brotli` + single-flight `visitorData`, async `share_card` preview with `OnceLock<FontRef>` and polar ring rasterization, EQ flat bypass, `lto = true` + `panic = "abort"`, and async boot disk scans.

### Android
- **Notification & lockscreen cover fix (`SonoraApp.kt`, `SonoraPlaybackService.kt`)**: wired a `LetterboxCroppingBitmapLoader` into `MediaSession` so media notifications & lockscreen artwork reuse YouTube `4:3 → 16:9` dark letterbox cropping plus symmetric pure-black pillarbox cropping for `1:1` Topic covers.
- **Search & Home bugfixes (`MainActivity.kt`, `HomeScreen.kt`, `SonoraStrings.kt`)**: memoized `searchLocal` Flow with `remember(searchQuery)`, ran `fetchSearchSuggestions` in parallel so slow suggestions never block live YouTube results, added `suppressSuggestions` so clicking a suggestion or submitting search keeps the dropdown closed, guarded startup `popularTracks` & artist avatar backfill (plus refresh) with `offlineMode`, kept the Home `Popular on YouTube` refresh/retry button visible when history is non-empty, and bumped to `v0.0.22` (`versionCode = 22`).

### Website (`sonora.muaraai.com`)
- **Multi-OS Android + Desktop landing page (EN/ID)**: updated hero, SEO/OG/Twitter metadata, features, and benchmarks with measured Desktop numbers alongside Android, plus a clean cropped Linux Desktop Home screenshot (`desktop_01_home.png`).
- **Smart OS detection & quick installers**: auto-detects `Android`, `Windows`, `Linux`, `macOS`, and `iPhone`/`iPadOS 13+` in the hero CTA (showing a copyable `install.sh`/`install.ps1` strip for Desktop, highlighting the matching download card, and displaying a calm *"iOS isn't supported yet"* note on iPhone/iPad).
- **Multi-OS downloads & counter**: separate Android (`.apk`) and Desktop (`.exe`, `.zip`, `.deb`, `.tar.gz`, `macOS arm64`) cards hydrated from GitHub Releases with safe URL allowlisting, graceful pre-release fallback, and total download counting across APK + Desktop packages.

### CI & Maintenance
- **Dependabot hygiene (`.github/dependabot.yml`)**: ignores `version-update:semver-major` (including `0.x -> 0.y` breaking RustCrypto upgrades) for `/desktop` and groups safe `minor`/`patch` updates into a single weekly `desktop-minor` PR.
- **Release checksums**: publishes `DESKTOP_SHA256SUMS.txt` (`*.tar.gz *.deb *.zip *.exe`) and `MACOS_SHA256SUMS.txt` alongside Android `SHA256SUMS.txt`.

## [0.0.21] - 2026-12-29

### Fixed
- **Black letterbox bars on YouTube cover artwork (`SonoraApp.kt`, `Models.kt`)**: added a global Coil 3 `YouTubeLetterboxCropInterceptor` + `YouTubeLetterboxCropTransformation` that detects baked-in dark top/bottom letterbox bars on `4:3` `i.ytimg.com` `sddefault.jpg` / `hqdefault.jpg` thumbnails and crops them to crisp `16:9` (`640×360`), eliminating black gaps across `TrackRow`, `MiniPlayer`, `Home`, `Library`, `Queue`, `Stats`, and `NowPlayingSheet` fallback covers while leaving true `4:3`, `16:9` `maxresdefault.jpg`, and `1:1` covers untouched.

## [0.0.20] - 2026-12-29

### Fixed
- **Full-song playback & Mediora `v0.6.4` (`YouTubeClient.kt`, `SonoraPlaybackService.kt`, `PlaybackController.kt`)**: pinned `vendor/mediora` to **`v0.6.4`**, promoted `VISIONOS 1.02` (`RealityDevice17,1`, `visionOS 26.5.23O471`, Safari 26.0 UA, `visitorData`) as the primary client (`VISIONOS → IOS → ANDROID → ANDROID_VR → WATCH_HTML`), propagated the matching `User-Agent` through `StreamHeaderStore` (including `*.googlevideo.com` HLS segments), and added automatic `hlsManifestUrl` (`hls_url`) fallback via `androidx.media3:media3-exoplayer-hls` when direct streams receive HTTP 403.
- **HD cover artwork (`Models.kt`, `YouTubeClient.kt`, `NowPlayingSheet.kt`, `SonoraApp.kt`)**: stopped downgrading `hqdefault` to `mqdefault`, upgraded YouTube thumbnails to `sddefault.jpg` (`640×480`), `=w800-h800-l90-rj`, and `maxresdefault.jpg` on `NowPlayingSheet` (with fallback), added `pickBestThumbnail()`, and increased Coil disk cache from `32 MB` to `64 MB`.
- **Clean playback errors (`YouTubeClient.kt`, `PlaybackController.kt`)**: replaced raw HTTP 400 JSON and restricted-stream responses with concise user-friendly messages via `friendlyPlaybackError()`.

### Added
- **Official YouTube Music lyrics fallback (`YouTubeClient.kt`, `LyricsRepository.kt`)**: added `MPLYt_` lyrics lookup fallback when LRCLIB exact and search queries return no match, plus unit tests covering lyric browse ID parsing, JSON unescaping, `ytInitialPlayerResponse`, and `hlsManifestUrl` allowlist validation.

## [0.0.19] - 2026-12-29

### Fixed
- **Slow YouTube playback startup & HTTP 403 retry loops (`YouTubeClient.kt`, `PlaybackController.kt`)**: reordered `PLAYER_CLIENTS` to `IOS → ANDROID → ANDROID_VR → VISIONOS` (avoiding `VISIONOS` HTTP 400 and `ANDROID_VR` 403-blocked URLs), added client cooldown for HTTP 400 / `UNPLAYABLE` / `LOGIN_REQUIRED`, added `reportStreamUrlFailed()` + `excludeClients` so ExoPlayer 403 errors immediately fail over to the next healthy client instead of looping, and bypassed cached prefetch URLs during recovery. Offline downloads also benefit from the faster client order.

## [0.0.18] - 2026-12-29

### Fixed
- **In-app update check crash (`UpdateChecker.kt`)**: allowed nullable `name`, `body`, and `html_url` in `GitHubRelease` with `coerceInputValues = true` (fixes `SerializationException` when GitHub returns `"body": null`), added ProGuard keep rules, and enabled `generate_release_notes: true` on releases.
- **Delayed/missed update prompt (`MainActivity.kt`)**: decoupled startup update checks from local scanning & discovery calls (runs after 350ms), added throttled `ON_RESUME` re-checking (15 min), and surfaced real error messages on manual check/download failure.

### Added
- **GitHub Issue templates & in-app feedback (`SettingsScreen.kt`)**: added structured Bug Report and Feature Request forms under `.github/ISSUE_TEMPLATE/` and wired **Report a bug** (prefills Sonora version & non-PII device/Android info) and **Request a feature** inside **Settings → About**.

### Improved
- **UI & Dependencies**: upgraded the final 2 bare `AlertDialog`s (`What's New` and `Update`) to `SonoraDialog`; updated `room` (`2.8.5`), `work` (`2.12.0`), and `palette` (`1.1.0`).
- **CI Security & Speed**: pinned `softprops/action-gh-release` (`v3.1.1`) and `actions/download-artifact` (`v8.0.2`) to immutable commit SHAs, restricted `contents: write` solely to the `publish-release` job (#49), expanded `paths-ignore` for docs/assets/templates, and pinned incompatible toolchain majors in `.github/dependabot.yml`.

## [0.0.17] - 2026-12-29

### Added
- **5-band Audio Equalizer (`AudioEqualizerController.kt`, `EqualizerSheet.kt`)**: native Android `android.media.audiofx.Equalizer` attached to ExoPlayer's `audioSessionId` in `SonoraPlaybackService` with `Flat`, `Bass`, `Vocal`, `Pop`, `Rock`, and `Custom` presets persisted in DataStore (accessible from Settings and Now Playing).
- **Offline Mode & Wi-Fi only downloads**: Settings toggles to restrict playback/search/autoplay to local & downloaded tracks and constrain WorkManager downloads to `NetworkType.UNMETERED`.
- **Live search suggestions**: debounced `WEB_REMIX` `music/get_search_suggestions` results shown beneath the Search pill bar (`YouTubeClient.fetchSearchSuggestions()`), with unit tests for EQ math and suggestion JSON parsing.
- **Dependabot automation**: added `.github/dependabot.yml` (Gradle `/android` and GitHub Actions weekly schedule) and enabled vulnerability alerts + automated security updates.

### Improved
- **UI/UX Polish Phase 2**: introduced shared `SonoraDialog` and `SonoraTextField` helpers replacing bare Material 3 `AlertDialog` and form `OutlinedTextField` instances across `LibraryScreen`, `PlaylistDetailScreen`, `TrackActionSheet`, `NowPlayingSheet`, `QueueSheet`, and `SettingsScreen`; moved playlist trailing actions into `TrackRow`'s swipeable container; split Settings `General` card into `General` and `Appearance & playback` with clearer storage rows and separated destructive `Clear downloads`; decluttered the `StatsScreen` preview dialog; clamped `NowPlayingSheet` artwork, fixed download slot width, and overlaid `controlHint`; completed EN/ID i18n strings.

## [0.0.16] - 2026-12-28

### Improved
- **Typography & Design Tokens (`SonoraTheme.kt`, `ShareCardRenderer.kt`)**: fixed `SonoraBodyFont` cross-family weight mismatch by introducing `SonoraUiFont` (`Plus Jakarta Sans`) for buttons/tabs/labels, defined missing `headlineSmall`, `titleSmall`, `bodyLarge`, and `labelSmall` slots (eliminating stock Roboto fallback), strengthened AMOLED border contrast (`#2E3540`), and loaded Sonora's bundled TTF fonts in exported Share & Lyric Quote Cards.
- **MiniPlayer & Navigation Chrome (`MiniPlayer.kt`, `NavigationChrome.kt`)**: aligned MiniPlayer padding cleanly, moved the 2dp progress bar to the top edge (no corner clipping), softened harsh `#6B7588` outlines to `palette.border`, and unified button corner radius to `8dp`.
- **Search, Library, Queue, Lyrics, Now Playing & Stats polish**: pill-shaped Search bar with genre icons & ellipsis, roomier Library `GRID` track cards (removed cramped inline Like button), square `PlaylistMosaicCover` with `1.5dp` gaps & proportional empty icon, symmetric `QueueSheet` rows with middot separator, subtle drag handle on `NowPlayingSheet`, `headlineSmall` lyrics with ellipsized header subtitle, fixed-width rank column & bold tabular hero metric in `StatsScreen` with horizontal legend and muted timezone chip.
- **Mediora engine version (`bridge.mr`)**: updated reported `mediora_version` from `0.6.1` to `0.6.2`.

## [0.0.15] - 2026-12-28

### Fixed
- **Share Card & Lyric Quote Card QR scannability**: enlarged the offline QR badge from `82px`/`96–98px` to `136px` (Square) and `156–164px` (Story/Portrait/Lyric Quote Card), widened the white quiet zone (`max(12f, size * 0.09f)`), enabled filtered downsampling (`isFilterBitmap = true`), and adjusted `footerTop` / `titleWidth` so text never overlaps the badge.
- **Listening Stats single-day range**: `StatsAggregator.formatDateRange()` now shows a single date (`"28 Dec 2026"`) instead of `"28 Dec 2026 - 28 Dec 2026"` on Mondays / the 1st of the month.
- **`WEB_REMIX` artist cleanup**: stripped trailing `" and X more"` suffixes from YouTube Music search and related-track artist strings.

## [0.0.14] - 2026-12-28

### Added
- **YouTube Music `WEB_REMIX` integration** in `YouTubeClient.kt`: song-first search (`music.youtube.com/youtubei/v1/search`), topic suffix stripping, `LIVE`-only filtering, square HD (`=w544-h544-l90-rj`) covers, and Up-Next related tracks (`/next` `RDAMVM`) powering smarter autoplay (with transparent fallback to HTML search).
- **Playlist reorder & per-track repeat count (`Room v4`, `MIGRATION_3_4`)**: toggleable `↑`/`↓` reorder persisted to `playlist_tracks.position`, per-track repeat picker (`1×/2×/3×/5×/10×` or custom `1–20×`) with instant `seekTo(0)` replay and `Repeat X/Y` indicator in `NowPlayingSheet`.
- **Offline Room lyrics cache (`cached_lyrics`)**: `RAM → Room → LRCLIB → Room` lookup with 512 KB size cap and automatic eviction of corrupt entries.
- **AMOLED Pure Black theme** (`ThemeMode.AMOLED`, `#000000` background) and **Reduced Motion** support (`ANIMATOR_DURATION_SCALE == 0f`) in `SonoraEqualizer` and `SonoraSkeleton`.
- **Crash & DB downgrade safety**: redacted `UncaughtExceptionHandler` in `SonoraApp.attachBaseContext()` (`files/crashes/`) and `PRAGMA user_version` downgrade backup guard in `SonoraDatabase.kt` (moving `-wal`/`-shm` alongside backup).
- Full `TrackActionSheet` access inside playlists (plus **View artist**, **Share**, **Remove offline download**, and single-delete confirmation), **Retry** buttons across Search/Home/Artist/Lyrics, `"Jump to current"` pill in `LyricsSheet`, confirmation dialog for `QueueSheet` **Clear**, and EN/ID localization for `PlaylistDetailScreen` + singular `"1 track"` grammar.

### Fixed
- **Data safety & downloads**: `DownloadRepository.enqueue()` preserves custom metadata/likes/addedAt and uses `ExistingWorkPolicy.KEEP` to protect active `.part` progress; `DownloadWorker` checks `downloaded == totalExpected`, validates `.part.meta` (`quality|totalExpected|etag`), and retries transient HTTP 429/5xx/IO errors; cancelling active downloads before `deleteDownload()` / `clearAllDownloads()` / bulk delete.
- **YouTube streaming resilience**: rethrow `CancellationException` outside `runCatching`, `ExtractionCooldown` (30s → 60s for 429/automated-query 403 block), atomic per-client health tracking (`clientFailCounts.compute`), device-locale `hl`/`gl`, URL `expire=` parsing (adjusted with HTTP `Date` header), and removed unconditional `bytes=0-0` probe.
- **Playback & queue reliability**: fixed ghost `showNowPlaying`/`showLyrics`/`showQueue` sheets after queue clear, synced download status to open `NowPlayingSheet`, `resolveGen` guard for `isResolving`, `playWhenResolved` intent + reset on auto-advance/auto-skip, immediate stop when removing active track, `flushSession()` before instant replay, `bufferingSinceMs` + 12s stall watchdog, corrupt-download fallback to streaming, `playbackSpeed` restore on reconnect, `startIndex` for duplicate `videoId`, detached `flushSession()` in `release()`, and `repeatCount` preserved on `undoLastRemove()`.
- **Library, Search, Home, Stats & Share Card**: `observeLocal()` sorts by `addedAt DESC`, `History` expanded from 15 to 150, `searchLocal()` skips blank queries / escapes `%`/`_`/`\` / excludes non-offline YouTube duplicates, pinned playlist ghost ID cleanup + 5th-pin notice + `GRID` Pin/Like/`MoreVert` buttons, contextual bulk-delete confirmation dialogs, `HorizontalPager` gesture isolation + `BackHandler`, `StatsAggregator` `streakDays` respects `sourceFilter` + `<1m` formatting, `ShareCardRenderer` dynamic `"Top N tracks"` / empty state / dynamic quote bar height + disabled Save/Share while rendering, `BackupCrypto` trimmed passphrase length check, and distinct `UpdateChecker` offline/rate-limit/404 errors.
- **Security & Code Review hardening**: atomic `addTrackAt()` position shifting for Undo, `onShareLink` 11-char ID validation, stronger crash-log redaction regex, and fresh queue reads in `onSetTrackRepeat`.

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
