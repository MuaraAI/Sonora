# AGENTS.md: Sonora Engineering Guide

## Core Architecture & Repo Rules
1. **Architecture**: Multi-platform repo: `native/mediora_bridge/` (shared Mora C-ABI bridge for URL/header policy), `android/` (Kotlin + Jetpack Compose + Media3 + Room v4; YouTube runtime extraction uses native BoringSSL `YouTubeClient.kt`), `desktop/` (pure Rust + `iced 0.14` + `rodio`/`symphonia` + bundled SQLite + local IPC/CLI/MCP).
2. **Design System**: Always read `DESIGN.md` before changing UI and follow its tokens (`#0F1115`, `#171A20`, `#1E232B`, `#F0EEE9`, `#A3A8B2`, `#2DC49A`; Light theme `#0B6B50` / `#A14308`). Zero stock purple Material 3 defaults, zero decorative glow, zero FFmpeg/Python/WebView bloat.
3. **Mediora Bridge (`.mr`)**: Keep `native/mediora_bridge/bridge.mr` 100% compatible with `mora build --shared --target aarch64-linux-android` (no semicolons, use `{ }` blocks, avoid `try/catch`).
4. **Listening Stats**: Always aggregate listening durations using the user's configured `ZoneId` (e.g. `Asia/Jakarta` / WIB), never hardcoded UTC.
5. **Internal docs**: Keep `docs/superpowers/` gitignored; never commit internal specs or plans.
6. **License**: Apache-2.0 (`LICENSE`, `NOTICE`).
7. **Secrets & `.gitignore`**: Never hardcode or commit keys, tokens, passwords, or keystores in source code. Always inspect `.gitignore` and any new/unexpected folders before staging; scratch, temp, and working folders must stay gitignored.
8. **Git, Branches, PRs & Releases**: Always work on a **new branch** (never commit directly to `main`), create an atomic commit for every completed change, and deliver changes via a **Pull Request**. **Never** run `git push --force` to `main`. Always ask and verify with the user before pushing branches, opening PRs, pushing tags, or publishing releases.
9. **Performance Budget & Pre-Release Benchmark**: Follow `docs/performance-budget.md`. Android `arm64-v8a` APK must stay `<= 5.0 MB` (CI hard gate, warn `> 4.5 MB`); Desktop Linux binary `<= 35 MiB` (warn `> 32 MiB`) and `.deb <= 15 MiB` (warn `> 12 MiB`) (CI hard gate). **Before tagging any release**, run `./scripts/bench.sh` on real hardware (Android `adb` + Linux Desktop) to verify RAM (`Android TOTAL PSS < 100 MiB`, `Desktop [anon]+[heap] < 65 MiB`, `total PSS < 130 MiB`), cold startup (`Android < 1,200 ms`, `Desktop < 500 ms`), and 0 crashes. Never fake or reuse older release benchmark numbers.

## Mandatory Pre-Change & Post-Change Checklist
Every time you add, edit, or fix anything in Sonora:
1. **Check Existing Vars & Helpers First**: Search the codebase before adding any new variable, constant, helper, or dependency. Reuse what already exists; never create duplicate or unused code.
2. **Validation & Error Handling**: Audit every happy path, error path, and edge case (null/blank input, negative/overflow values, empty lists, network drop, HTTP errors, expired signed URLs, missing permissions, cancellation propagation, atomic file writes).
3. **Side Effects & Other User States**: Trace what happens to *other* users/states before merging: fresh install vs upgrading user (Room migrations, DataStore defaults), offline vs online, SAF folders vs MediaStore, shuffle vs linear queue, Light vs Dark mode, empty vs populated library.
4. **Localization (i18n)**: Whenever adding or changing any user-facing text, update both English (`EnStrings`) and Indonesian (`IdStrings`) in `android/app/src/main/java/com/muaraai/sonora/ui/theme/SonoraStrings.kt` (no new hardcoded UI strings).
5. **Security Check**: Review any change touching user input, URLs/redirects (`instanceFollowRedirects = false`, host allowlists), file paths (canonical containment, atomic `.tmp`/`.part` swap), Room queries, backup crypto (`BackupCrypto` v2 PBKDF2 210k + AES-GCM AAD), `FileProvider`, or `UpdateChecker` (cert pin & signature check). Never commit secrets or keystores.
6. **Sync Documentation**: Whenever behavior, features, architecture, or limits change, update the matching files (`README.md`, `README_ID.md`, `docs/`, `DESIGN.md`, `CHANGELOG.md`, `CHANGELOG_ID.md`) so docs never drift from code. On every release version bump, also update `whatsNewNotes` in both `EnStrings` and `IdStrings` inside `android/app/src/main/java/com/muaraai/sonora/ui/theme/SonoraStrings.kt`.

## Recommended Skills (Check Availability First)
Before invoking a workflow skill, check whether the user has it installed in the current environment (`~/.agents/skills/`, `~/.gemini/skills/`, or `~/.gemini/config/plugins/`). Use installed skills that match the task:
- **antislop** (and `antislop-ui`, `antislop-code`, `antislop-copywriting`, `antislop-human`, `antislop-layoutmobile`): UI, copy, accessibility, and comment hygiene.
- **superpowers** (e.g., `brainstorming`, `writing-plans`, `systematic-debugging`, `test-driven-development`, `verification-before-completion`): planning, debugging, TDD, and verification workflows.
- **ponytail**: keep changes minimal, measure debt/shortcuts when relevant.
- **graphify** (if installed): visualize/trace code architecture and dependencies before large refactors.

## Behavioral Guidelines
Behavioral guidelines to reduce common LLM coding mistakes. Merge with project-specific instructions as needed.

**Tradeoff:** These guidelines bias toward caution over speed. For trivial tasks, use judgment.

### 1. Think Before Coding

**Don't assume. Don't hide confusion. Surface tradeoffs.**

Before implementing:
- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.

### 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.

### 3. Surgical Changes

**Touch only what you must. Clean up only your own mess.**

When editing existing code:
- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.

When your changes create orphans:
- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.

The test: Every changed line should trace directly to the user's request.

### 4. Goal-Driven Execution

**Define success criteria. Loop until verified.**

Transform tasks into verifiable goals:
- "Add validation" -> "Write tests for invalid inputs, then make them pass"
- "Fix the bug" -> "Write a test that reproduces it, then make it pass"
- "Refactor X" -> "Ensure tests pass before and after"

For multi-step tasks, state a brief plan:
```
1. [Step] -> verify: [check]
2. [Step] -> verify: [check]
3. [Step] -> verify: [check]
```

Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.
