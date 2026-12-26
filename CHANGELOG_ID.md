# Changelog

Semua perubahan penting pada Sonora dicatat di file ini.

## [0.0.13] - 2026-12-27

### Diperbaiki
- Memposisikan badge QR code offline tepat di tengah atas `sonora.muaraai.com` pada Wrapped Share Card (`9:16`, `4:5`, `1:1`) dan Lyric Quote Card (`4:5`), berbagi titik tengah horizontal yang sama dan aman dari tepi kanan kartu.
- Memperbarui teks dialog **Yang Baru (What's New)** di dalam aplikasi (`EnStrings.whatsNewNotes` / `IdStrings.whatsNewNotes`) agar sesuai rilis terbaru, bukan lagi `v0.0.11`.

## [0.0.12] - 2026-12-27

### Ditambahkan
- Badge QR code offline (`res/drawable-nodpi/qr_sonora.png`, 11 KB, menuju `https://sonora.muaraai.com/`) pada Wrapped Share Card (`9:16`, `4:5`, `1:1`) dan Lyric Quote Card (`4:5`).
- Counter live total unduhan APK dari GitHub Releases di `sonora.muaraai.com` (hanya menghitung asset `*.apk`, mendukung EN/ID).

### Peningkatan
- Tata letak footer Share Card: badge QR + `sonora.muaraai.com` rata kanan di pojok kanan bawah, serta User ID opsional dan timestamp ringkas ISO (`yyyy-MM-dd HH:mm (ZoneId)`) di pojok kiri bawah.
- Sinkronisasi `README*`, `docs/features*`, dan `sonora.muaraai.com` dengan benchmark `v0.0.11` (`~69.8 MB` RAM, `1.75 s` steady-state cold start).

## [0.0.11] - 2026-12-27

### Ditambahkan
- Dialog **Yang Baru (What's New)** 1x saat update versi (`last_seen_version_code` di DataStore, dilewati pada install baru) lengkap dengan tombol **Changelog** menuju `CHANGELOG_ID.md` / `CHANGELOG.md` di GitHub.
- Benchmark asli `RMX2195` `v0.0.10` serta 9 screenshot bersih (status bar ter-crop, ID disensor) di `README*` dan `sonora.muaraai.com`.
- Tombol **Star di GitHub** dengan counter live di `sonora.muaraai.com`.

### Peningkatan
- Seek bar tipis **4dp** ala Spotify (bar buffer + aktif) dengan thumb bulat **12dp** di `NowPlayingSheet`.
- Startup lebih cepat dan RAM lebih hemat: `MedioraBridge.getVersion()` di-load lazy saat buka Settings, I/O startup ditunda `350ms`, dan cache Coil 3 dibatasi (`12%` RAM / `32 MB` disk).

### Diperbaiki
- Render `og-image.png` (`1200x630`) lengkap dengan tag OG/Twitter agar preview link tampil di Threads, WhatsApp, X, dan Discord.

## [0.0.10] - 2026-12-27

### Ditambahkan
- Rebrand logo Sonora ke **S Equalizer** di `assets/logo.svg`, `assets/favicon.svg`, `assets/og-image.svg`, launcher icon Android, icon notifikasi monokrom (`ic_stat_sonora`), dan `ShareCardRenderer`.
- Menambahkan indikator animasi 5-bar `SonoraEqualizerIndicator` berbasis logo di `TrackRow`, `MiniPlayer`, dan state buffering `NowPlayingSheet`.
- Polish `PlaylistDetailScreen` dengan hero cover auto-mosaic 2x2, total durasi, dan header scrollable.
- Menambahkan thumbnail cover lagu rounded (dengan fallback badge angka) di Share Card hasil ekspor.
- Meluncurkan landing page statis di `website/` (`https://sonora.muaraai.com`) lengkap dengan toggle EN/ID, route `/download`, ukuran APK dinamis, dan `vercel.json` ignoreCommand.
- Menambahkan `paths-ignore: ["website/**"]` di workflow CI Android untuk menghemat menit build.

### Diperbaiki
- Mengunci pemutaran playlist (`lockToQueue = true`) agar berhenti rapi di akhir playlist tanpa nyasar ke autoplay radio YouTube.
- Menyederhanakan watermark Share Card menjadi `sonora.muaraai.com`.

## [0.0.9] - 2026-12-26

### Ditambahkan
- Icon kecil notifikasi monokrom putih logo S-wave Sonora (`ic_stat_sonora`) untuk status bar & notifikasi media lewat `DefaultMediaNotificationProvider`.
- Cache persisten avatar channel YouTube (`filesDir/artist_avatars.json`) dengan backfill otomatis di background untuk artis di riwayat lama.
- Preview cover 1:1 langsung di dalam dialog Edit info & cover (`TrackActionSheet`) dengan cache-busting Coil (`?v=<timestamp>`).
- Halaman detail artis (`ArtistDetailScreen`) saat menekan artis di Home: foto profil channel, jumlah lagu, tombol Play/Shuffle, dan gabungan lagu lokal + YouTube.
- `SmartDiscovery` rekomendasi personal on-device (menggabungkan artis yang sering didengar/disukai/dicari dengan pool eksplorasi beragam, filter anti-kompilasi dan lagu > 10 menit) plus tombol Refresh di Home.
- Pill notifikasi singkat EN/ID langsung di dalam `NowPlayingSheet` saat menekan tombol Shuffle, Repeat, Speed, atau Sleep timer.

### Diperbaiki
- Share Card single-source (`YouTube` atau `Local`) sekarang menyembunyikan bar sumber lain agar tampilan lebih rapi.
- Memperbaiki overlap teks pada Share Card `1:1` Square `Top 5` dengan spacing kompak yang terverifikasi (sisa jarak bersih 84px di atas footer).

## [0.0.8] - 2026-12-26

### Ditambahkan
- Progress download langsung beranimasi (`CircularProgressIndicator` + `%`) di `TrackRow`, `NowPlayingSheet`, dan `TrackActionSheet` lengkap dengan aksi batalkan dan snackbar mulai/selesai/gagal (`DownloadRepository.observeAllDownloads` + `LocalActiveDownloads`).
- Mode multi-select tahan lama di Library (`LIST` & `GRID`) dengan aksi massal **Playlist**, **Suka**, dan **Hapus** aman, serta opsi **Hapus dari library** satuan di `TrackActionSheet`.
- **Jumlah putar per lagu**, **thumbnail cover**, dan filter sumber **`All` / `YouTube` / `Local`** di `StatsScreen` dan Share Card.
- 4 motif latar generatif matte yang bisa diacak (`Acoustic Rings`, `Sound Bars`, `Diagonal Contours`, `Dot Matrix`) di `ShareCardRenderer`.
- Mengaktifkan kembali swipe kiri-kanan pindah tab `Home`, `Search`, dan `Library`.
- Menambahkan pilihan zona waktu Malaysia (`Asia/Kuala_Lumpur`) dan Amerika Serikat (`America/New_York`, `America/Chicago`, `America/Los_Angeles`) di Settings.

### Diperbaiki
- Memperbaiki overlap teks lagu ke-5 dengan footer pada Share Card `1:1` Square `Top 5` dengan jarak baris dinamis.
- Memperbaiki overflow dialog preview Share Card `9:16` Story (ditambah scroll vertikal dan `heightIn(max = 340.dp)`).
- Memperbaiki `maybePrefetchNext()` agar mengikuti urutan shuffle/repeat, key berdasarkan `(videoId, quality)`, dan TTL 15 menit.
- Menambahkan custom cache key `MediaItem` (`id|quality`) agar `SimpleCache` tetap hit lintas re-extract signed URL YouTube.
- Mengizinkan URI artwork `file://` privat aplikasi di `PlaybackController.safeArtworkUri` agar cover tampil di notifikasi/lockscreen.
- Memperbaiki replay setelah `STATE_ENDED` agar tetap mencatat riwayat dan statistik dengar.
- Memperbaiki `BackupManager` agar menjaga `hasCustomMetadata` lokal saat merge dan memvalidasi `ListeningEventEntity.source`.
- Mengganti versi `User-Agent` hardcoded di `LyricsRepository` dengan `BuildConfig.VERSION_NAME`.
- Membatasi update progress `DownloadWorker` hanya saat persentase berubah.

## [0.0.7] - 2026-12-26

### Ditambahkan
- Tab `History` di Library untuk melihat lagu yang baru selesai/pernah diputar.
- Cache streaming audio LRU 256 MB (`SimpleCache` + `CacheDataSource`) di `SonoraPlaybackService`.
- Ekstraksi artwork embedded dari folder lokal SAF di `FolderTreeScanner`.
- Fallback pencarian lirik LRCLIB `/api/search` dengan pembersihan tag `(Official Video)`/`[Lyrics]`.
- Pilihan bahasa English / Indonesia (`EN` / `ID`) di Pengaturan.
- Pilihan kualitas audio streaming (`64 kbps`, `128 kbps`, `Best`) yang langsung mengatur pemilihan stream `YouTubeClient`.
- Pelacak estimasi penggunaan kuota data (unduhan + streaming) di Pengaturan lengkap dengan tombol Reset dan toggle tampil/sembunyikan di Share Card.
- Edit info lagu & custom cover 1:1 untuk semua track (lokal, unduhan, maupun YouTube) tersimpan aman di Room v3 tanpa mengubah file audio asli.
- Picker avatar profil 1:1 di Pengaturan (ikut tampil bulat di Share Card).
- User ID unik offline (`SNR-XXXXXXXXXX` Hash ID + Number ID 10 digit) dibuat otomatis saat pertama install, ikut masuk backup terenkripsi `.sonora`, dengan toggle tampil/sembunyikan di Share Card.
- Format Share Card `4:5` dan pilihan jumlah `Top 3` / `Top 5`.
- Lyric Quote Card (tahan baris lirik atau tekan ikon Share di `LyricsSheet`).
- Prefetch lagu berikutnya di background saat progres mencapai 70% agar transisi lebih cepat.
- Cover playlist auto-mosaic 2x2 otomatis dari 4 artwork lagu pertama.
- File checksum `SHA256SUMS.txt` ikut dipublikasikan di setiap rilis APK GitHub Actions.

### Diperbaiki
- Chunk hapus track lokal per 500 ID untuk mencegah crash SQLite batas 999 parameter di API 26-29.
- Membatalkan `resolveJob` lama saat skip cepat, tambah auto-retry saat sinyal putus, dan batasi autoplay YouTube hanya untuk track YouTube.
- Perbaikan kontras Light Mode (`NowPlayingSheet` pakai `getLightMutedColor`, warna `accent` & `warn` dipergelap untuk WCAG AA).
- Matikan bentrok swipe `HorizontalPager` vs `TrackRow`, threshold swipe pakai `dp`, batasi decode bitmap `Palette` ke `64x64`, perbesar tap target ke `44dp`, dan perbaiki wrap font besar.
- Fix audit keamanan: verifikasi signature/package/version APK update, matikan redirect cross-protocol, batasi baca `errorStream` & lirik, dan validasi `source` backup.
- Tab `Local` di Library sekarang langsung menampilkan lagu dari folder SAF yang sudah dipilih user meski izin MediaStore belum diaktifkan.
- Menambahkan header `X-YouTube-Client-Name`/`X-YouTube-Client-Version`, unescape `visitorData`, serta probe `Range: bytes=0-` di `YouTubeClient` agar otomatis melewati client yang mengembalikan HTTP 403 dan mencatat detail error InnerTube di log.

## [0.0.6] - 2026-12-26

### Diperbaiki
- Menjadikan client `VISIONOS 0.1` prioritas pertama di `YouTubeClient` untuk menghilangkan error HTTP 403 `googlevideo.com` saat streaming langsung di ExoPlayer.
- Riwayat putar (history) tidak lagi dicatat sebelum lagu berhasil diputar; lagu baru masuk history setelah minimal 1 detik benar-benar didengarkan.

### Ditambahkan
- Kartu `About` di Settings berisi versi Sonora, versi engine Mediora, link Website & GitHub yang bisa diklik, serta tombol donasi (`saweria.co/MuaraAI` dan `sociabuzz.com/muaraai`).

## [0.0.5] - 2026-12-26

### Ditambahkan
- Action sheet saat tahan lama (long-press) atau tekan ikon `⋮` pada setiap lagu (`Home`, `Search`, `Library`): Save to Liked Songs, Add to playlist, Play next, Add to queue, dan Download offline.
- Ikon heart/like langsung di setiap baris lagu dan tersinkron otomatis di hasil YouTube maupun lokal.

### Diperbaiki
- Perbaikan streaming YouTube langsung (`Could not load audio stream`) dengan menambahkan `visitorData` + `playbackContext` serta client InnerTube terbaru (`ANDROID_VR 1.65.10`, `IOS 20.10.4`, `ANDROID 20.10.38`).
- Kunci orientasi layar ke portrait (`screenOrientation="portrait"`) supaya tidak bug saat HP miring.
- Menambahkan `libraryViewMode`, `autoplayEnabled`, `pinnedPlaylistIds`, dan `searchHistory` ke dalam backup terenkripsi `.sonora`.

## [0.0.4] - 2026-12-26

### Ditambahkan
- Liked Songs (migrasi Room v1 ke v2, tombol heart di Now Playing, MiniPlayer, TrackRow, dan tab `Liked` di Library).
- Toggle Autoplay radio di Settings untuk otomatis antre lagu YouTube serupa saat queue habis.
- Hitung mundur `MM:SS` langsung dan mode `End of song` di Sleep timer.
- Queue tap-to-jump lengkap dengan thumbnail artwork, durasi, dan empty state.
- Bundel font `DESIGN.md` (`Plus Jakarta Sans`, `IBM Plex Sans`, `IBM Plex Mono`) di `res/font/`.
- Komponen `SonoraPrimaryButton`, `SonoraSecondaryButton`, dan `SonoraSegmentedControl`.
- PlaylistDetail dengan tombol Play, Shuffle, Download all, Rename, dan menu hapus dengan Undo.
- Simpan ke Galeri di Stats, rentang tanggal, waktu ekspor, legend dot, dan dialog preview lega.

### Diperbaiki
- Navigasi `BackHandler` Android untuk layar `Stats`, `Settings`, dan `Playlist`.
- Baris duplikat speed dan sleep timer di `NowPlayingSheet`.
- Search history sekarang hanya disimpan saat submit/klik hasil, bukan setiap berhenti mengetik.
- Lirik otomatis ikut refresh saat lagu berganti ketika `LyricsSheet` terbuka.
- Perbaikan indeks `undoLastRemove()`, pembatalan `sleepTimerJob`, dan desktop UA YouTube.
- Peningkatan keamanan di `BackupCrypto` (v2 PBKDF2 210k + GCM AAD + zeroing key), `BackupManager` (batas 25 MB, validasi URI/timezone, FK-safe restore, dedupe playlist), `UpdateChecker` (sanitasi `versionTag` + cek canonical path), `YouTubeClient` (bounded read + `disconnect()` + `buildJsonObject`), `LocalScanFilter` (matching segment), `FolderTreeScanner` (ID SHA-256 + batas 5000 file), dan `DownloadWorker` (`isInsideDirectory`).

## [0.0.3] - 2026-12-26

### Diperbaiki
- Routing HTTPS YouTube Android melalui `YouTubeClient` BoringSSL bawaan untuk memperbaiki crash `libssl.so.1.1` / `exit(1)` pada `libmediora.so`.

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
