# Changelog

Semua perubahan penting pada Sonora dicatat di file ini.

## [0.0.24] - 2026-12-31

### Ditambahkan
- **CLI Desktop (`sonora ctl`) & Server MCP Lazy (`sonora mcp`)** (`#92`, `#94`, `#96`): kontrol Sonora dari terminal atau AI agent (Antigravity, Claude Code, Cursor) tanpa dependensi crate baru.
  - Unix Domain Socket lokal (`$XDG_RUNTIME_DIR/sonora.sock`, mode `0600`, tanpa port TCP terbuka), **default `Off`** di **Pengaturan → AI & CLI Control (MCP)** (0 thread/RAM saat nonaktif).
  - 13 tool MCP JSON-RPC 2.0 via stdio (`sonora_status`, `sonora_play`, `sonora_pause`, `sonora_toggle`, `sonora_next`, `sonora_previous`, `sonora_seek`, `sonora_set_volume`, `sonora_toggle_like`, `sonora_list_playlists`, `sonora_create_playlist`, `sonora_get_stats`, `sonora_get_lyrics`) — tidak pernah membuka token pairing, password backup, atau aksi hapus permanen.
  - **`--target android`** lewat antrian terautentikasi `sonora-sync` (`poll_android_cmds` / `android_cmd_batch`, HMAC-SHA256 + anti-replay), dengan auto-poll 3 detik ringan saat aktif & paired di Android (0 port terbuka di HP, 0 traffic saat unpaired).
- **Auto-Discovery LAN UDP Tanpa Scan Ulang QR** (`#84`): `sonora-sync` otomatis mencari ulang IP/port Desktop saat berubah di jaringan RFC1918 (`port 54322`, tanpa broadcast rahasia).
- **Persistensi `SyncSnapshot` ke Room Android** (`#91`): tarik sync library dari Desktop kini benar-benar tersimpan ke database Room HP (`withTransaction`), tetap menjaga download, metadata kustom, dan like lokal.
- **Homebrew Tap & CI Performance Budget Gates** (`#85`, `#90`, `#95`): update otomatis `brew install muaraai/tap/sonora` saat rilis, gate ukuran CI (`APK <= 5.0 MB`, binary Desktop `<= 35 MiB`, `.deb <= 15 MiB`), `docs/performance-budget.md`, aturan #9 `AGENTS.md`, dan `scripts/bench.sh`.

### Optimasi & Keamanan
- **Optimasi RAM & CPU** (`#89`): menurunkan `ARTWORK_CACHE_CAP` Desktop `160 → 64`, precompute lirik romanisasi sekali saat dimuat (0 alokasi per-frame), memperketat `MemoryCache` Coil Android `0.12 → 0.08`, dan menambah batas streaming `MAX_CSV_ROWS` (`501`) di kedua platform.
- **Keamanan data at-rest** (`#93`): enkripsi `device_token` di Android memakai Android Keystore (`AES-256-GCM`, migrasi transparan dari plaintext lama) serta membatasi permission `sonora.db`, `-wal`, dan `-shm` ke `0600` di Desktop Unix.

### Dokumentasi & Website
- Memperbarui angka benchmark Android & Desktop ke pengukuran asli `v0.0.23` di `README.md`, `README_ID.md`, `website/index.html`, dan `website/script.js` (`#88`).

## [0.0.22] - 2026-12-30

### Platform Baru — Desktop (Windows · Linux · macOS)
- **Sonora Desktop resmi hadir (`desktop/`, Rust + `iced 0.14`)**: pemutar musik desktop native ringan tanpa Electron, WebView, Python, maupun FFmpeg dengan seluruh dependensi kompatibel Apache-2.0/MIT (`649` crate, 0 GPLv3/AGPL).
- **Ukuran & memori terukur (rilis resmi `v0.0.22` Linux x86_64)**: `.deb` `9.90 MiB` / `.tar.gz` `12.96 MiB` (binary tunggal `30.68 MiB`), cold start **`321 ms`** sampai window muncul, RAM `104.6 MiB` PSS / `114.6 MiB` RSS saat settled idle (`~47.6 MiB` `[anon]`+`[heap]` app; sisanya mapped binary & driver GPU/Vulkan bersama), dan CPU idle `0.33%–0.67%` (`23` threads, `79` FDs).
- **Distribusi & installer satu baris**:
  - **Windows:** `.exe` standalone + `.zip` portabel, serta installer PowerShell (`irm https://sonora.muaraai.com/install.ps1 | iex`) dengan verifikasi SHA-256, user `PATH`, dan shortcut Start Menu; menyembunyikan jendela console pada build release (`windows_subsystem = "windows"`), `CREATE_NO_WINDOW` untuk picker native, dan Named Pipe Discord IPC.
  - **Linux:** `.deb` + `.tar.gz`, serta installer shell (`curl -fsSL https://sonora.muaraai.com/install.sh | sh`) dengan verifikasi SHA-256 dan launcher `.desktop`/ikon; dukungan Wayland serta path socket Discord Flatpak/Snap.
  - **macOS (`arm64`):** `.tar.gz` + installer `install.sh`, dibangun terpisah lewat `.github/workflows/desktop-macos.yml` agar rilis Linux/Windows tidak pernah terhambat runner macOS (aset macOS otomatis terunggah ke halaman rilis).

