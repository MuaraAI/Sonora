# Panduan Fitur (0.0.22)

[English](features.md) | [Bahasa Indonesia](features_ID.md)

## Desktop (Baru di `0.0.22` — Windows · Linux · macOS)

- **Native Rust + `iced 0.14`**: UX 3-panel ala Spotify dengan parity visual Android, tanpa Electron/WebView/Python/FFmpeg, dan `649` crate Apache-2.0/MIT.
- **Parity penuh**: Home (shortcuts, 9 chip genre, Quick Picks, Artists, Discover), Search (browse grid, dedup lokal + YouTube, saran pencarian live), Library (filter, grid/list, bulk select, edit metadata/cover), Playlists (mosaic cover, pin hingga 4, reorder, repeat per lagu, Undo, unduh offline massal), Queue (shuffle history & autoplay), Now Playing sticky (lirik sinkron LRCLIB + `MPLYt_`, kartu `UP NEXT`, header compact `<680px`), EQ 5-band biquad + soft limiter, Stats (timezone, ISO week, split bar YT/Lokal, Top Artists, Share/Lyric Card ber-QR), backup/restore terenkripsi v2, scanner folder lokal, tema Dark/AMOLED/Light, dan bahasa EN/ID.
- **Artwork HD kotak dual-tier**: thumbnail list `256×256` dan artwork hero Now Playing `720×720` (`CatmullRom`, `maxresdefault.jpg` → `sddefault.jpg` → `hqdefault.jpg`, center square crop).
- **Visualizer RMS audio asli**: metering RMS lock-free `AtomicU32` menggerakkan logo animasi 20 FPS, `eq_bars`, dan visualizer 18-bar Now Playing hanya saat lagu diputar (0% CPU idle).
- **Discord Rich Presence (default On)**: IPC lokal pure-Rust (status `Listening`, toggle di Pengaturan → Umum, tidak pernah membocorkan path `file://` lokal).
- **Modal auto-update startup**: cek otomatis 1× saat startup ketika tidak offline mode, menampilkan catatan rilis dengan tombol `Nanti` dan `Unduh` (antre rapi di belakang `What's New`).
- **Installer satu baris**: `install.sh` (Linux/macOS) dan `install.ps1` (Windows PowerShell) dengan verifikasi SHA-256.

## Android (`0.0.22`) — Home, Search, dan Library

- **Navigasi tiga tab dengan swipe kiri-kanan**: `Home` (Continue listening, daftar Artis dengan avatar persisten & `ArtistDetailScreen`, `SmartDiscovery` personalisasi/eksplorasi dengan tombol Refresh, More from history), `Search` (pencarian YouTube + lokal, chip kategori cepat, riwayat pencarian), dan `Library`.
- **Tab Library & multi-select**: `All`, `Liked`, `History`, `Downloads`, `Local`, dan `Playlists`. Tahan lama lagu (list atau grid) untuk masuk mode pilih banyak: tambah massal ke **Playlist**, **Suka**, atau **Hapus** aman (hanya menghapus unduhan offline, riwayat, suka, atau entri DB tanpa menyentuh file audio asli di HP).
- **Progress download langsung**: Indikator `CircularProgressIndicator` beranimasi lengkap dengan persentase di `TrackRow`, `NowPlayingSheet`, dan `TrackActionSheet` (ketuk untuk membatalkan saat mengunduh), serta snackbar status selesai/gagal.
- **Urutan & tampilan**: Urutkan berdasarkan `Recent`, `A-Z`, atau `Artist`, serta pilih mode `LIST` atau `GRID` (tersimpan di DataStore).
- **Playlist**: Buat playlist lokal, sematkan hingga 4 di atas, cover auto-mosaic 2x2 dari 4 artwork unik pertama, mode atur urutan (`↑`/`↓`) tersimpan di Room v4, **ulang per lagu (`1–20×`)** dengan instant replay sebelum lanjut, serta halaman detail dengan Putar (`lockToQueue`), Shuffle, Download all, Rename, `TrackActionSheet` lengkap, dan Undo ke posisi asal.
- **Track action sheet**: Tahan lama atau ketuk `⋮` di baris lagu mana pun untuk Like, tambah ke playlist / buat playlist baru, Play next, Add to queue, **View artist**, **Share**, Download offline / **Hapus unduhan offline**, **Edit info & cover** (non-destruktif via `hasCustomMetadata` + preview custom cover 1:1 dari `SquareImageHelper`), dan konfirmasi hapus aman (hanya tampil untuk lagu yang ada di library).
- **Animasi & skeleton**: Indikator `SonoraEqualizerIndicator` 5-bar beranimasi pada lagu aktif, skeleton pulse tenang (`SonoraSkeletonBox`, `TrackRowSkeleton`), dukungan reduced motion (`ANIMATOR_DURATION_SCALE == 0f`), orientasi terkunci portrait, dan warna latar Now Playing adaptif (`Palette`).

