# Sonora Architecture

Sonora keeps both its **Android** (`~4 MB` arm64 APK, hard gate `<= 5 MB`) and **Desktop** (`~31 MiB` single Rust binary, hard gate `<= 35 MiB`) clients lean with zero Python, WebView, Electron, or FFmpeg.

```mermaid
flowchart TB
    subgraph UI["UI Layer (Jetpack Compose)"]
        Screens["Home / Search / Library / Settings / Stats"]
        Sheets["NowPlaying / Queue / Lyrics / TrackAction"]
        I18N["SonoraStrings (EN / ID)"]
        Cards["ShareCardRenderer (PNG / MediaStore)"]
    end

    subgraph Domain["Domain & Playback"]
        PC["PlaybackController (70% prefetch, autoplay, retries)"]
        QM["QueueManager"]
        ST["ListeningSessionTracker"]
        SVC["SonoraPlaybackService (Media3 + 256MB SimpleCache)"]
        HS["StreamHeaderStore (24-entry LRU)"]
        LYR["LyricsRepository (LRCLIB get/search)"]
    end

    subgraph Data["Data & Security"]
        DB["SonoraDatabase v3 (Room: 5 tables)"]
        PREFS["UserPreferences (DataStore: sonora_prefs)"]
        DW["DownloadWorker (WorkManager + .part resume)"]
        SC["MediaStoreScanner & FolderTreeScanner"]
        BC["BackupCrypto v2 (PBKDF2 210k + AES-GCM-AAD)"]
        UC["UpdateChecker (GitHub + SHA-256 cert pin)"]
    end

    subgraph NetNative["Networking & Native Bridge"]
        YT["YouTubeClient (InnerTube: VISIONOS/VR/IOS/ANDROID)"]
        MB["MedioraBridge (URL/header policy + JNI)"]
        SO["libsonora_jni.so + libmediora.so (Mora .mr)"]
    end

    Screens --> PC & DB & PREFS & LYR & Cards & BC & UC
    Sheets --> PC & LYR
    PC --> QM & ST & SVC & YT & DB
    SVC --> HS
    YT --> MB
    DW --> YT & MB & DB
    SC --> DB
    MB -.->|compiled & tested; fallback policy active| SO
```

## Key Directories

- `desktop/`: Native **Desktop** app (`v0.0.22+`, pure Rust + `iced 0.14`, `rodio` + `symphonia`, `rusqlite` bundled SQLite, `reqwest` `rustls`, pure-Rust Discord Rich Presence IPC, `649` Apache-2.0/MIT crates, zero GPLv3/AGPL).
- `android/`: Gradle root for Sonora **Android** (`com.muaraai.sonora`, `minSdk 26`, `compileSdk 35`, `targetSdk 35`, `arm64-v8a` & `x86_64` split APKs).
- `native/mediora_bridge/`: Shared Mora (`.mr`) C-ABI bridge exposing version and URL/header policy (plus CI tests via `mora check` / `mora test`).
- `.github/workflows/android-release.yml`: Runs Mora bridge tests, cross-compiles `libmediora.so`, runs Gradle unit tests + release assembly, generates `SHA256SUMS.txt`, and publishes GitHub Releases on `v*` tags.
- `.github/workflows/desktop-build.yml`: Builds & tests Linux (`ubuntu-latest`: `.deb` + `.tar.gz`) and Windows (`windows-latest`: `.exe` + `.zip`), generates `DESKTOP_SHA256SUMS.txt`, and attaches assets to `v*` releases.
- `.github/workflows/desktop-macos.yml`: Decoupled `macos-arm64` build (`.tar.gz` + `MACOS_SHA256SUMS.txt`) so macOS runner queues never block Linux/Windows releases.

## Data Layer & Storage

