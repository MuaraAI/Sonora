# Features Guide (`0.0.24`)

[English](features.md) | [Bahasa Indonesia](features_ID.md)

Complete feature matrix and honest limitations for **Sonora `v0.0.24`** (Apache-2.0) across **Android** (Kotlin + Jetpack Compose + Media3 + Room v4) and **Desktop** (pure Rust + `iced 0.14` + `rodio`/`symphonia` + bundled SQLite).

---

## Feature Matrix (Android vs Desktop)

| Category | Feature | Android | Desktop |
| --- | --- | :---: | :---: |
| **Playback** | Media3 ExoPlayer (`Android`) / `rodio` + `symphonia` (`Desktop`) | Yes | Yes |
| | YouTube streaming via InnerTube fallback chain + HLS | Yes | Yes |
| | Native offline downloads (`.m4a`/`.opus`, zero FFmpeg, atomic `.part` swap) | Yes | Yes |
| | 256 MB LRU stream cache + 70% next-track prefetch + quality selector (`64`/`128`/`Best`) | Yes | Yes |
| | Shuffle history, autoplay radio, sleep timer, stall watchdog | Yes | Yes |
| **Search & Discovery** | Live suggestions + local/YouTube deduplication | Yes | Yes |
| | Parallel `WEB_REMIX` + YouTube HTML search with Unicode relevance ranking | — | Yes |
| | Smart Discovery & Artist detail view | Yes | Yes |
| **Library & Playlists** | `MediaStore` + SAF folders (Android) / Local folder scanner (Desktop) | Yes | Yes |
| | Filters, sort, grid/list view, bulk multi-select, metadata & cover editor | Yes | Yes |
| | Playlists: auto-mosaic 2×2 covers, pin up to 4, reorder, per-track repeat (`1–20×`), Undo | Yes | Yes |
| | Resizable persisted sidebar (`180–360px`) & right-click context menu | — | Yes |
| **Lyrics & Romanization** | Synced LRCLIB + YouTube `MPLYt_` fallback + offline cache | Yes | Yes |
| | **Offline KR/JP romanization** (`Rom` toggle: Hangul Revised + Hiragana/Katakana Hepburn) | Yes | Yes *(precomputed on load)* |
| **Playlist Migrator** | **Zero-login import**: YouTube Music public URLs, Metrolist/InnerTune `.backup`/`.zip`/`.db`, Spotify/Exportify `.csv`, `.m3u`/`.m3u8` | Yes *(CSV cap 501 rows)* | Yes *(CSV cap 501 rows, SQLite `query_only`)* |
| **LAN Sync (`sonora-sync`)** | Encrypted RFC1918 LAN pairing (`AES-256-GCM` + `HMAC-SHA256`, `±30s`, anti-replay) | Yes *(Play Services QR, no `CAMERA` perm)* | Yes *(port `54321`, calm paired UX, default Off)* |
| | **Zero-QR UDP auto-discovery** (`port 54322`, no secrets broadcast) | Yes | Yes |
| | **Atomic Room `SyncSnapshot` persistence** (`withTransaction`, keeps local downloads) | Yes | Host |
| **CLI & MCP Control** | `sonora ctl` CLI & lazy `sonora mcp` stdio server (13 JSON-RPC 2.0 tools, `0600` socket, default Off) | Receives via 3s foreground polling | Yes *(Linux/macOS)* |
| | `--target android` remote playback command forwarding over `sonora-sync` | Target | Controller |
| **Stats & Share Cards** | Timezone-aware listening stats (`ZoneId`), streaks, YT/Local split, Top Artists | Yes | Yes |
| | Offline PNG Wrapped (`9:16`, `4:5`, `1:1`) & Lyric Quote Cards w/ offline QR | Yes | Yes |
| **Audio & EQ** | 5-band Equalizer + soft limiter / presets | Yes *(native `audiofx`)* | Yes *(biquad + RMS visualizer)* |
| **UX & Themes** | Dark / AMOLED / Light themes, EN/ID i18n, auto letterbox/pillarbox artwork crop | Yes *(+ System theme)* | Yes *(3-panel + `<680px` compact)* |
| **Backup & Updates** | Encrypted `.sonora` backup v2 (`PBKDF2 210k` + `AES-256-GCM AAD`) | Yes | Yes |
| | GitHub release update check (Android: SHA-256 cert-pinned auto-install; Desktop: modal + link) | Yes | Yes |
| **Integrations** | Discord Rich Presence local IPC (`Listening`, never leaks `file://`) | — | Yes *(default On, opt-out)* |
| | Homebrew Tap (`brew install muaraai/tap/sonora`) | — | macOS `arm64` |

---

## Performance & Footprint (`v0.0.24`)

See [performance-budget.md](performance-budget.md) for CI hard gates and pre-release `./scripts/bench.sh` rules:
- **Android (`RMX2195`, `arm64-v8a`)**: **`4.10 MB`** APK (`<= 5.0 MB` CI gate), **`89.1 MiB`** PSS (`t=15s`), **`921 ms`** steady-state cold start, Coil memory cache capped at `8%` (`0.08`).
- **Desktop (`linux-x86_64`, Wayland/Hyprland)**: **`31.13 MiB`** binary (`<= 35 MiB` CI gate), **`10.05 MiB`** `.deb` (`<= 15 MiB` CI gate), **`96.8 MiB`** PSS (`58.8 MiB` `Pss_Anon`), **`420 ms`** steady-state cold start, **`0.33%`** idle CPU, `ARTWORK_CACHE_CAP = 64`.

---

## Known Limitations (Honest)

- **No offline audio file transfer via `sonora-sync` yet**: sync currently transfers metadata (liked tracks & playlist track IDs) and playback commands only.
- **Desktop IPC (`sonora ctl` / `sonora mcp`) is Unix-only**: Linux and macOS supported; Windows Named Pipe IPC is not yet implemented.
- **Android `--target android` polling is foreground-only**: `MainActivity` polls Desktop every `3s` while active in composition (zero background wake locks or open ports on phone).
- **Romanization covers Hangul & Hiragana/Katakana only**: Kanji-to-Romaji dictionary is intentionally omitted to stay zero-dependency and lightweight.
- **LAN Sync is RFC1918 LAN-only**: public/WAN IPs and hostnames are rejected by design; Android requires numeric private IPs.
- **YouTube upstream limits**: 320 kbps is unavailable; extraction depends on public upstream endpoints (mitigated with fallback chains and cooldown).
- **Backups exclude local `file://` media**: custom `file://` avatars/covers and SAF artworks are not embedded in `.sonora` backup archives.
- **Discord RPC is Desktop-only** and requires a local Discord/Vesktop client exposing `discord-ipc-*`.
