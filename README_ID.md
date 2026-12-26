[English](README.md) | [Bahasa Indonesia](README_ID.md)

<p align="left">
  <img src="assets/logo.svg" alt="Sonora logo" width="212" />
</p>

# Sonora

**Music player Android native yang ringan dan open-source, ditenagai oleh [Mediora](https://github.com/MuaraAI/mediora) (`MuaraAI`).**

Putar musik online dari YouTube, download ke offline sebagai `.m4a`/`.opus` native (tanpa FFmpeg), dan putar file MP3/audio lokal di HP dalam satu UX bersih ala Spotify — lengkap dengan statistik mendengarkan (timezone configurable, misal WIB Jakarta) dan kartu Wrapped siap share.

- **Lisensi**: Apache-2.0
- **Status**: v1 (Android Mobile) sedang dikembangkan · v2 Desktop direncanakan
- **Engine**: Mediora (`v0.6.1`) di-compile via target Android NDK `mora 0.6.5` (`libmediora.so` lewat JNI)

## Fitur Utama

- **Super ringan**: Tanpa runtime Python, tanpa WebView scraper, tanpa FFmpeg.
- **Library terpadu**: File audio lokal (`MediaStore`), streaming YouTube, dan hasil download offline di satu tempat.
- **UX tenang ala Spotify**: 3 tab bawah (`Home`, `Search`, `Library`), Mini-Player sticky, gestur swipe, Queue 1-tap, toggle Grid/List, dan pin playlist.
- **Stats & Share Card Wrapped**: Rekap durasi mendengarkan sesuai timezone pilihan (`Asia/Jakarta` / WIB, WITA, WIT, UTC, atau `ZoneId` lain) + export kartu PNG offline ber-watermark `sonora.muaraai.com` / `github.com/MuaraAI/Sonora`.

## Struktur Repo

- `native/mediora_bridge/` — Bridge Mora (`.mr`) C-ABI yang dipakai bersama Android v1 & Desktop v2
- `android/` — Aplikasi Android native (Kotlin, Jetpack Compose, Media3, Room, DataStore)
- `desktop/` — Placeholder untuk v2 Desktop
- `assets/` — Aset brand SVG
- `docs/` — Panduan arsitektur & kontributor

## Dokumentasi

- [Design System (`DESIGN.md`)](DESIGN.md)
- [Arsitektur (`docs/architecture.md`)](docs/architecture.md)
- [Panduan Engineering (`AGENTS.md`)](AGENTS.md)
- [Changelog (`CHANGELOG_ID.md`)](CHANGELOG_ID.md)

## Lisensi

Berlisensi **Apache License 2.0** (lihat [LICENSE](LICENSE) dan [NOTICE](NOTICE)).
