# Changelog

All notable changes to Sonora will be documented in this file.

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
