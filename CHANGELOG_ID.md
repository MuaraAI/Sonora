# Changelog

Semua perubahan penting pada Sonora dicatat di file ini.

## [0.0.2] - 2026-12-26

### Ditambahkan
- Bagian discovery di Home (strip `Artists` dan `Popular on YouTube` via Mediora) serta chip kategori cepat di Search.
- Filter pemindaian audio lokal (lewati track < 60 detik, file < 100 KB, folder dikecualikan, auto-skip WhatsApp/Ringtones/Alarms).
- Checkpoint statistik langsung (update saat pause dan saat membuka Stats) serta dialog preview Share Card sebelum dibagikan.
- Nama profil di Settings (tampil di kartu share Wrapped) serta backup/restore terenkripsi AES-256-GCM (`.sonora`).

### Diperbaiki
- Linking dinamis `libmediora.so` (`DT_NEEDED`), double inset status bar atas, dan izin `ClipData` `FileProvider` saat share PNG.

## [0.0.1] - 2026-12-26

### Ditambahkan
- Scaffold awal repositori Sonora (`AGENTS.md`, `DESIGN.md`, `LICENSE`, `NOTICE`, `README`/`CHANGELOG` bilingual, `docs/architecture.md`, placeholder `desktop/`).
- Aset brand SVG (`assets/logo.svg`, `assets/favicon.svg`, `assets/og-image.svg`).
- Bridge native Mediora YouTube C-ABI (`native/mediora_bridge/bridge.mr`, `build-android.sh`, unit test offline).
- Scaffold aplikasi Android (`com.muaraai.sonora`) dengan Kotlin, Jetpack Compose, Media3, Room, DataStore, WorkManager, Coil 3, dan JNI wrapper.
- Listening Stats timezone-aware (`StatsAggregator`) dan kartu share Wrapped PNG offline (`sonora.muaraai.com · github.com/MuaraAI/Sonora`).
- Workflow GitHub Actions untuk test bridge, build Android, dan rilis APK.
