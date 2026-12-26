# Features Guide (0.0.1)

[English](features.md) | [Bahasa Indonesia](features_ID.md)

## Unified playback (local, offline, YouTube)

- Local audio is indexed through Android `MediaStore` when audio permission is granted.
- You can also pick one or more custom folders under Settings, Local music folders (Storage Access Framework). Selected folders persist across restarts.
- YouTube tracks are searched and resolved through `libmediora.so`. Signed stream URLs are resolved fresh before playback and retried once on HTTP expiration errors.

## Offline downloads without FFmpeg

- Tap the download icon on any YouTube track in Search or Now Playing.
- Sonora downloads the native audio stream (`.m4a` `itag 140` preferred, `.opus` fallback) into app-private storage (`filesDir/downloads/`).
- Files stream to a `.part` temporary file first, verify `Content-Range` on resume, enforce a 200 MB cap, and swap into place once complete.
- Remove all downloaded YouTube files anytime from Settings, Clear downloads (your local MP3 files are never touched).

## Playlists, queue, and lyrics

- Create local playlists in Library, pin up to 4 at the top, open a playlist to play all or remove tracks, and add tracks directly from Now Playing.
- Swipe right on any track row to insert it as Play next without wiping your existing queue.
- Open the queue sheet from Now Playing to reorder tracks, remove single items, or clear the queue.
- Tap the lyrics icon in Now Playing to fetch synced or plain lyrics from LRCLIB. Tap any synced lyric line to seek to that timestamp.

## Listening stats and Wrapped share cards

- Sonora records active playback duration only (pauses and sub-second skips are ignored).
- Rollups for Today, This Week, This Month, and All Time follow the timezone selected in Settings (`Asia/Jakarta` / WIB, `Asia/Makassar` / WITA, `Asia/Jayapura` / WIT, `UTC`, and others).
- Export offline PNG share cards in Story (`1080×1920`) or Square (`1080×1080`) formats via the Android share sheet. Every card carries a small watermark: `sonora.muaraai.com · github.com/MuaraAI/Sonora`.

## GitHub Releases updates

- On startup, Sonora checks `https://api.github.com/repos/MuaraAI/Sonora/releases/latest`.
- If a newer semver tag exists, a prompt lets you dismiss that release or download the matching ABI APK directly from GitHub and launch the system installer.
- You can also run a manual check from Settings, Check updates.
