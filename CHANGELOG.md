# Changelog

All notable changes to Sonora will be documented in this file.

## [0.0.1] - 2026-12-26

### Added
- Initial Sonora repository scaffold (`AGENTS.md`, `DESIGN.md`, `LICENSE`, `NOTICE`, bilingual `README`/`CHANGELOG`, `docs/architecture.md`, `desktop/` placeholder).
- Brand SVG assets (`assets/logo.svg`, `assets/favicon.svg`, `assets/og-image.svg`).
- Native Mediora YouTube C-ABI bridge (`native/mediora_bridge/bridge.mr`, `build-android.sh`, offline tests).
- Android app scaffold (`com.muaraai.sonora`) with Kotlin, Jetpack Compose, Media3, Room, DataStore, WorkManager, Coil 3, and JNI wrapper.
- Timezone-aware Listening Stats (`StatsAggregator`) and offline Wrapped PNG share cards (`sonora.muaraai.com · github.com/MuaraAI/Sonora`).
- GitHub Actions workflow for bridge tests, Android build, and APK releases.
