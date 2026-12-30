# Dokumentasi Sonora

[English](README.md) | [Bahasa Indonesia](README_ID.md)

Dokumentasi Sonora `0.0.24`, pemutar musik native **Android & Desktop (Windows, Linux, macOS)** buatan MuaraAI bersama Mediora.

- [Arsitektur](architecture.md): Pembagian layer Android & Desktop, diagram Mermaid, skema Room v4 / SQLite, cache streaming, keamanan, dan invariant kontributor.
- [Cara build dari source](building_ID.md): Build Desktop (Rust + `iced`), kebutuhan toolchain Android, cross-compile opsional `libmediora.so`, build Gradle, install lewat `adb`, dan verifikasi checksum.
- [Keamanan & Privasi](security_ID.md): Enkripsi terverifikasi, LAN sync, isolasi IPC, guard URL/arsip, dan non-goals jujur.
- [Performance Budget](performance-budget.md): Gate ukuran CI, target RAM/startup, dan aturan wajib `./scripts/bench.sh` sebelum rilis.
- [Panduan fitur](features_ID.md): Referensi fitur (Desktop & Android) dan batasan yang diketahui.
- [Design System](../DESIGN.md): Token warna (Dark & Light), tipografi, geometri, dan spesifikasi kartu share.
- [Panduan Engineering](../AGENTS.md): Aturan repo, checklist wajib, dan praktik keamanan.