### Desktop — Ditambahkan & Diperbaiki
- **Parity fitur penuh Android**: UX 3-panel ala Spotify dengan tampilan sejalan Android (Home shortcuts, 9 chip genre, Quick Picks, Artists, Discover; Search browse grid, dedup lokal + YouTube, saran pencarian; Library filter, grid/list, bulk select, edit metadata/cover; Playlists mosaic cover, pin hingga 4, repeat per lagu, Undo, download offline batch; Queue shuffle history & autoplay; Now Playing sticky dengan lirik sinkron LRCLIB + fallback `MPLYt_`; EQ 5-band dengan soft limiter; Stats dengan timezone, ISO week, split bar YT/Lokal, Top Artists & Share/Lyric Card ber-QR; Backup/restore terenkripsi v2; Scanner folder lokal; tema Dark/AMOLED/Light & bahasa EN/ID).
- **Discord Rich Presence (default On)**: IPC lokal pure-Rust tanpa dependensi tambahan (status `Listening`, toggle di Pengaturan → Umum, tidak pernah membocorkan path `file://` lokal).
- **Artwork HD kotak dual-tier & resampling `CatmullRom`**: menghapus query/fragment sebelum cek suffix `i.ytimg.com`, mencoba `maxresdefault.jpg` → `sddefault.jpg` → `hqdefault.jpg`, menambah `center_crop_square_rgba()`, dan memisahkan thumbnail list `256×256` dari artwork hero Now Playing `720×720` (skip placeholder kecil).
- **Visualizer RMS audio asli & animasi 20 FPS mulus**: metering RMS lock-free `AtomicU32` di jalur EQ menggerakkan logo `sin()`, `eq_bars`, dan visualizer 18-bar Now Playing **hanya saat lagu diputar** (0% CPU saat idle).
- **Polesan UX Now Playing**: kartu **UP NEXT** yang bisa diklik (3 lagu berikutnya) di bawah visualizer untuk layar lebar dan header horizontal ringkas (`cover 96px`) untuk jendela sempit (`<680px`).
- **Auto-update check & modal**: cek otomatis 1× tanpa ganggu saat startup ketika tidak offline mode, menampilkan modal **Pembaruan tersedia** (EN/ID) lengkap dengan catatan rilis, `Nanti`, dan `Unduh` (antre rapi di belakang `What's New` dan menyimpan status tutup per sesi).
- **Perbaikan playlist & UI responsif**: tombol `+` di sidebar dan CTA `+ Buat playlist` mengarah ke `OpenNewPlaylist` dengan fokus otomatis ke `sonora-playlist-name-input`, toast eksplisit saat nama kosong/gagal/berhasil, header & input modal picker playlist terkunci di atas daftar chip yang bisa di-scroll, header **Kartu Bagikan** di Stats menumpuk rapi di bawah `460px`, dan `Wrapping::None` pada tombol agar label tidak turun baris.
- **Hardening pemutaran & keamanan**: client utama `VISIONOS` dengan fallback `hls_url` `#EXT-X-MAP`, allowlist ketat HTTPS/video ID, pembatasan artwork `file://` ke folder terkelola, batas ukuran streaming, dan validasi URL eksternal.
- **Optimasi memori & performa**: hapus `O(N²)` clone queue per frame (`QueueSource`), matikan `Tick` 250ms saat idle & guard Discord RPC, LRU artwork cache dengan `spawn_blocking` & `image::Limits`, cache `SvgHandle` ikon, 5 index SQLite + PRAGMA WAL + transaksi batch, `gzip`/`brotli` di `reqwest` + single-flight `visitorData`, render preview `share_card` async dengan `OnceLock<FontRef>` & ring polar cepat, bypass EQ saat Flat, `lto = true` + `panic = "abort"`, dan scan disk boot async.

