[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora adalah pemutar musik Android open-source buatan MuaraAI bersama [Mediora](https://github.com/MuaraAI/mediora). Lagu YouTube bisa diputar langsung, disimpan offline dalam format asli `.m4a` atau `.opus` tanpa FFmpeg, dan digabung dengan file MP3 maupun audio lokal lain di satu library.

Versi saat ini adalah `0.0.10` dengan lisensi Apache-2.0. Versi desktop direncanakan untuk v2. Di Android, pencarian dan ekstraksi YouTube saat runtime berjalan lewat `YouTubeClient.kt` (BoringSSL InnerTube fallback chain), sementara `native/mediora_bridge/` (`libmediora.so`) dipertahankan untuk v2 Desktop, info versi, dan kebijakan URL/header. Aplikasi tidak membawa runtime Python maupun WebView.

## Fitur Utama (0.0.10)

- Pemutaran terpadu dari `MediaStore`, banyak folder SAF pilihan user (dengan filter durasi/ukuran/pengecualian dan ekstraksi artwork embedded), unduhan offline, dan streaming YouTube.
- Cache streaming LRU 256 MB (`SimpleCache`), prefetch lagu berikutnya di progres 70%, pilihan kualitas audio (`64 kbps` / `128 kbps` / `Best`), autoplay radio, sleep timer, dan pelacak estimasi kuota data.
- Navigasi tiga tab dengan swipe kiri-kanan (`Home`, `Search`, `Library` berisi `All`, `Liked`, `History`, `Downloads`, `Local`, `Playlists`), multi-select tahan lama (aksi massal playlist/suka/hapus), mini-player, progress download beranimasi, `TrackActionSheet` (termasuk edit metadata & custom cover 1:1 tanpa mengubah file asli), serta cover playlist auto-mosaic 2x2.
- Lirik sinkron dan teks biasa dari LRCLIB (dengan fallback `/api/search`) serta Lyric Quote Card.
- Statistik durasi dengar berbasis zona waktu (`ZoneId`, mis. `Asia/Jakarta` / WIB) lengkap dengan jumlah putar, thumbnail cover, filter `All`/`YouTube`/`Local`, avatar profil 1:1, User ID offline unik (`SNR-...`), dan kartu share Wrapped PNG offline (`9:16`, `4:5`, `1:1`, Top 3 atau Top 5, 4 motif latar generatif matte, simpan ke galeri).
- Backup & restore terenkripsi `.sonora` (`BackupCrypto` v2: PBKDF2 210k + AES-256-GCM AAD), tema Dark/Light/System, pilihan bahasa EN/ID, dan auto-update GitHub Releases berverifikasi sertifikat + `SHA256SUMS.txt`.

## Struktur repo

- `native/mediora_bridge/`: Bridge Mora (`.mr`) C-ABI untuk v2 Desktop dan test CI
- `android/`: Aplikasi Android native (Kotlin, Jetpack Compose, Media3, Room v3, DataStore)
- `desktop/`: Placeholder untuk v2 Desktop
- `assets/`: Aset brand SVG
- `docs/`: Panduan arsitektur, fitur, dan kontributor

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