- **Room DB (`sonora.db`, version `4`, `exportSchema = false`)**:
  - Tables: `tracks` (`isLiked`, `likedAt`, `hasCustomMetadata`), `playlists`, `playlist_tracks` (CASCADE FKs, `position`, `repeatCount`), `playback_history`, `listening_events`, `cached_lyrics` (offline LRCLIB cache, 512 KB cap).
  - Migrations: `MIGRATION_1_2` (`isLiked`, `likedAt`), `MIGRATION_2_3` (`hasCustomMetadata`), and `MIGRATION_3_4` (`playlist_tracks.repeatCount` + `cached_lyrics`).
  - Pre-open downgrade guard (`PRAGMA user_version`) backs up `sonora.db` alongside `-wal`/`-shm` if a newer schema version is detected.
  - `TrackDao.syncLocalTracks()` skips deletes on empty scan and chunks deletions in batches of `500` (safe under SQLite's 999 bind-parameter limit on API 26-29).
- **DataStore (`sonora_prefs`)**: display name, `ZoneId`, theme (`DARK`/`LIGHT`/`SYSTEM`), `libraryViewMode`, `pinnedPlaylistIds` (max 4), SAF/excluded folder URIs, scan filters (`60s` / `100 KB`), `searchHistory` (max 10), `autoplayEnabled`, `appLanguage` (`EN`/`ID`), `audioQuality` (`LOW`/`MEDIUM`/`HIGH`), `estimatedDataBytes`, offline `userNumberId` / `userHashId`, and `profileAvatarUri`.
- **Storage Paths**:
  - `cacheDir/stream_cache`: 256 MB LRU `SimpleCache`.
  - `filesDir/downloads/`: Offline audio files (`.part` atomic finalize, 200 MB cap).
  - `filesDir/profile/avatar.jpg` & `filesDir/custom_covers/`: 512px center-cropped JPEGs (`SquareImageHelper`, 12 MB input cap).
  - `cacheDir/artworks/`: SAF embedded artwork cache (≤ 2 MB per track).
  - `cacheDir/shared_cards/` & `cacheDir/updates/`: Exposed strictly via `FileProvider` (`exported="false"`).

## Playback Source Priority

1. Offline downloaded file (`filesDir/downloads/<sanitizedId>.<ext>`)
2. Local device file (`MediaStore` or SAF document tree URI)
3. Cached stream data (`SimpleCache` via `CacheDataSource`)
4. Fresh YouTube stream URL resolved via `YouTubeClient.kt` (InnerTube fallback chain: `VISIONOS` -> `ANDROID_VR` -> `IOS` -> `ANDROID`; auto-refreshed on HTTP expiry and retried up to 2 times on network drop)

## Security & Integrity

- **No blind redirects**: `YouTubeClient`, `LyricsRepository`, `UpdateChecker`, `DownloadWorker`, and `SonoraPlaybackService` disable automatic redirects (`instanceFollowRedirects = false` / `allowCrossProtocolRedirects = false`) and validate hosts on every hop.
- **Backup (`BackupCrypto` v2)**: `SNRA` magic + version + 16B salt + 12B IV + AES-256-GCM ciphertext; PBKDF2-HMAC-SHA256 (`210,000` iterations), 33-byte header bound as GCM AAD, key material zeroed after use.
- **Updates (`UpdateChecker`)**: GitHub HTTPS host allowlist, canonical path containment inside `cacheDir/updates/`, 100 MB cap, `packageName` + higher `versionCode` + SHA-256 signing certificate pin check. CI also emits `SHA256SUMS.txt`.

## Contributor Invariants

1. **Dual YouTube path**: Android runtime extraction uses `YouTubeClient.kt` (BoringSSL) because Mora C99 hits `libssl.so.1.1` / `exit(1)` on Android; `MedioraBridge` remains for `getVersion()`, `isAllowedStreamUrl()`, `sanitizeHeaders()`, and v2 Desktop.
2. **Manual Room migrations**: With `exportSchema = false`, every entity change must bump `version` and add a manual `Migration`.
3. **Timezone invariant**: All stats and `ShareCardRenderer` dates use the user's configured `ZoneId`, never hardcoded UTC.
4. **Signing continuity**: Changing release signing keys breaks in-app updates because `UpdateChecker` pins against the installed app certificate.
