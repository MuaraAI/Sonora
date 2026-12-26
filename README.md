[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora is an open-source Android music player built by MuaraAI alongside [Mediora](https://github.com/MuaraAI/mediora). It streams audio from YouTube, saves tracks offline as native `.m4a` or `.opus` files without bundling FFmpeg, and plays local audio from your device in the same library.

The current version is `0.0.10` (Apache-2.0). A desktop client is planned for v2. On Android, runtime YouTube search and extraction run through native BoringSSL `YouTubeClient.kt` (InnerTube fallback chain), while `native/mediora_bridge/` (`libmediora.so`) is retained for v2 Desktop, version display, and URL/header policy. No Python or WebView runtime is bundled.

## Highlights (0.0.10)

- Unified playback across `MediaStore`, user-selected SAF folders (with smart duration/size/exclusion filters and embedded artwork extraction), offline downloads, and YouTube streaming.
- 256 MB LRU `SimpleCache` for streaming, background next-track prefetch at 70% progress, audio quality selector (`64 kbps` / `128 kbps` / `Best`), autoplay radio, sleep timer, and estimated data usage tracker.
- Three-tab navigation with horizontal swipe (`Home`, `Search`, `Library` with `All`, `Liked`, `History`, `Downloads`, `Local`, `Playlists`), long-press multi-select (bulk playlist/like/delete), sticky mini-player, live animated download progress, `TrackActionSheet` (incl. non-destructive metadata & 1:1 custom cover editor), and auto-mosaic 2x2 playlist covers.
- Synced and plain lyrics via LRCLIB (with `/api/search` fallback) and shareable Lyric Quote Cards.
- Timezone-aware listening stats (`ZoneId`, e.g. `Asia/Jakarta` / WIB) with play counts, artwork thumbnails, `All`/`YouTube`/`Local` filter, 1:1 profile avatar, offline unique User ID (`SNR-...`), and offline PNG Wrapped share cards (`9:16`, `4:5`, `1:1`, Top 3 or Top 5, 4 generative matte backdrops, Save to Gallery).
- Encrypted `.sonora` backup & restore (`BackupCrypto` v2: PBKDF2 210k + AES-256-GCM AAD), Dark/Light/System themes, EN/ID language switcher, and signed GitHub Releases auto-update with `SHA256SUMS.txt`.

## Repository layout

- `native/mediora_bridge/`: Shared Mora (`.mr`) C-ABI bridge for v2 Desktop and CI tests
- `android/`: Native Android app (Kotlin, Jetpack Compose, Media3, Room v3, DataStore)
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
