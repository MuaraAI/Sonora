[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora adalah pemutar musik Android open-source buatan MuaraAI yang memakai [Mediora](https://github.com/MuaraAI/mediora) untuk mengambil stream audio dari YouTube. Lagu bisa diputar langsung, disimpan offline dalam format asli `.m4a` atau `.opus` tanpa FFmpeg, dan digabung dengan file MP3 maupun audio lokal lain di satu library.

Rilis awalnya ada di versi `0.0.1` dengan lisensi Apache-2.0. Versi desktop direncanakan untuk v2. Ekstraksi YouTube dijalankan langsung di dalam proses lewat `libmediora.so` yang dikompilasi menggunakan `mora 0.6.5` (Android NDK), sehingga aplikasi tidak perlu membawa runtime Python atau WebView.

## Isi rilis 0.0.1

- Pembacaan audio lokal lewat `MediaStore` ditambah pilihan banyak folder secara manual (Storage Access Framework).
- Pencarian YouTube, pemutaran latar belakang dengan Media3, dan unduhan offline `.m4a`/`.opus`.
- Navigasi tiga tab (`Home`, `Search`, `Library`), mini-player yang menempel di atas tab, gestur geser untuk antrean putar, lirik sinkron dari LRCLIB, playlist lokal, dan pilihan tampilan daftar atau grid.
- Statistik durasi dengar yang mengikuti zona waktu pilihan (misalnya `Asia/Jakarta` / WIB, WITA, WIT, atau UTC) beserta ekspor kartu PNG offline ber-watermark `sonora.muaraai.com` dan `github.com/MuaraAI/Sonora`.
- Pengecekan pembaruan langsung dari GitHub Releases (`MuaraAI/Sonora`).

## Struktur repo

- `native/mediora_bridge/`: Bridge Mora (`.mr`) C-ABI yang dipakai bersama Android v1 dan Desktop v2
- `android/`: Aplikasi Android native (Kotlin, Jetpack Compose, Media3, Room, DataStore)
- `desktop/`: Placeholder untuk v2 Desktop
- `assets/`: Aset brand SVG
- `docs/`: Panduan arsitektur dan kontributor

## Dokumentasi

- [Pusat Dokumentasi (`docs/README_ID.md`)](docs/README_ID.md)
- [Cara Build (`docs/building_ID.md`)](docs/building_ID.md)
- [Panduan Fitur (`docs/features_ID.md`)](docs/features_ID.md)
- [Arsitektur (`docs/architecture.md`)](docs/architecture.md)
- [Design System (`DESIGN.md`)](DESIGN.md)
- [Panduan Engineering (`AGENTS.md`)](AGENTS.md)
- [Changelog (`CHANGELOG_ID.md`)](CHANGELOG_ID.md)

## Lisensi

Berlisensi Apache License 2.0 (lihat [LICENSE](LICENSE) dan [NOTICE](NOTICE)).
