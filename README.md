[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora is an open-source Android music player built by MuaraAI alongside [Mediora](https://github.com/MuaraAI/mediora). It streams audio from YouTube, saves tracks offline as native `.m4a` or `.opus` files without bundling FFmpeg, and plays local audio from your device in the same library.

The current version is `0.0.21` (Apache-2.0). A desktop client is planned for `0.0.22`. On Android, runtime YouTube search and extraction run through native BoringSSL `YouTubeClient.kt` (YouTube Music `WEB_REMIX` song search/related tracks + `VISIONOS 1.02` / InnerTube / `WATCH_HTML` fallback chain with HLS fallback), while `native/mediora_bridge/` (`libmediora.so`, Mediora `v0.6.4`) is retained for Desktop, version display, and URL/header policy. No Python or WebView runtime is bundled.

## Screenshots (v0.0.10)

<p align="left">
  <img src="assets/screenshots/01_home.png" alt="Home screen" width="180" />
  <img src="assets/screenshots/02_now_playing.png" alt="Now Playing screen" width="180" />
  <img src="assets/screenshots/04_lyrics_view.png" alt="Synced Lyrics" width="180" />
  <img src="assets/screenshots/08_stats.png" alt="Listening stats" width="180" />
  <img src="assets/screenshots/09_share_card.png" alt="Wrapped Share Card preview" width="180" />
</p>

## Benchmarks (`v0.0.15` on `RMX2195`)

Measured directly on a Realme `RMX2195` (entry-level Android device) via `adb`:

| Metric | Result |
|---|---|
| APK size (`arm64-v8a`) | **3.63 MB** (`3,634,855 bytes`) |
| RAM usage (`TOTAL PSS`) | **~77.1 MB** (`78,954 KB`) |
| Cold startup (`am start -W`, steady-state) | **1.11 s** (`1,108 ms`; first post-install launch `1.84 s` during initial ART dexopt) |
| Crashes (`FATAL` / `AndroidRuntime`) | **0** |

## Highlights (0.0.21)

- Unified playback across `MediaStore`, user-selected SAF folders (with smart duration/size/exclusion filters and embedded artwork extraction), offline downloads, and YouTube Music `WEB_REMIX` streaming (song search, square HD covers, and Up-Next related autoplay).
- 256 MB LRU `SimpleCache` for streaming, background next-track prefetch at 70% progress, audio quality selector (`64 kbps` / `128 kbps` / `Best`), autoplay radio, sleep timer, playback stall watchdog, `ExtractionCooldown` (429/403), and estimated data usage tracker.
- Three-tab navigation (`Home`, `Search`, `Library` with `All`, `Liked`, `History`, `Downloads`, `Local`, `Playlists`), playlist reorder (`↑`/`↓`), per-track repeat count (`1–20×`), long-press multi-select with contextual bulk actions, `TrackActionSheet` (View artist, Share, Edit info & cover, Remove offline download), and auto-mosaic 2x2 playlist covers.
- Synced and plain lyrics via LRCLIB with **offline Room cache (`cached_lyrics`)**, smart auto-scroll (**"Jump to current"** pill), and shareable Lyric Quote Cards.
- Timezone-aware listening stats (`ZoneId`, e.g. `Asia/Jakarta` / WIB) with source-filtered streak, play counts, artwork thumbnails, `All`/`YouTube`/`Local` filter, 1:1 profile avatar, offline unique User ID (`SNR-...`), and offline PNG Wrapped share cards (`9:16`, `4:5`, `1:1`, Top 3 or Top 5, 4 generative matte backdrops, Save to Gallery, offline QR badge).
- Encrypted `.sonora` backup & restore (`BackupCrypto` v2: PBKDF2 210k + AES-256-GCM AAD), **Dark / AMOLED / Light / System** themes, reduced-motion support, EN/ID language switcher, redacted crash logs, DB downgrade guard, and signed GitHub Releases auto-update with `SHA256SUMS.txt`.

## Download

### Desktop One-Line Installer (v0.0.22+)

```bash
# Linux (x86_64) / macOS (arm64)
curl -fsSL https://raw.githubusercontent.com/MuaraAI/Sonora/main/install.sh | sh
```

```powershell
# Windows (x86_64, PowerShell)
irm https://raw.githubusercontent.com/MuaraAI/Sonora/main/install.ps1 | iex
```

*(Also available via Vercel redirect: `https://sonora.muaraai.com/install.sh` and `https://sonora.muaraai.com/install.ps1`.)*

### Android APK

- **Landing page:** [sonora.muaraai.com/download](https://sonora.muaraai.com/download)
- **Latest APK (GitHub Releases):** [github.com/MuaraAI/Sonora/releases/latest](https://github.com/MuaraAI/Sonora/releases/latest)
  - Choose `app-arm64-v8a-release.apk` for modern Android phones (`Android 8.0+ / API 26`).
  - Choose `app-x86_64-release.apk` for x86_64 emulators.
- Verify integrity with the published checksum file:

```bash
grep 'app-arm64-v8a-release.apk' SHA256SUMS.txt | sha256sum -c -
```

## Developer Setup

```bash
git clone https://github.com/MuaraAI/Sonora.git
cd Sonora

# Optional: compile shared Mora bridge (libmediora.so)
./native/mediora_bridge/build-android.sh

# Run unit tests and assemble split APKs
cd android
gradle testDebugUnitTest assembleRelease

# Install onto a connected device
adb install -r app/build/outputs/apk/release/app-arm64-v8a-release.apk
```

See [docs/building.md](docs/building.md) for prerequisites (JDK 17, Android SDK 35, NDK 27.2, CMake 3.22.1) and release signing environment variables.

## Repository layout

- `native/mediora_bridge/`: Shared Mora (`.mr`) C-ABI bridge for v2 Desktop and CI tests
- `android/`: Native Android app (Kotlin, Jetpack Compose, Media3, Room v4, DataStore)
- `website/`: Static landing page for `sonora.muaraai.com` (pure HTML/CSS/JS)
- `desktop/`: Placeholder for v2 Desktop
- `assets/`: Brand SVG assets
- `docs/`: Architecture, features, and contributor guides

## Documentation

- [Documentation Hub (`docs/README.md`)](docs/README.md)
- [Building from Source (`docs/building.md`)](docs/building.md)
- [Features Guide (`docs/features.md`)](docs/features.md)
- [Architecture (`docs/architecture.md`)](docs/architecture.md)
- [Design System (`DESIGN.md`)](DESIGN.md)
- [Engineering Guide (`AGENTS.md`)](AGENTS.md)
- [Changelog (`CHANGELOG.md`)](CHANGELOG.md)

## License

Licensed under the Apache License 2.0 (see [LICENSE](LICENSE) and [NOTICE](NOTICE)).
