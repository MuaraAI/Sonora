# Sonora Design System (`DESIGN.md`)

Visual identity and UI direction for **Sonora**, a lightweight open-source native Android music player by **MuaraAI**.

## 1. Identity & Mood

- **Positioning:** Calm, high-contrast, content-first music player where album artwork provides warmth and the UI stays out of the way. Fast and zero-bloat (no Python, no WebView, no FFmpeg).
- **Accent Discipline:** `#2DC49A` (Muara River Teal) is reserved strictly for active playback actions (Play/Pause, active tab/chip, saved-offline state).
- **Liveliness Dials:**
  - **ENERGY 2** (calm technical clarity, crisp hierarchy)
  - **RHYTHM 3** (varied content densities across Home, Search, Library, Stats)
  - **MOTION 1** (motion answers user gestures only: sheet drag, artwork swipe, row swipe; respects reduced motion)

## 2. Color Palette (WCAG AA Verified)

### Dark Theme (Default)

- `--bg`: `#0F1115` (Deep Charcoal canvas)
- `--surface`: `#171A20` (Elevated panel / cards / mini-player / bottom sheets)
- `--surface-alt`: `#1E232B` (Search bar, active chips, pressed states)
- `--text`: `#F0EEE9` (Warm Bone primary text, **16.30:1** on `--bg`)
- `--muted`: `#A3A8B2` (Secondary text / metadata, **7.92:1** on `--bg`)
- `--accent`: `#2DC49A` (Muara River Teal primary accent, **8.53:1** on `--bg`)
- `--accent-ink`: `#0B0E11` (Icon / text on `--accent`, **8.73:1**)
- `--warn`: `#F59E0B` (Highlight / warning indicator)
- `--border`: `#3B4250` (Hairline structural divider only where needed)

### Light Theme (Optional Settings Toggle)

- `--bg`: `#F5F3EE` (Warm Paper canvas)
- `--surface`: `#FFFFFF` (Elevated panel)
- `--surface-alt`: `#EAE6DD` (Inputs & chip surface)
- `--text`: `#14171D` (Deep Ink primary text, **16.19:1** on `--bg`)
- `--muted`: `#4B5260` (Secondary text, **7.08:1** on `--bg`)
- `--accent`: `#0B6B50` (Deep River Teal primary accent, WCAG AA verified)
- `--accent-ink`: `#FFFFFF` (Icon / text on `--accent`)
- `--warn`: `#A14308` (Darkened warning / highlight indicator for WCAG AA)
- `--border`: `#D2CDC2` (Hairline structural divider)
- `--border-strong`: `#B9B2A3` (Stronger divider / outlined control border)

## 3. Typography (Bundled `.ttf` in `res/font/`)

- **Display & Headings:** `Plus Jakarta Sans` (`-0.02em` tracking, Bold/SemiBold).
- **Body & Controls:** `IBM Plex Sans` (Regular/Medium).
- **Durations, Timestamps & Stats Numbers:** `IBM Plex Mono` (`fontFeatureSettings = "tnum"` tabular numerals so timers never jitter).

## 4. Geometry & Elevation

- **Full circle (`50%`):** Primary Play/Pause button and circular icon actions.
- **Pill (`50%` height):** Search input and filter chips only.
- **Soft square:** `4dp` list thumbnails, `8dp` cards, `12dp` Now Playing hero artwork.
- **Matte tonal elevation:** Separate surfaces via `#0F1115` → `#171A20` → `#1E232B` instead of heavy drop shadows or frosted blur everywhere.

## 5. Shareable Wrapped & Lyric Quote Cards

- Rendered offline on-device to PNG using Dark Theme tokens above:
  - Wrapped Stats Cards: `9:16` Story (`1080×1920`), `4:5` Portrait (`1080×1350`), and `1:1` Square (`1080×1080`), supporting `Top 3` or `Top 5` tracks.
  - Lyric Quote Cards: `4:5` Portrait (`1080×1350`) generated from synced or plain lyrics in `LyricsSheet`.
- Subtle footer watermark: `sonora.muaraai.com` · `github.com/MuaraAI/Sonora`.
