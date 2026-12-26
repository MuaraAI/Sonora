# Sonora Architecture

Sonora separates extraction, platform playback, and UI so v1 Android stays lean and v2 Desktop can reuse the same Mediora native bridge.

```text
Compose UI (Home / Search / Library / Stats / Now Playing / Settings)
        │  StateFlow
ViewModels & Domain Repositories (Room DB + MediaStore + DataStore)
   ├── Playback: Media3 ExoPlayer (MediaSessionService + ListeningSessionTracker)
   ├── Download: WorkManager -> native .m4a / .opus (no FFmpeg)
   ├── Stats: StatsAggregator (timezone-aware ZoneId rollups) + ShareCardRenderer (PNG)
   └── MedioraBridge.kt -> JNI (C shim) -> libmediora.so (compiled via mora --shared --target aarch64-linux-android)
```

## Key Directories

- `native/mediora_bridge/`: Shared Mora (`.mr`) C-ABI wrapper exposing version, multi-result YouTube search, and best audio-only stream extraction as UTF-8 JSON.
- `android/`: Gradle root for Sonora v1 mobile (`com.muaraai.sonora`, `minSdk 26`, `arm64-v8a` primary, `x86_64` emulator).
- `desktop/`: Placeholder for future v2 desktop client.

## Playback Source Priority

1. Offline downloaded file (`filesDir/downloads/<videoId>.<ext>`)
2. Local device file (`MediaStore` content URI)
3. Fresh YouTube stream URL resolved via `MedioraBridge` (refreshed automatically on HTTP 403/410 expiry)
