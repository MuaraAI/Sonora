# Panduan Fitur (`0.0.24`)

[English](features.md) | [Bahasa Indonesia](features_ID.md)

Matriks fitur lengkap dan batasan jujur untuk **Sonora `v0.0.24`** (Apache-2.0) di **Android** (Kotlin + Jetpack Compose + Media3 + Room v4) dan **Desktop** (Rust murni + `iced 0.14` + `rodio`/`symphonia` + SQLite bundled).

---

## Matriks Fitur (Android vs Desktop)

| Kategori | Fitur | Android | Desktop |
| --- | --- | :---: | :---: |
| **Pemutaran** | Media3 ExoPlayer (`Android`) / `rodio` + `symphonia` (`Desktop`) | Ya | Ya |
| | Streaming YouTube lewat rantai fallback InnerTube + HLS | Ya | Ya |
| | Download offline asli (`.m4a`/`.opus`, tanpa FFmpeg, swap atomik `.part`) | Ya | Ya |
| | Cache streaming LRU 256 MB + prefetch 70% + pilihan kualitas (`64`/`128`/`Best`) | Ya | Ya |
| | Riwayat shuffle, radio autoplay, sleep timer, watchdog stall | Ya | Ya |
| **Pencarian & Discovery** | Saran live + deduplikasi lokal/YouTube | Ya | Ya |
| | Pencarian paralel `WEB_REMIX` + HTML YouTube dengan ranking Unicode | — | Ya |
| | Smart Discovery & halaman detail Artis | Ya | Ya |
| **Library & Playlist** | `MediaStore` + folder SAF (Android) / Scanner folder lokal (Desktop) | Ya | Ya |
| | Filter, urutkan, grid/list, bulk multi-select, edit metadata & cover | Ya | Ya |
| | Playlist: auto-mosaic 2×2, pin 4, reorder, repeat per lagu (`1–20×`), Undo | Ya | Ya |
| | Sidebar resizable (`180–360px`) & menu klik kanan | — | Ya |
| **Lirik & Romanisasi** | Lirik sinkron LRCLIB + fallback YouTube `MPLYt_` + cache offline | Ya | Ya |
| | **Romanisasi KR/JP offline** (tombol `Rom`: Hangul Revised + Hiragana/Katakana Hepburn) | Ya | Ya *(precomputed saat load)* |
| **Migrator Playlist** | **Impor tanpa login**: URL playlist YouTube Music publik, Metrolist/InnerTune `.backup`/`.zip`/`.db`, Spotify/Exportify `.csv`, `.m3u`/`.m3u8` | Ya *(batas CSV 501 baris)* | Ya *(batas CSV 501 baris, SQLite `query_only`)* |
| **LAN Sync (`sonora-sync`)** | Pairing LAN RFC1918 terenkripsi (`AES-256-GCM` + `HMAC-SHA256`, `±30s`, anti-replay) | Ya *(QR Play Services, tanpa izin `CAMERA`)* | Ya *(port `54321`, UX paired tenang, default Off)* |
| | **Auto-discovery UDP tanpa scan ulang QR** (`port 54322`, tanpa broadcast rahasia) | Ya | Ya |
| | **Persistensi `SyncSnapshot` ke Room** (`withTransaction`, unduhan lokal tetap aman) | Ya | Host |
| **CLI & Kontrol MCP** | CLI `sonora ctl` & server MCP stdio lazy `sonora mcp` (13 tool JSON-RPC 2.0, socket `0600`, default Off) | Terima via poll foreground 3 detik | Ya *(Linux/macOS)* |
| | `--target android` penerusan perintah playback lewat `sonora-sync` | Target | Controller |
| **Statistik & Share Card** | Statistik dengar berbasis zona waktu (`ZoneId`), streak, split YT/Lokal, Top Artis | Ya | Ya |
| | Kartu Wrapped PNG offline (`9:16`, `4:5`, `1:1`) & Lyric Quote Card ber-QR offline | Ya | Ya |
| **Audio & EQ** | Equalizer 5-band + soft limiter / preset | Ya *(`audiofx` native)* | Ya *(biquad + visualizer RMS)* |
| **UX & Tema** | Tema Dark / AMOLED / Light, bahasa EN/ID, auto crop letterbox/pillarbox artwork | Ya *(+ tema Sistem)* | Ya *(3-panel + compact `<680px`)* |
| **Backup & Update** | Backup terenkripsi `.sonora` v2 (`PBKDF2 210k` + `AES-256-GCM AAD`) | Ya | Ya |
| | Cek update rilis GitHub (Android: verifikasi cert SHA-256 + install; Desktop: modal + link) | Ya | Ya |
| **Integrasi** | Discord Rich Presence IPC lokal (`Listening`, tidak membocorkan `file://`) | — | Ya *(default On, opt-out)* |
| | Homebrew Tap (`brew install muaraai/tap/sonora`) | — | macOS `arm64` |

---

## Performa & Ukuran (`v0.0.24`)

Lihat [performance-budget.md](performance-budget.md) untuk gate CI dan aturan `./scripts/bench.sh`:
- **Android (`RMX2195`, `arm64-v8a`)**: APK **`4.10 MB`** (`<= 5.0 MB` CI gate), **`89.1 MiB`** PSS (`t=15s`), **`921 ms`** cold start steady-state, cache memori Coil dibatasi `8%` (`0.08`).
- **Desktop (`linux-x86_64`, Wayland/Hyprland)**: binary **`31.13 MiB`** (`<= 35 MiB` CI gate), `.deb` **`10.05 MiB`** (`<= 15 MiB` CI gate), **`96.8 MiB`** PSS (`58.8 MiB` `Pss_Anon`), **`420 ms`** cold start steady-state, **`0.33%`** CPU idle, `ARTWORK_CACHE_CAP = 64`.

---

## Batasan yang Diketahui (Jujur)

- **Belum ada transfer file audio via `sonora-sync`**: sinkronisasi saat ini memindahkan metadata (lagu disukai & ID track playlist) serta perintah playback.
- **IPC Desktop (`sonora ctl` / `sonora mcp`) baru Unix-only**: mendukung Linux & macOS; Named Pipe Windows belum diimplementasikan.
- **Polling `--target android` hanya saat foreground**: `MainActivity` mem-poll Desktop tiap `3 detik` selama app aktif (tanpa wake lock background maupun port terbuka di HP).
- **Romanisasi hanya mencakup Hangul & Hiragana/Katakana**: kamus Kanji-ke-Romaji sengaja tidak disertakan agar tetap ringan tanpa dependensi tambahan.
- **LAN Sync khusus RFC1918**: IP publik/WAN dan hostname ditolak demi keamanan; Android mewajibkan IP numerik privat.
- **Batasan upstream YouTube**: kualitas 320 kbps tidak tersedia; ekstraksi bergantung pada endpoint publik (dimitigasi dengan fallback chain & cooldown).
- **Backup tidak menyertakan file media `file://`**: avatar/cover lokal `file://` dan artwork SAF tidak ditanam di arsip `.sonora`.
- **Discord RPC khusus Desktop** dan membutuhkan client Discord/Vesktop lokal yang membuka `discord-ipc-*`.
