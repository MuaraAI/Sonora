# AGENTS.md: Sonora Engineering Guide

## Core Architecture & Repo Rules
1. **Architecture**: Multi-platform-ready repo: `native/mediora_bridge/` (shared Mora C-ABI bridge for v2 Desktop & URL/header policy), `android/` (v1 mobile: Kotlin + Jetpack Compose + Media3 + Room v3; YouTube runtime extraction uses native BoringSSL `YouTubeClient.kt`), `desktop/` (v2 placeholder).
2. **Design System**: Always read `DESIGN.md` before changing UI and follow its tokens (`#0F1115`, `#171A20`, `#1E232B`, `#F0EEE9`, `#A3A8B2`, `#2DC49A`; Light theme `#0B6B50` / `#A14308`). Zero stock purple Material 3 defaults, zero decorative glow, zero FFmpeg/Python/WebView bloat.
3. **Mediora Bridge (`.mr`)**: Keep `native/mediora_bridge/bridge.mr` 100% compatible with `mora build --shared --target aarch64-linux-android` (no semicolons, use `{ }` blocks, avoid `try/catch`).
4. **Listening Stats**: Always aggregate listening durations using the user's configured `ZoneId` (e.g. `Asia/Jakarta` / WIB), never hardcoded UTC.
5. **Internal docs**: Keep `docs/superpowers/` gitignored; never commit internal specs or plans.
6. **License**: Apache-2.0 (`LICENSE`, `NOTICE`).
7. **Secrets & `.gitignore`**: Never hardcode or commit keys, tokens, passwords, or keystores in source code. Always inspect `.gitignore` and any new/unexpected folders before staging; scratch, temp, and working folders must stay gitignored.
8. **Git & Releases**: Always create an atomic git commit for every completed change. Never push, open PRs, push tags, or publish releases without explicitly asking and verifying with the user first.

## Mandatory Pre-Change & Post-Change Checklist
Every time you add, edit, or fix anything in Sonora:
1. **Check Existing Vars & Helpers First**: Search the codebase before adding any new variable, constant, helper, or dependency. Reuse what already exists; never create duplicate or unused code.
2. **Validation & Error Handling**: Audit every happy path, error path, and edge case (null/blank input, negative/overflow values, empty lists, network drop, HTTP errors, expired signed URLs, missing permissions, cancellation propagation, atomic file writes).
3. **Side Effects & Other User States**: Trace what happens to *other* users/states before merging: fresh install vs upgrading user (Room migrations, DataStore defaults), offline vs online, SAF folders vs MediaStore, shuffle vs linear queue, Light vs Dark mode, empty vs populated library.
4. **Localization (i18n)**: Whenever adding or changing any user-facing text, update both English (`EnStrings`) and Indonesian (`IdStrings`) in `android/app/src/main/java/com/muaraai/sonora/ui/theme/SonoraStrings.kt` (no new hardcoded UI strings).
5. **Security Check**: Review any change touching user input, URLs/redirects (`instanceFollowRedirects = false`, host allowlists), file paths (canonical containment, atomic `.tmp`/`.part` swap), Room queries, backup crypto (`BackupCrypto` v2 PBKDF2 210k + AES-GCM AAD), `FileProvider`, or `UpdateChecker` (cert pin & signature check). Never commit secrets or keystores.
6. **Sync Documentation**: Whenever behavior, features, architecture, or limits change, update the matching files (`README.md`, `README_ID.md`, `docs/`, `DESIGN.md`, `CHANGELOG.md`, `CHANGELOG_ID.md`) so docs never drift from code.

## Recommended Skills (Check Availability First)
Before invoking a workflow skill, check whether the user has it installed in the current environment (`~/.agents/skills/`, `~/.gemini/skills/`, or `~/.gemini/config/plugins/`). Use installed skills that match the task:
- **antislop** (and `antislop-ui`, `antislop-code`, `antislop-copywriting`, `antislop-human`, `antislop-layoutmobile`): UI, copy, accessibility, and comment hygiene.
- **superpowers** (e.g., `brainstorming`, `writing-plans`, `systematic-debugging`, `test-driven-development`, `verification-before-completion`): planning, debugging, TDD, and verification workflows.
- **ponytail**: keep changes minimal, measure debt/shortcuts when relevant.
- **graphify** (if installed): visualize/trace code architecture and dependencies before large refactors.
