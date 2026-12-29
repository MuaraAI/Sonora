[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora adalah pemutar musik Android open-source buatan MuaraAI bersama [Mediora](https://github.com/MuaraAI/mediora). Lagu YouTube bisa diputar langsung, disimpan offline dalam format asli `.m4a` atau `.opus` tanpa FFmpeg, dan digabung dengan file MP3 maupun audio lokal lain di satu library.

Versi saat ini adalah `0.0.21` dengan lisensi Apache-2.0. Versi desktop direncanakan untuk `0.0.22`. Di Android, pencarian dan ekstraksi YouTube saat runtime berjalan lewat `YouTubeClient.kt` (YouTube Music `WEB_REMIX` + BoringSSL `VISIONOS 1.02` / InnerTube / `WATCH_HTML` dengan fallback HLS), sementara `native/mediora_bridge/` (`libmediora.so`, Mediora `v0.6.4`) dipertahankan untuk Desktop, info versi, dan kebijakan URL/header. Aplikasi tidak membawa runtime Python maupun WebView.

## Tangkapan Layar (v0.0.10)

<p align="left">
  <img src="assets/screenshots/01_home.png" alt="Layar Home" width="180" />
  <img src="assets/screenshots/02_now_playing.png" alt="Layar Now Playing" width="180" />
  <img src="assets/screenshots/04_lyrics_view.png" alt="Lirik sinkron" width="180" />
  <img src="assets/screenshots/08_stats.png" alt="Statistik dengar" width="180" />
  <img src="assets/screenshots/09_share_card.png" alt="Preview Share Card" width="180" />
</p>

## Benchmark (`v0.0.15` di `RMX2195`)

Diukur langsung di Realme `RMX2195` (HP Android entry-level) lewat `adb`:

| Metrik | Hasil |
|---|---|
| Ukuran APK (`arm64-v8a`) | **3.63 MB** (`3,634,855 bytes`) |
| Penggunaan RAM (`TOTAL PSS`) | **~77.1 MB** (`78,954 KB`) |
| Cold startup (`am start -W`, steady-state) | **1.11 detik** (`1,108 ms`; launch pertama setelah install `1.84 detik` saat ART dexopt awal) |
| Crash (`FATAL` / `AndroidRuntime`) | **0** |

## Fitur Utama (0.0.21)

- Pemutaran terpadu dari `MediaStore`, banyak folder SAF pilihan user (dengan filter durasi/ukuran/pengecualian dan ekstraksi artwork embedded), unduhan offline, dan streaming YouTube Music `WEB_REMIX` (pencarian lagu, cover kotak HD, dan autoplay Up-Next).
- Cache streaming LRU 256 MB (`SimpleCache`), prefetch lagu berikutnya di progres 70%, pilihan kualitas audio (`64 kbps` / `128 kbps` / `Best`), autoplay radio, sleep timer, watchdog stall playback, `ExtractionCooldown` (429/403), dan pelacak estimasi kuota data.
- Navigasi tiga tab (`Home`, `Search`, `Library` berisi `All`, `Liked`, `History`, `Downloads`, `Local`, `Playlists`), atur urutan lagu playlist (`↑`/`↓`), ulang per lagu (`1–20×`), multi-select tahan lama dengan dialog bulk-delete kontekstual, mini-player, progress download beranimasi, `TrackActionSheet` (View artist, Share, Edit info & cover, hapus unduhan), serta cover playlist auto-mosaic 2x2.
- Lirik sinkron dan teks biasa dari LRCLIB dengan **cache offline di Room (`cached_lyrics`)**, auto-scroll pintar (pill **"Jump to current"**), serta Lyric Quote Card.
- Statistik durasi dengar berbasis zona waktu (`ZoneId`, mis. `Asia/Jakarta` / WIB) lengkap dengan streak sesuai filter sumber, jumlah putar, thumbnail cover, filter `All`/`YouTube`/`Local`, avatar profil 1:1, User ID offline unik (`SNR-...`), dan kartu share Wrapped PNG offline (`9:16`, `4:5`, `1:1`, Top 3 atau Top 5, 4 motif latar generatif matte, simpan ke galeri, badge QR offline).
- Backup & restore terenkripsi `.sonora` (`BackupCrypto` v2: PBKDF2 210k + AES-256-GCM AAD), tema **Dark / AMOLED / Light / System**, dukungan reduced motion, pilihan bahasa EN/ID, log crash ter-redaksi, pengaman downgrade DB, dan auto-update GitHub Releases berverifikasi sertifikat + `SHA256SUMS.txt`.

## Unduh

### Installer Desktop 1-Baris (v0.0.22+)

```bash
# Linux (x86_64) / macOS (arm64)
curl -fsSL https://raw.githubusercontent.com/MuaraAI/Sonora/main/install.sh | sh
```

```powershell
# Windows (x86_64, PowerShell)
irm https://raw.githubusercontent.com/MuaraAI/Sonora/main/install.ps1 | iex
```

*(Tersedia juga lewat redirect Vercel: `https://sonora.muaraai.com/install.sh` dan `https://sonora.muaraai.com/install.ps1`.)*

### APK Android

- **Website:** [sonora.muaraai.com/download](https://sonora.muaraai.com/download)
- **APK Terbaru (GitHub Releases):** [github.com/MuaraAI/Sonora/releases/latest](https://github.com/MuaraAI/Sonora/releases/latest)
  - Pilih `app-arm64-v8a-release.apk` untuk HP Android modern (`Android 8.0+ / API 26`).
  - Pilih `app-x86_64-release.apk` untuk emulator x86_64.
- Verifikasi integritas file dengan `SHA256SUMS.txt`:

```bash
grep 'app-arm64-v8a-release.apk' SHA256SUMS.txt | sha256sum -c -
```

## Setup Developer

```bash
git clone https://github.com/MuaraAI/Sonora.git
cd Sonora

# Opsional: kompilasi bridge Mora (libmediora.so)
./native/mediora_bridge/build-android.sh

# Jalankan unit test dan build split APK
cd android
gradle testDebugUnitTest assembleRelease

# Install ke HP yang terhubung
adb install -r app/build/outputs/apk/release/app-arm64-v8a-release.apk
```

Lihat [docs/building_ID.md](docs/building_ID.md) untuk daftar toolchain (JDK 17, Android SDK 35, NDK 27.2, CMake 3.22.1) dan variabel environment signing rilis.

## Struktur repo

- `native/mediora_bridge/`: Bridge Mora (`.mr`) C-ABI untuk v2 Desktop dan test CI
- `android/`: Aplikasi Android native (Kotlin, Jetpack Compose, Media3, Room v4, DataStore)
- `website/`: Landing page statis untuk `sonora.muaraai.com` (HTML/CSS/JS murni)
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