### Android
- **Perbaikan cover notifikasi & lockscreen (`SonoraApp.kt`, `SonoraPlaybackService.kt`)**: memasang `LetterboxCroppingBitmapLoader` pada `MediaSession` agar artwork notifikasi & lockscreen ikut memotong bar hitam `4:3 → 16:9` YouTube serta pillarbox hitam simetris pada cover Topic `1:1`.
- **Perbaikan bug Search & Home (`MainActivity.kt`, `HomeScreen.kt`, `SonoraStrings.kt`)**: memoize Flow `searchLocal` dengan `remember(searchQuery)`, menjalankan `fetchSearchSuggestions` secara paralel agar saran lambat tidak menahan hasil YouTube, menambahkan `suppressSuggestions` agar klik saran/submit menutup dropdown dengan rapi, menahan `popularTracks` startup, backfill avatar artis & refresh saat `offlineMode` aktif, menjaga tombol refresh/retry `Populer di YouTube` tetap muncul di Beranda walau riwayat sudah terisi, serta menaikkan versi ke `v0.0.22` (`versionCode = 22`).

### Website (`sonora.muaraai.com`)
- **Landing page multi-OS Android + Desktop (EN/ID)**: memperbarui hero, metadata SEO/OG/Twitter, fitur, dan benchmark dengan angka Desktop terukur berdampingan dengan Android, lengkap dengan screenshot bersih Sonora Desktop Home (`desktop_01_home.png`).
- **Deteksi OS pintar & installer cepat**: otomatis mendeteksi `Android`, `Windows`, `Linux`, `macOS`, dan `iPhone`/`iPadOS 13+` pada tombol utama hero (menampilkan kotak salin `install.sh`/`install.ps1` untuk Desktop, menyorot kartu unduhan OS terkait, dan memberi catatan tenang *"iOS belum tersedia"* untuk user iPhone/iPad).
- **Unduhan multi-OS & counter total**: kartu terpisah Android (`.apk`) dan Desktop (`.exe`, `.zip`, `.deb`, `.tar.gz`, `macOS arm64`) dari GitHub Releases dengan validasi URL, fallback aman sebelum aset rilis terbit, dan penghitung total unduhan APK + Desktop.

### CI & Pemeliharaan
- **Hygiene Dependabot (`.github/dependabot.yml`)**: mengabaikan `version-update:semver-major` (termasuk upgrade breaking `0.x -> 0.y` RustCrypto) di `/desktop` dan menggabungkan update `minor`/`patch` yang aman ke dalam 1 PR mingguan `desktop-minor`.
- **Checksum rilis**: mempublikasikan `DESKTOP_SHA256SUMS.txt` (`*.tar.gz *.deb *.zip *.exe`) dan `MACOS_SHA256SUMS.txt` mendampingi `SHA256SUMS.txt` Android.

## [0.0.21] - 2026-12-29

### Diperbaiki
- **Gap/bar hitam pada cover lagu YouTube (`SonoraApp.kt`, `Models.kt`)**: menambahkan `YouTubeLetterboxCropInterceptor` + `YouTubeLetterboxCropTransformation` global di Coil 3 yang mendeteksi bar hitam atas/bawah bawaan thumbnail `4:3` `i.ytimg.com` (`sddefault.jpg` / `hqdefault.jpg`) dan memotongnya ke `16:9` tajam (`640×360`). Menghilangkan gap hitam di `TrackRow`, `MiniPlayer`, `Home`, `Library`, `Queue`, `Stats`, dan fallback `NowPlayingSheet` tanpa menyentuh video asli `4:3`, `maxresdefault.jpg`, maupun cover `1:1`.

## [0.0.20] - 2026-12-29