## Pemutaran, Cache, dan Lirik

- **Media3 ExoPlayer `MediaSessionService`** dengan pemutaran latar belakang, ikon notifikasi Sonora monokrom (`ic_stat_sonora`), audio focus, becoming-noisy handling, seek bar tipis `4dp` dengan thumb bulat `12dp`, status hint pill EN/ID di `NowPlayingSheet` (Shuffle/Repeat/Speed/Sleep), dan sleep timer (15m / 30m / 60m / Akhir lagu).
- **Streaming YouTube**: Pencarian lagu YouTube Music `WEB_REMIX` (cover HD `=w800-h800` / `sddefault` / `maxresdefault` dengan fallback otomatis, filter `LIVE`, pembersihan `" - Topic"` / `" and X more"`, fallback HTML) dan related tracks Up-Next untuk autoplay; stream diambil langsung lewat `YouTubeClient.kt` (BoringSSL, rantai fallback `VISIONOS 1.02` -> `IOS` -> `ANDROID` -> `ANDROID_VR` -> `WATCH_HTML` dengan `User-Agent` cocok dan fallback `hlsManifestUrl` via `media3-exoplayer-hls`), `ExtractionCooldown` (429/403), dan per-client health tracking.
- **Saran pencarian live**: Saran YouTube Music `WEB_REMIX` (`music/get_search_suggestions`) dengan debounce di bawah search bar pill.
- **Equalizer audio 5-band**: `android.media.audiofx.Equalizer` native Android yang terpasang ke sesi audio ExoPlayer dengan preset `Flat`, `Bass`, `Vocal`, `Pop`, `Rock`, dan `Custom` tersimpan di DataStore (Settings & Now Playing).
- **Mode Offline & unduh hanya via Wi-Fi**: Toggle di Settings untuk membatasi pemutaran/pencarian/autoplay ke lagu lokal & unduhan serta menahan unduhan WorkManager ke `NetworkType.UNMETERED`.
- **Pilihan kualitas audio**: Pilih `64 kbps` (`LOW`), `128 kbps` (`MEDIUM`), atau `Best` (`HIGH`) di Settings.
- **Cache streaming LRU 256 MB**: `SimpleCache` + `CacheDataSource` di `cacheDir/stream_cache` dengan garis progres buffer di `NowPlayingSheet` dan fallback aman jika gagal inisialisasi. Cache artwork Coil 3 dibatasi `12%` RAM / `64 MB` disk.
- **Prefetch lagu berikutnya**: Menyiapkan stream lagu YouTube berikutnya di background saat progres mencapai 70%.
- **Autoplay radio**: Toggle opsional di Settings untuk otomatis menambahkan lagu YouTube serupa saat antrean habis.
- **Riwayat putar**: Lagu baru masuk `History` setelah minimal 1 detik benar-benar diputar.
- **Panel Queue**: Ubah urutan, ketuk untuk lompat, hapus dengan Undo, atau kosongkan antrean; geser kanan di baris lagu untuk Play next.
- **Lirik & Lyric Quote Card**: Lirik sinkron atau teks biasa dari LRCLIB (dengan fallback `/api/search`, pembersihan tag noise, **cache offline di Room `cached_lyrics`**, dan **fallback lirik resmi YouTube Music `MPLYt_`**). Auto-scroll pintar berhenti saat di-drag manual dengan pill **"Jump to current"**; ketuk baris sinkron untuk lompat ke waktu tersebut; tahan baris lirik atau ketuk Share untuk ekspor Lyric Quote Card `1080×1350` lengkap dengan badge QR offline yang lebih besar & mudah di-scan.

## Audio Lokal dan Download Offline

- **MediaStore + multi-folder SAF**: Pindai audio perangkat via `MediaStore` atau pilih satu/lebih folder khusus lewat Storage Access Framework (`FolderTreeScanner` mengekstrak artwork embedded maks. 2 MB). Lagu dari folder SAF langsung tampil di `Library -> Local` tanpa wajib izin MediaStore luas.
- **Filter pintar**: Atur durasi minimum (default `60s`), ukuran minimum (default `100 KB`), dan folder yang dikecualikan.
- **Download offline tanpa FFmpeg**: Mengunduh stream asli `.m4a`/`.opus`/`.webm` ke `filesDir/downloads/` lewat file sementara `.part`, cek `Content-Range` saat resume, batas 200 MB, dan swap atomik. Hapus semua unduhan kapan saja dari Settings tanpa menyentuh MP3 lokal.

## Profil, Statistik, dan Share Card

