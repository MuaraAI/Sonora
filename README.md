[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora is an open-source **Android & Desktop (Windows, Linux, macOS)** music player built by MuaraAI alongside [Mediora](https://github.com/MuaraAI/mediora). It streams audio from YouTube, saves tracks offline as native `.m4a` or `.opus` files without bundling FFmpeg, and plays local audio from your device in the same library.

The current version is `0.0.24` (Apache-2.0). **Desktop (`desktop/`)** is written in pure **Rust + `iced 0.14`** (`649` crates, zero GPLv3/AGPL, zero Electron/WebView/Python/FFmpeg). On **Android (`android/`)**, runtime YouTube search and extraction run through native BoringSSL `YouTubeClient.kt` (YouTube Music `WEB_REMIX` + `VISIONOS 1.02` / InnerTube / `WATCH_HTML` fallback chain with HLS fallback), while `native/mediora_bridge/` (`libmediora.so`, Mediora `v0.6.4`) is retained for version display and URL/header policy.

## Screenshots

### Desktop (Linux, v0.0.22)

<p align="left">
  <img src="assets/screenshots/desktop_01_home.webp" alt="Sonora Desktop Home screen" width="430" />
  <img src="assets/screenshots/desktop_02_now_playing.webp" alt="Sonora Desktop Now Playing" width="430" />
</p>
<p align="left">
  <img src="assets/screenshots/desktop_04_library.webp" alt="Sonora Desktop Library + Queue" width="430" />
  <img src="assets/screenshots/desktop_05_stats.webp" alt="Sonora Desktop Stats + Queue" width="430" />
</p>

### Android (v0.0.22)

<p align="left">
  <img src="assets/screenshots/01_home.webp" alt="Home screen" width="160" />
  <img src="assets/screenshots/02_now_playing.webp" alt="Now Playing screen" width="160" />
  <img src="assets/screenshots/04_lyrics_view.webp" alt="Synced Lyrics" width="160" />
  <img src="assets/screenshots/11_equalizer.webp" alt="5-Band Equalizer" width="160" />
  <img src="assets/screenshots/09_share_card.webp" alt="Wrapped Share Card preview" width="160" />
</p>

## Why Sonora?

| Dimension | Sonora (`v0.0.24`) | Typical Electron / WebView Players | Typical Closed-Source Streaming Apps |
|---|---|---|---|
| **Stack & footprint** | Native Rust + `iced 0.14` (`31.13 MiB`) / Kotlin + Media3 (`4.10 MB` APK); zero FFmpeg/Python | Bundles Chromium + Node.js runtime | Proprietary hybrid/native bundles |
| **Login & privacy** | Zero login, zero cloud, zero telemetry SDKs; Apache-2.0 open source | Varies; larger WebView/Node surface | Account-gated clouds & opaque telemetry |
| **LAN Sync & AI Control** | Encrypted RFC1918 LAN sync (`AES-256-GCM`) + opt-in `0600` CLI & MCP (`Off` by default) | Usually cloud-based or third-party plugins | Cloud-only; closed APIs |
| **Budget accountability** | Public CI hard gates (`<= 5 MB` APK, `<= 35 MiB` binary) + `./scripts/bench.sh` | Rarely hard-gated in public CI | No public reproducible benchmarks |
| **Tradeoffs (honest)** | Early release; relies on public YouTube endpoints (mitigated w/ fallback chain) | Mature browser-grade plugin ecosystems | Official licensed catalog SLAs |

See full matrices in [docs/features.md](docs/features.md), [docs/security.md](docs/security.md), and [docs/performance-budget.md](docs/performance-budget.md).

## Benchmarks

### Desktop (Linux x86_64 official `v0.0.24` release, Wayland / Hyprland)

| Metric | Result |
|---|---|
| Packages (`.deb` / `.tar.gz`) | **10.05 MiB** / **13.13 MiB** (`25.01 MiB` Windows `.exe` / `11.41 MiB` `.zip` / `10.12 MiB` macOS `arm64`) |
| Single binary size | **31.13 MiB** (`32,643,712 bytes`, stripped, fat LTO) |
| Cold startup (steady-state) | **420 ms** (`0.42 s`; first post-install `1.52 s`) |
| RAM usage (settled idle, `t=12s–15s`) | **96.8 MiB PSS** / **120.3 MiB RSS** (`58.8 MiB` app `Pss_Anon`; rest is mapped binary & shared GPU/Vulkan drivers) |
| Idle CPU (settled) | **0.33%** (1 core = 100%, `23` threads) |
| Dependencies | **649 crates** (Apache-2.0/MIT compatible, 0 GPLv3/AGPL) |

### Android (`v0.0.24` on `RMX2195`)

Measured directly on a Realme `RMX2195` (entry-level Android device) via `adb`:

| Metric | Result |
|---|---|
| APK size (`arm64-v8a`) | **4.10 MB** (`4,095,348 bytes` / `3.91 MiB`) |
| RAM usage (`TOTAL PSS`, `t=15s`) | **89.1 MiB** (`91,204 KB` PSS; down from `97.2 MiB` post-launch in `v0.0.23`) |
| Cold startup (`am start -W`, steady-state) | **921 ms** median (`831`–`1,052 ms`; first post-update launch `1.60 s`) |
| Crashes (`FATAL` / `AndroidRuntime`) | **0** |

## Highlights (0.0.24)

- **Desktop CLI (`sonora ctl`) & Lazy MCP Server (`sonora mcp`)**: control playback, playlists, lyrics, and stats from terminals or AI agents (Antigravity, Claude Code, Cursor) over a `0600` local Unix socket — **Off by default**, zero extra crates, 13 scoped stdio JSON-RPC 2.0 tools, plus **`--target android`** remote command forwarding via `sonora-sync`.
- **`sonora-sync` Encrypted LAN Wi-Fi Sync & Auto-Discovery**: zero-cloud pairing over RFC1918 LAN (`AES-256-GCM` + `HMAC-SHA256`), QR scanner on Android (zero `CAMERA` permission), UDP auto-discovery (`port 54322`), atomic Room `SyncSnapshot` persistence, and Android Keystore token encryption.
- **Universal Playlist Migrator & Offline KR/JP Romanization**: import public YouTube Music URLs, Metrolist/InnerTune/OuterTune `.backup`/`.zip`/`.db`, Spotify/Exportify `.csv`, and `.m3u`/`.m3u8` without login; dual-line **`Rom`** toggle for Korean Hangul and Japanese Kana lyrics offline.
- **Performance Budget Gates**: CI hard gates (`APK <= 5.0 MB`, Desktop binary `<= 35 MiB`, `.deb <= 15 MiB`), [performance-budget.md](docs/performance-budget.md), pre-release `./scripts/bench.sh`, tighter artwork/Coil caches, and `0600` Desktop SQLite permissions.

### Core Platform Highlights (0.0.22+)

- **New Platform — Desktop (Windows · Linux · macOS)**: Spotify-inspired 3-panel UX with full Android feature parity, pure Rust + `iced 0.14`, dual-tier HD square artwork (`256×256` list / `720×720` hero, `CatmullRom`), lock-free RMS audio metering driving a smooth 20 FPS animated logo & 18-bar Now Playing visualizer (0% idle CPU), clickable `UP NEXT`, compact narrow Now Playing (`<680px`), Discord Rich Presence local IPC (default On, toggleable in Settings), startup auto-update check & modal, and cross-OS one-line installers with SHA-256 verification.
- Unified playback across `MediaStore`, user-selected SAF folders / local Desktop folders (with smart duration/size/exclusion filters and embedded artwork extraction), offline downloads, and YouTube Music `WEB_REMIX` streaming (song search, square HD covers, and Up-Next related autoplay).
- 256 MB LRU streaming cache, background next-track prefetch at 70% progress, audio quality selector (`64 kbps` / `128 kbps` / `Best`), autoplay radio, sleep timer, playback stall watchdog, `ExtractionCooldown` (429/403), and estimated data usage tracker.
- Playlists with reorder (`↑`/`↓`), per-track repeat count (`1–20×`), pin up to 4, auto-mosaic 2x2 covers, long-press multi-select / bulk actions, `TrackActionSheet` (View artist, Share, Edit info & cover, Remove offline download), and exact-position Undo.
- Synced and plain lyrics via LRCLIB + YouTube `MPLYt_` fallback with **offline cache**, smart auto-scroll (**"Jump to current"** pill), and shareable Lyric Quote Cards.
- Timezone-aware listening stats (`ZoneId`, e.g. `Asia/Jakarta` / WIB) with source-filtered streak, play counts, artwork thumbnails, `All`/`YouTube`/`Local` filter, 1:1 profile avatar, offline unique User ID (`SNR-...`), and offline PNG Wrapped share cards (`9:16`, `4:5`, `1:1`, Top 3 or Top 5, 4 generative matte backdrops, offline QR badge).
- **5-band Equalizer** (native Android `Equalizer` / Rust biquad EQ + soft limiter on Desktop), encrypted `.sonora` backup & restore (`BackupCrypto` v2: PBKDF2 210k + AES-256-GCM AAD), **Dark / AMOLED / Light** themes, EN/ID language switcher, Android notification letterbox/pillarbox crop fix, and signed/checksummed GitHub Releases.

## Download

### Desktop One-Line Installer (v0.0.22+)

```bash
# macOS (arm64) — Homebrew
brew install muaraai/tap/sonora
```

```bash
# Linux (x86_64) / macOS (arm64) — One-line script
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

### Desktop (Rust + `iced 0.14`)

```bash
cd desktop
cargo test --locked
cargo build --release --locked
```

### Android (Kotlin + Jetpack Compose)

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

See [docs/building.md](docs/building.md) for prerequisites (Rust toolchain, JDK 17, Android SDK 35, NDK 27.2, CMake 3.22.1) and release signing environment variables.

## Repository layout

- `desktop/`: Native Desktop app (Rust, `iced 0.14`, `rodio`, `rusqlite`, Discord RPC IPC)
- `android/`: Native Android app (Kotlin, Jetpack Compose, Media3, Room v4, DataStore)
- `native/mediora_bridge/`: Shared Mora (`.mr`) C-ABI bridge for version display, URL/header policy, and CI tests
- `website/`: Static landing page for `sonora.muaraai.com` (multi-OS + smart OS detect, pure HTML/CSS/JS)
- `install.sh` / `install.ps1`: Cross-OS Desktop one-line installers with SHA-256 verification
- `assets/`: Brand SVG assets & Android screenshots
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