### Diperbaiki
- **Pemutaran penuh & Mediora `v0.6.4` (`YouTubeClient.kt`, `SonoraPlaybackService.kt`, `PlaybackController.kt`)**: mem-pin `vendor/mediora` ke **`v0.6.4`**, menaikkan `VISIONOS 1.02` (`RealityDevice17,1`, `visionOS 26.5.23O471`, Safari 26.0 UA, `visitorData`) sebagai client utama (`VISIONOS → IOS → ANDROID → ANDROID_VR → WATCH_HTML`), meneruskan `User-Agent` yang cocok lewat `StreamHeaderStore` (termasuk segmen HLS `*.googlevideo.com`), serta menambahkan fallback otomatis ke `hlsManifestUrl` (`hls_url`) menggunakan `androidx.media3:media3-exoplayer-hls` saat stream langsung kena HTTP 403.
- **Cover lagu HD (`Models.kt`, `YouTubeClient.kt`, `NowPlayingSheet.kt`, `SonoraApp.kt`)**: menghentikan downgrade `hqdefault` ke `mqdefault`, meng-upgrade thumbnail YouTube ke `sddefault.jpg` (`640×480`), `=w800-h800-l90-rj`, dan `maxresdefault.jpg` di `NowPlayingSheet` (dengan fallback), menambahkan `pickBestThumbnail()`, serta menaikkan cache disk Coil dari `32 MB` ke `64 MB`.
- **Pesan error pemutaran rapi (`YouTubeClient.kt`, `PlaybackController.kt`)**: mengganti JSON HTTP 400 mentah dengan pesan singkat yang ramah pengguna melalui `friendlyPlaybackError()`.

### Ditambahkan
- **Fallback lirik resmi YouTube Music (`YouTubeClient.kt`, `LyricsRepository.kt`)**: menambahkan pencarian lirik `MPLYt_` saat hasil exact & search LRCLIB kosong, lengkap dengan unit test untuk parser browse ID, unescape JSON, `ytInitialPlayerResponse`, dan allowlist `hlsManifestUrl`.

## [0.0.19] - 2026-12-29

### Diperbaiki
- **Loading putar lagu YouTube lama & loop HTTP 403 (`YouTubeClient.kt`, `PlaybackController.kt`)**: mengurutkan ulang `PLAYER_CLIENTS` menjadi `IOS → ANDROID → ANDROID_VR → VISIONOS` (menghindari `VISIONOS` HTTP 400 & URL `ANDROID_VR` yang diblokir 403), menambahkan cooldown untuk HTTP 400 / `UNPLAYABLE` / `LOGIN_REQUIRED`, menambahkan `reportStreamUrlFailed()` + `excludeClients` agar error 403 di ExoPlayer langsung pindah ke client sehat berikutnya tanpa muter berulang, serta melewati cache prefetch saat recovery. Download offline ikut menjadi jauh lebih cepat.

## [0.0.18] - 2026-12-29

### Diperbaiki
- **Crash cek update (`UpdateChecker.kt`)**: mengizinkan field nullable `name`, `body`, dan `html_url` pada `GitHubRelease` dengan `coerceInputValues = true` (memperbaiki `SerializationException` saat GitHub mengirim `"body": null`), menambahkan keep rule ProGuard, dan mengaktifkan `generate_release_notes: true`.
- **Popup update telat / terlewat (`MainActivity.kt`)**: memisahkan cek update startup dari scan lokal & discovery (jalan setelah 350ms), menambahkan cek ulang otomatis saat `ON_RESUME` (jeda 15 menit), dan menampilkan pesan error asli saat gagal.

### Ditambahkan
- **Template Issue GitHub & tombol feedback (`SettingsScreen.kt`)**: menambahkan form Bug Report & Feature Request di `.github/ISSUE_TEMPLATE/` serta tombol **Lapor bug** (otomatis isi versi Sonora & info HP/Android non-PII) dan **Usulkan fitur** di **Pengaturan → Tentang**.

