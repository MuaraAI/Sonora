# AGENTS.md — Sonora Engineering Guide

1. **Architecture**: Multi-platform-ready repo — `native/mediora_bridge/` (shared Mora C-ABI bridge), `android/` (v1 mobile: Kotlin + Jetpack Compose + Media3 + Room), `desktop/` (v2 placeholder).
2. **Design System**: Follow `DESIGN.md` tokens (`#0F1115`, `#171A20`, `#1E232B`, `#F0EEE9`, `#A3A8B2`, `#2DC49A`). Zero stock purple Material 3 defaults, zero decorative glow, zero FFmpeg/Python/WebView bloat.
3. **Mediora Bridge (`.mr`)**: Keep `native/mediora_bridge/bridge.mr` 100% compatible with `mora build --shared --target aarch64-linux-android` (no semicolons, use `{ }` blocks, avoid `try/catch`).
4. **Listening Stats**: Always aggregate listening durations using the user's configured `ZoneId` (e.g. `Asia/Jakarta` / WIB), never hardcoded UTC.
5. **Internal docs**: Keep `docs/superpowers/` gitignored; never commit internal specs or plans.
6. **License**: Apache-2.0 (`LICENSE`, `NOTICE`).
