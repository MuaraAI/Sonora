# Dokumentasi Sonora

[English](README.md) | [Bahasa Indonesia](README_ID.md)

Dokumentasi Sonora `0.0.22`, pemutar musik native **Android & Desktop (Windows, Linux, macOS)** buatan MuaraAI bersama Mediora.

- [Arsitektur](architecture.md): Pembagian layer Android & Desktop, diagram Mermaid, skema Room v4 / SQLite, cache streaming, keamanan, dan invariant kontributor.
- [Cara build dari source](building_ID.md): Build Desktop (Rust + `iced`), kebutuhan toolchain Android, cross-compile opsional `libmediora.so`, build Gradle, install lewat `adb`, dan verifikasi checksum.
- [Panduan fitur](features_ID.md): Referensi lengkap fitur `0.0.22` (Desktop & Android) dan batasan yang diketahui.
- [Design System](../DESIGN.md): Token warna (Dark & Light), tipografi, geometri, dan spesifikasi kartu share.
- [Panduan Engineering](../AGENTS.md): Aturan repo, checklist wajib, dan praktik keamanan.