- **User ID Offline**: Dibuat otomatis saat pertama install via 128-bit `SecureRandom` + `SHA-256` (Hash ID `SNR-XXXXXXXXXX` + Number ID 10 digit), ikut tersimpan di backup terenkripsi `.sonora`.
- **Avatar Profil 1:1**: Pilih foto avatar di Settings (crop tengah 512px JPEG, batas input 12 MB), tampil bulat di Share Card.
- **Statistik berbasis zona waktu**: Hanya mencatat durasi putar aktif untuk Today, This Week, This Month, dan All Time sesuai `ZoneId` pilihan (`Asia/Jakarta` / WIB, `Asia/Makassar` / WITA, `Asia/Jayapura` / WIT, `Asia/Kuala_Lumpur` / MYT, zona waktu US, `UTC`, dll.), lengkap dengan **jumlah putar per lagu**, **thumbnail cover**, dan filter sumber **All / YouTube / Local**.
- **Wrapped Share Card**: Ekspor PNG offline dalam format `9:16` Story (`1080×1920`), `4:5` Portrait (`1080×1350`), atau `1:1` Square (`1080×1080`), pilihan `Top 3` / `Top 5`, filter satu sumber `All / YouTube / Local`, thumbnail cover lagu membulat, 4 motif latar generatif matte yang bisa diacak (`Acoustic Rings`, `Sound Bars`, `Diagonal Contours`, `Dot Matrix`), dialog preview yang bisa di-scroll, toggle tampil/sembunyikan Data Usage dan User ID, simpan ke galeri (`Pictures/Sonora`), badge QR code offline + `sonora.muaraai.com` (pojok kanan bawah), serta timestamp ISO ringkas (pojok kiri bawah).

## Settings, Backup, Update, dan Bahasa

- **Bahasa & tema**: Pilihan bahasa English (`EN`) / Indonesia (`ID`), serta tema `Dark` (default), **`AMOLED` (`#000000`)**, `Light`, dan `System`.
- **Estimasi penggunaan kuota**: Mencatat estimasi kuota streaming dan unduhan dengan tombol Reset di Settings.
- **Backup & Restore terenkripsi (`.sonora`)**: `BackupCrypto` v2 memakai PBKDF2-HMAC-SHA256 (`210.000` iterasi) + AES-256-GCM dengan header AAD 33-byte dan penghapusan key di memori (kompatibel decrypt v1 lama). Mencakup lagu, playlist, history, event dengar, preferensi, dan User ID.
- **Auto-Update & What's New**: Mengecek `https://api.github.com/repos/MuaraAI/Sonora/releases/latest` saat dibuka atau manual di Settings. Memverifikasi allowlist host HTTPS, `packageName`, `versionCode` lebih tinggi, dan pin sertifikat signing SHA-256 sebelum membuka installer sistem. CI juga merilis `SHA256SUMS.txt`. Pengguna yang upgrade akan melihat dialog **What's New** satu kali (`last_seen_version_code` di DataStore, dilewati pada instalasi baru) lengkap dengan tombol **Changelog** menuju `CHANGELOG.md` / `CHANGELOG_ID.md`.
- **About & Donate**: Menampilkan versi Sonora, versi bridge Mediora (lazy-loaded), link Website/GitHub, serta link Saweria dan SociaBuzz.

## Batasan yang Diketahui (`0.0.22`)

- Di Android, ekstraksi YouTube memakai `YouTubeClient.kt` (InnerTube); `libmediora.so` dipertahankan untuk tampilan versi dan kebijakan URL/header. Di Desktop, ekstraksi YouTube ditulis murni di Rust (`desktop/src/remote/youtube.rs`).
- Discord Rich Presence di Desktop memerlukan aplikasi Discord desktop native (atau Vesktop) yang membuka `discord-ipc-0` / Named Pipe; Discord versi browser/web app tidak membuat socket IPC.
- Build Desktop macOS (`desktop-macos.yml`) berjalan terpisah dan otomatis mengunggah aset ke halaman rilis setelah Linux/Windows selesai.
- YouTube publik tidak menyediakan audio 320 kbps (paling tinggi biasanya Opus ~160 kbps `itag 251` atau AAC ~128 kbps `itag 140`).
- Cover lagu custom, avatar profil, dan artwork embedded SAF (`file://`) bersifat lokal saja dan tidak ikut disalin ke dalam file backup `.sonora` lintas perangkat.
- Artwork embedded SAF di atas 2 MB dilewati dan disimpan di `cacheDir/artworks/`.
- Menghapus semua folder SAF tanpa mengaktifkan izin MediaStore tidak otomatis menghapus entri lokal lama (pengaman agar scan kosong tidak menghapus playlist/history).
- Penghitung kuota data adalah estimasi berdasarkan bitrate dan durasi dengar, belum mengurangi hit dari `SimpleCache`.
- Terjemahan EN/ID saat ini mencakup navigasi utama, tab, dan label inti Settings; beberapa panel sekunder dan share card masih berbahasa Inggris.
