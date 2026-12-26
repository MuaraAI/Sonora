[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

**A lightweight, open-source native Android music player powered by [Mediora](https://github.com/MuaraAI/mediora) (`MuaraAI`).**

Stream audio from YouTube, download tracks offline as native `.m4a`/`.opus` (no FFmpeg), and play local MP3/audio files in one clean, Spotify-inspired experience — complete with timezone-aware Listening Stats and shareable Wrapped cards.

- **License**: Apache-2.0
- **Status**: v1 (Android Mobile) in active development · v2 Desktop planned
- **Engine**: Mediora (`v0.6.1`) compiled via `mora 0.6.5` Android NDK target (`libmediora.so` via JNI)

## Highlights

- **Truly lightweight**: Zero Python runtime, zero WebView scrapers, zero bundled FFmpeg.
- **Unified Library**: Local device audio (`MediaStore`), online YouTube streaming, and offline downloads side by side.
- **Calm Spotify-inspired UX**: 3 bottom tabs (`Home`, `Search`, `Library`), sticky Mini-Player, swipe gestures, 1-tap Queue, Grid/List library toggle, and pinned playlists.
- **Listening Stats & Shareable Wrapped Cards**: Timezone-aware listening duration (`Asia/Jakarta` / WIB, WITA, WIT, UTC, or any `ZoneId`) with offline PNG Wrapped cards watermarked `sonora.muaraai.com` / `github.com/MuaraAI/Sonora`.

## Repository Layout

- `native/mediora_bridge/` — Shared Mora (`.mr`) C-ABI bridge for Android v1 & Desktop v2
- `android/` — Native Android app (Kotlin, Jetpack Compose, Media3, Room, DataStore)
- `desktop/` — Placeholder for v2 Desktop
- `assets/` — Brand SVG assets
- `docs/` — Architecture & contributor guides

## Documentation

- [Design System (`DESIGN.md`)](DESIGN.md)
- [Architecture (`docs/architecture.md`)](docs/architecture.md)
- [Engineering Guide (`AGENTS.md`)](AGENTS.md)
- [Changelog (`CHANGELOG.md`)](CHANGELOG.md)

## License

Licensed under the **Apache License 2.0** (see [LICENSE](LICENSE) and [NOTICE](NOTICE)).