### Peningkatan
- **UI & Dependensi**: mengganti 2 `AlertDialog` terakhir (`What's New` & `Update`) ke `SonoraDialog`; memperbarui `room` (`2.8.5`), `work` (`2.12.0`), dan `palette` (`1.1.0`).
- **Keamanan & Kecepatan CI**: mem-pin `softprops/action-gh-release` (`v3.1.1`) dan `actions/download-artifact` (`v8.0.2`) ke commit SHA immutable, membatasi `contents: write` hanya di job `publish-release` (#49), memperluas `paths-ignore` untuk docs/assets/templates, dan menahan upgrade toolchain mayor yang belum kompatibel di `.github/dependabot.yml`.

## [0.0.17] - 2026-12-29

### Ditambahkan
- **Equalizer audio 5-band (`AudioEqualizerController.kt`, `EqualizerSheet.kt`)**: `android.media.audiofx.Equalizer` native Android yang terpasang ke `audioSessionId` ExoPlayer di `SonoraPlaybackService` dengan preset `Flat`, `Bass`, `Vocal`, `Pop`, `Rock`, dan `Custom` tersimpan di DataStore (akses dari Pengaturan & Now Playing).
- **Mode Offline & unduh hanya via Wi-Fi**: toggle di Pengaturan untuk membatasi pemutaran/pencarian/autoplay ke lagu lokal & unduhan serta menahan unduhan WorkManager ke `NetworkType.UNMETERED`.
- **Saran pencarian live**: hasil `WEB_REMIX` `music/get_search_suggestions` dengan debounce tampil di bawah search bar pill (`YouTubeClient.fetchSearchSuggestions()`), lengkap dengan unit test untuk logika EQ dan parser JSON saran.
- **Otomasi Dependabot**: menambahkan `.github/dependabot.yml` (Gradle `/android` & GitHub Actions mingguan) serta mengaktifkan security alerts & automated security updates.

### Peningkatan
- **Polesan UI/UX Tahap 2**: menambahkan komponen `SonoraDialog` dan `SonoraTextField` untuk mengganti `AlertDialog` dan form `OutlinedTextField` bawaan di seluruh layar; memasukkan aksi trailing playlist ke dalam area geser `TrackRow`; memecah kartu `General` di Settings menjadi `General` dan `Appearance & playback` dengan baris penyimpanan lebih jelas dan pemisahan tombol `Clear downloads`; merapikan dialog preview `StatsScreen`; membatasi ukuran artwork, lebar tetap slot unduhan, dan overlay `controlHint` di `NowPlayingSheet`; melengkapi string EN/ID.

## [0.0.16] - 2026-12-28

### Peningkatan
- **Tipografi & Token Desain (`SonoraTheme.kt`, `ShareCardRenderer.kt`)**: memperbaiki campuran font weight palsu pada `SonoraBodyFont` dengan menambahkan `SonoraUiFont` (`Plus Jakarta Sans`) untuk tombol/tab/label, mendefinisikan `headlineSmall`, `titleSmall`, `bodyLarge`, dan `labelSmall` (menghilangkan fallback Roboto bawaan), memperkuat kontras border AMOLED (`#2E3540`), serta memakai font TTF asli Sonora pada Share Card & Lyric Quote Card.
- **MiniPlayer & Chrome Navigasi (`MiniPlayer.kt`, `NavigationChrome.kt`)**: merapikan margin MiniPlayer, memindahkan progress bar 2dp ke sisi atas (tidak lagi terpotong sudut bawah), melunakkan border `#6B7588` ke `palette.border`, dan menyeragamkan radius tombol ke `8dp`.
- **Polesan Search, Library, Queue, Lyrics, Now Playing & Stats**: search bar model pill dengan ikon genre & ellipsis, kartu Library `GRID` lebih lega (hapus tombol Like inline yang sempit), `PlaylistMosaicCover` kotak presisi 1:1 dengan celah `1.5dp` & ikon kosong proporsional, baris `QueueSheet` simetris dengan pemisah `·`, drag handle halus di `NowPlayingSheet`, lirik `headlineSmall` dengan ellipsis judul, serta kolom rank lebar tetap & angka hero tebal di `StatsScreen`.
- **Versi Mediora engine (`bridge.mr`)**: memperbarui `mediora_version` dari `0.6.1` ke `0.6.2`.

## [0.0.15] - 2026-12-28

### Diperbaiki
- **QR Share Card & Lyric Quote Card mudah di-scan**: memperbesar badge QR offline dari `82px`/`96–98px` menjadi `136px` (Square) dan `156–164px` (Story/Portrait/Lyric Quote Card), memperlebar quiet zone putih (`max(12f, size * 0.09f)`), mengaktifkan `isFilterBitmap = true`, serta menyesuaikan `footerTop` / `titleWidth` agar teks tidak menabrak badge.
- **Rentang tanggal tunggal di Listening Stats**: `StatsAggregator.formatDateRange()` kini menampilkan satu tanggal (`"28 Dec 2026"`) alih-alih `"28 Dec 2026 - 28 Dec 2026"` pada hari Senin / tanggal 1.
- **Pembersihan nama artis `WEB_REMIX`**: menghapus suffix `" and X more"` pada hasil pencarian dan related tracks YouTube Music.

## [0.0.14] - 2026-12-28

### Ditambahkan
- **Integrasi YouTube Music `WEB_REMIX`** di `YouTubeClient.kt`: pencarian fokus lagu (`music.youtube.com/youtubei/v1/search`), strip suffix `" - Topic"`, filter `LIVE`, cover kotak HD (`=w544-h544-l90-rj`), dan rekomendasi lagu Up-Next (`/next` `RDAMVM`) untuk autoplay yang lebih relevan (dengan fallback transparan ke HTML search).
- **Reorder playlist & repeat count per lagu (`Room v4`, `MIGRATION_3_4`)**: mode atur urutan `↑`/`↓` tersimpan ke `playlist_tracks.position`, picker jumlah ulang per lagu (`1×/2×/3×/5×/10×` atau custom `1–20×`) dengan instant `seekTo(0)` replay dan indikator `Ulang X/Y` di `NowPlayingSheet`.
- **Cache lirik offline di Room (`cached_lyrics`)**: alur lookup `RAM → Room → LRCLIB → Room` dengan batas 512 KB dan pembersihan otomatis entri korup.
- **Tema AMOLED Hitam Pekat** (`ThemeMode.AMOLED`, background `#000000`) dan dukungan **Reduced Motion** (`ANIMATOR_DURATION_SCALE == 0f`) di `SonoraEqualizer` dan `SonoraSkeleton`.
- **Pengaman crash & downgrade DB**: `UncaughtExceptionHandler` ter-redaksi di `SonoraApp.attachBaseContext()` (`files/crashes/`) dan guard `PRAGMA user_version` di `SonoraDatabase.kt` (memindahkan `-wal`/`-shm` bersama backup).
- Akses penuh `TrackActionSheet` di dalam playlist (ditambah **View artist**, **Share**, **Remove offline download**, dan konfirmasi hapus tunggal), tombol **Retry** di Search/Home/Artist/Lyrics, pill **"Jump to current"** di `LyricsSheet`, dialog konfirmasi **Clear** di `QueueSheet`, serta terjemahan EN/ID `PlaylistDetailScreen` + singular `"1 track"`.

### Diperbaiki
- **Keamanan data & unduhan**: `DownloadRepository.enqueue()` menjaga metadata kustom/like/`addedAt` serta memakai `ExistingWorkPolicy.KEEP` agar file `.part` aktif tidak terhapus; `DownloadWorker` memvalidasi `downloaded == totalExpected`, `.part.meta` (`quality|totalExpected|etag`), dan retry otomatis untuk error HTTP 429/5xx/IO sementara; membatalkan job aktif sebelum `deleteDownload()` / `clearAllDownloads()` / bulk delete.
- **Ketahanan streaming YouTube**: rethrow `CancellationException` di luar `runCatching`, `ExtractionCooldown` (30s → 60s untuk 429/blokir 403), health tracking client atomik (`clientFailCounts.compute`), `hl`/`gl` mengikuti locale perangkat, parsing `expire=` (dikoreksi header HTTP `Date`), dan menghapus extra probe `bytes=0-0`.
- **Keandalan playback & antrean**: perbaiki ghost sheet `showNowPlaying`/`showLyrics`/`showQueue` setelah Clear queue, sinkronkan status unduhan ke `NowPlayingSheet` aktif, guard `resolveGen` untuk `isResolving`, intent `playWhenResolved` + reset saat auto-advance/auto-skip, stop segera saat menghapus lagu aktif, `flushSession()` sebelum instant replay, watchdog stall 12s termasuk `STATE_BUFFERING`, fallback streaming saat file offline korup, restore `playbackSpeed` saat reconnect, `startIndex` untuk `videoId` duplikat, detached `flushSession()` di `release()`, serta simpan `repeatCount` saat `undoLastRemove()`.
- **Library, Search, Home, Stats & Share Card**: `observeLocal()` urut `addedAt DESC`, `History` diperluas dari 15 ke 150, `searchLocal()` skip query kosong / escape `%`/`_`/`\` / bebas duplikat YouTube non-offline, bersihkan ghost ID playlist ter-pin + notifikasi pin ke-5 + tombol Pin/Like/`MoreVert` di `GRID`, dialog bulk-delete kontekstual, isolasi gestur `HorizontalPager` + `BackHandler`, `streakDays` ikut `sourceFilter` + format `"<1m"`, `ShareCardRenderer` dinamis `"Top N tracks"` / empty state / tinggi garis kutipan dinamis + tombol Save/Share nonaktif saat render, validasi panjang passphrase `trim()` di `BackupCrypto`, dan pesan error `UpdateChecker` terpisah (offline/rate-limit/404).
- **Hardening Security & Code Review**: pergeseran posisi atomik `addTrackAt()` saat Undo, validasi ID 11 karakter di `onShareLink`, regex redaksi crash log lebih ketat, dan pembacaan queue segar di `onSetTrackRepeat`.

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
