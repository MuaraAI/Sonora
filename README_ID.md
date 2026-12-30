[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

Sonora adalah pemutar musik open-source **Android & Desktop (Windows, Linux, macOS)** buatan MuaraAI bersama [Mediora](https://github.com/MuaraAI/mediora). Lagu YouTube bisa diputar langsung, disimpan offline dalam format asli `.m4a` atau `.opus` tanpa FFmpeg, dan digabung dengan file MP3 maupun audio lokal lain di satu library.

Versi saat ini adalah `0.0.24` dengan lisensi Apache-2.0. **Desktop (`desktop/`)** ditulis murni dengan **Rust + `iced 0.14`** (`649` crate, 0 GPLv3/AGPL, tanpa Electron/WebView/Python/FFmpeg). Di **Android (`android/`)**, pencarian dan ekstraksi YouTube saat runtime berjalan lewat `YouTubeClient.kt` (YouTube Music `WEB_REMIX` + BoringSSL `VISIONOS 1.02` / InnerTube / `WATCH_HTML` dengan fallback HLS), sementara `native/mediora_bridge/` (`libmediora.so`, Mediora `v0.6.4`) dipertahankan untuk info versi dan kebijakan URL/header.

## Tangkapan Layar

### Desktop (Linux, v0.0.22)

<p align="left">
  <img src="assets/screenshots/desktop_01_home.webp" alt="Layar Beranda Sonora Desktop" width="430" />
  <img src="assets/screenshots/desktop_02_now_playing.webp" alt="Layar Now Playing Sonora Desktop" width="430" />
</p>
<p align="left">
  <img src="assets/screenshots/desktop_04_library.webp" alt="Pustaka & Antrean Sonora Desktop" width="430" />
  <img src="assets/screenshots/desktop_05_stats.webp" alt="Statistik & Antrean Sonora Desktop" width="430" />
</p>

### Android (v0.0.22)

<p align="left">
  <img src="assets/screenshots/01_home.webp" alt="Layar Home" width="160" />
  <img src="assets/screenshots/02_now_playing.webp" alt="Layar Now Playing" width="160" />
  <img src="assets/screenshots/04_lyrics_view.webp" alt="Lirik sinkron" width="160" />
  <img src="assets/screenshots/11_equalizer.webp" alt="Equalizer 5-Band" width="160" />
  <img src="assets/screenshots/09_share_card.webp" alt="Preview Share Card" width="160" />
</p>

## Kenapa Sonora?

| Aspek | Sonora (`v0.0.24`) | Player Electron / WebView Umumnya | App Streaming Closed-Source Umumnya |
|---|---|---|---|
| **Stack & ukuran** | Native Rust + `iced 0.14` (`31.13 MiB`) / Kotlin + Media3 (`4.10 MB` APK); tanpa FFmpeg/Python | Bundling Chromium + Node.js runtime | Bundle tertutup / hybrid proprietary |
| **Login & privasi** | Tanpa login, tanpa cloud, tanpa SDK telemetry; open-source Apache-2.0 | Bervariasi; permukaan serangan WebView lebih besar | Wajib akun & telemetry tertutup |
| **LAN Sync & AI/CLI** | Sync LAN RFC1918 terenkripsi (`AES-256-GCM`) + CLI & MCP `0600` (default `Off`) | Biasanya lewat cloud / plugin pihak ketiga | Berbasis cloud & API tertutup |
| **Disiplin performa** | Gate ukuran keras di CI (`<= 5 MB` APK, `<= 35 MiB` binary) + `./scripts/bench.sh` | Jarang ada gate ukuran di CI publik | Tidak ada benchmark publik yang bisa diulang |
| **Tradeoff (jujur)** | Rilis awal; bergantung pada endpoint publik YouTube (dimitigasi fallback chain) | Ekosistem plugin browser yang matang | SLA katalog berlisensi resmi |

Lihat matriks lengkap di [docs/features_ID.md](docs/features_ID.md), [docs/security_ID.md](docs/security_ID.md), dan [docs/performance-budget.md](docs/performance-budget.md).

## Benchmark

### Desktop (Linux x86_64 rilis resmi `v0.0.24`, Wayland / Hyprland)

| Metrik | Hasil |
|---|---|
| Paket (`.deb` / `.tar.gz`) | **10.05 MiB** / **13.13 MiB** (`25.01 MiB` Windows `.exe` / `11.41 MiB` `.zip` / `10.12 MiB` macOS `arm64`) |
| Ukuran binary tunggal | **31.13 MiB** (`32,643,712 bytes`, stripped, fat LTO) |
| Cold startup (steady-state) | **420 ms** (`0.42 detik`; launch pertama `1.52 detik`) |
| Penggunaan RAM (settled idle, `t=12s–15s`) | **96.8 MiB PSS** / **120.3 MiB RSS** (`58.8 MiB` `Pss_Anon` app; sisanya mapped binary & driver GPU/Vulkan bersama) |
| CPU idle (settled) | **0.33%** (1 core = 100%, `23` threads) |
| Dependensi | **649 crate** (kompatibel Apache-2.0/MIT, 0 GPLv3/AGPL) |

### Android (`v0.0.24` di `RMX2195`)

Diukur langsung di Realme `RMX2195` (HP Android entry-level) lewat `adb`:

| Metrik | Hasil |
|---|---|
| Ukuran APK (`arm64-v8a`) | **4.10 MB** (`4,095,348 bytes` / `3.91 MiB`) |
| Penggunaan RAM (`TOTAL PSS`, `t=15s`) | **89.1 MiB** (`91,204 KB` PSS; turun dari `97.2 MiB` pasca launch di `v0.0.23`) |
| Cold startup (`am start -W`, steady-state) | **921 ms** median (`831`–`1,052 ms`; launch pertama setelah update `1.60 detik`) |
| Crash (`FATAL` / `AndroidRuntime`) | **0** |

## Fitur Utama (0.0.24)

- **CLI Desktop (`sonora ctl`) & Server MCP Lazy (`sonora mcp`)**: kontrol pemutaran, playlist, lirik, dan statistik dari terminal atau AI agent (Antigravity, Claude Code, Cursor) lewat Unix socket lokal `0600` — **default `Off`**, 0 crate baru, 13 tool stdio JSON-RPC 2.0, plus **`--target android`** lewat `sonora-sync`.
- **`sonora-sync` Sinkronisasi LAN Terenkripsi & Auto-Discovery**: pairing tanpa cloud di LAN RFC1918 (`AES-256-GCM` + `HMAC-SHA256`), scanner QR di Android (tanpa izin `CAMERA`), auto-discovery UDP (`port 54322`), simpan otomatis `SyncSnapshot` ke Room, dan enkripsi token via Android Keystore.
- **Migrator Playlist Universal & Romanisasi Lirik KR/JP Offline**: impor URL playlist YouTube Music publik, arsip Metrolist/InnerTune/OuterTune `.backup`/`.zip`/`.db`, Spotify/Exportify `.csv`, serta `.m3u`/`.m3u8` tanpa login; tombol **`Rom`** dua baris untuk lirik Korea (Hangul) dan Jepang (Kana).
- **Performance Budget Gates**: gate ukuran otomatis di CI (`APK <= 5.0 MB`, binary Desktop `<= 35 MiB`, `.deb <= 15 MiB`), [performance-budget.md](docs/performance-budget.md), `./scripts/bench.sh` wajib sebelum rilis, cache artwork/Coil lebih hemat RAM, dan permission DB Desktop `0600`.

### Fitur Inti Lintas Platform (0.0.22+)

- **Platform Baru — Desktop (Windows · Linux · macOS)**: UX 3-panel ala Spotify dengan parity penuh Android, murni Rust + `iced 0.14`, artwork HD kotak dual-tier (`256×256` list / `720×720` hero, `CatmullRom`), metering RMS audio lock-free untuk logo animasi 20 FPS & visualizer 18-bar Now Playing (0% CPU idle), kartu `UP NEXT`, header compact Now Playing (`<680px`), Discord Rich Presence IPC lokal (default On, bisa di-toggle di Pengaturan), auto-update check & modal startup, serta installer 1-baris lintas OS ber-SHA-256.
- Pemutaran terpadu dari `MediaStore`, banyak folder SAF / folder lokal Desktop (dengan filter durasi/ukuran/pengecualian dan ekstraksi artwork embedded), unduhan offline, dan streaming YouTube Music `WEB_REMIX` (pencarian lagu, cover kotak HD, dan autoplay Up-Next).
- Cache streaming LRU 256 MB, prefetch lagu berikutnya di progres 70%, pilihan kualitas audio (`64 kbps` / `128 kbps` / `Best`), autoplay radio, sleep timer, watchdog stall playback, `ExtractionCooldown` (429/403), dan pelacak estimasi kuota data.
- Playlist dengan atur urutan (`↑`/`↓`), ulang per lagu (`1–20×`), sematkan hingga 4, cover auto-mosaic 2x2, multi-select / aksi massal, `TrackActionSheet` (View artist, Share, Edit info & cover, hapus unduhan), dan Undo ke posisi asal.
- Lirik sinkron dan teks biasa dari LRCLIB + fallback `MPLYt_` YouTube dengan **cache offline**, auto-scroll pintar (pill **"Jump to current"**), serta Lyric Quote Card.
- Statistik durasi dengar berbasis zona waktu (`ZoneId`, mis. `Asia/Jakarta` / WIB) lengkap dengan streak sesuai filter sumber, jumlah putar, thumbnail cover, filter `All`/`YouTube`/`Local`, avatar profil 1:1, User ID offline unik (`SNR-...`), dan kartu share Wrapped PNG offline (`9:16`, `4:5`, `1:1`, Top 3 atau Top 5, 4 motif latar generatif matte, badge QR offline).
- **Equalizer 5-band** (Android native `Equalizer` / biquad EQ Rust + soft limiter di Desktop), backup & restore terenkripsi `.sonora` (`BackupCrypto` v2: PBKDF2 210k + AES-256-GCM AAD), tema **Dark / AMOLED / Light**, bahasa EN/ID, perbaikan crop notifikasi/lockscreen Android, dan rilis GitHub ber-checksum SHA-256.

## Unduh

### Installer Desktop 1-Baris (v0.0.22+)

```bash
# macOS (arm64) — Homebrew
brew install muaraai/tap/sonora
```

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

### Desktop (Rust + `iced 0.14`)

```bash
cd desktop
cargo test --locked
cargo build --release --locked
```

### Android (Kotlin + Jetpack Compose)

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

Lihat [docs/building_ID.md](docs/building_ID.md) untuk daftar toolchain (Rust toolchain, JDK 17, Android SDK 35, NDK 27.2, CMake 3.22.1) dan variabel environment signing rilis.

## Struktur repo

- `desktop/`: Aplikasi Desktop native (Rust, `iced 0.14`, `rodio`, `rusqlite`, Discord RPC IPC)
- `android/`: Aplikasi Android native (Kotlin, Jetpack Compose, Media3, Room v4, DataStore)
- `native/mediora_bridge/`: Bridge Mora (`.mr`) C-ABI untuk info versi, kebijakan URL/header, dan test CI
- `website/`: Landing page statis untuk `sonora.muaraai.com` (multi-OS + smart OS detect, HTML/CSS/JS murni)
- `install.sh` / `install.ps1`: Installer 1-baris Desktop lintas OS dengan verifikasi SHA-256
- `assets/`: Aset brand SVG & screenshot Android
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
