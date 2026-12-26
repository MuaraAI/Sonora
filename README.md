[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora is an open-source Android music player built by MuaraAI on top of [Mediora](https://github.com/MuaraAI/mediora). It streams audio from YouTube, saves tracks offline as native `.m4a` or `.opus` files without bundling FFmpeg, and plays local audio from your device in the same library.

The current version is `0.0.1` (Apache-2.0). A desktop client is planned for v2. YouTube extraction runs in-process through `libmediora.so`, compiled with `mora 0.6.5` for Android NDK instead of carrying a Python or WebView runtime.

## What is included in 0.0.1

- Local audio via `MediaStore` plus custom multi-folder selection (Storage Access Framework).
- YouTube search, background streaming with Media3, and native `.m4a`/`.opus` offline downloads.
- Three-tab navigation (`Home`, `Search`, `Library`), a sticky mini-player, swipe-to-queue, synced LRCLIB lyrics, playlist management, and a grid/list toggle.
- Timezone-aware listening stats (such as `Asia/Jakarta` / WIB, WITA, WIT, or UTC) with offline PNG share cards marked `sonora.muaraai.com` and `github.com/MuaraAI/Sonora`.
- Update checks against GitHub Releases (`MuaraAI/Sonora`).

## Repository layout

- `native/mediora_bridge/`: Shared Mora (`.mr`) C-ABI bridge for Android v1 and Desktop v2
- `android/`: Native Android app (Kotlin, Jetpack Compose, Media3, Room, DataStore)
- `desktop/`: Placeholder for v2 Desktop
- `assets/`: Brand SVG assets
- `docs/`: Architecture and contributor guides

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
