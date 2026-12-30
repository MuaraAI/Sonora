# Performance Budget

Sonora stays lightweight by design. Size limits are enforced automatically in CI; runtime RAM and startup limits are measured on real hardware before every release via [`scripts/bench.sh`](../scripts/bench.sh).

## Android (`arm64-v8a`, baseline: `RMX2195`)

| Metric | Target | Hard Limit | Enforcement |
| --- | ---: | ---: | --- |
| APK size (`app-arm64-v8a-release.apk`) | `< 4.5 MB` (`4,500,000 B`) | **`5.0 MB` (`5,000,000 B`)** | **CI hard gate** (`android-release.yml`) |
| RAM usage (`TOTAL PSS`, settled idle) | `< 75 MiB` | **`100 MiB`** | Pre-release local (`./scripts/bench.sh android`) |
| Cold startup (steady-state `am start -W`) | `< 1,000 ms` | **`1,200 ms`** | Pre-release local (`./scripts/bench.sh android`) |
| Crashes (`FATAL` / `AndroidRuntime`) | `0` | **`0`** | Pre-release local |

## Desktop (`linux-x86_64`, baseline: Wayland / Hyprland)

| Metric | Target | Hard Limit | Enforcement |
| --- | ---: | ---: | --- |
| Single binary (`sonora`) | `< 32 MiB` (`33,554,432 B`) | **`35 MiB` (`36,700,160 B`)** | **CI hard gate** (`desktop-build.yml`) |
| Debian package (`.deb`) | `< 12 MiB` (`12,582,912 B`) | **`15 MiB` (`15,728,640 B`)** | **CI hard gate** (`desktop-build.yml`) |
| RAM app private (`[anon]` + `[heap]`) | `< 50 MiB` | **`65 MiB`** | Pre-release local (`./scripts/bench.sh desktop`) |
| RAM total `PSS` (incl. GPU/Vulkan drivers) | `< 110 MiB` | **`130 MiB`** | Pre-release local (`./scripts/bench.sh desktop`) |
| Cold startup (to live window) | `< 350 ms` | **`500 ms`** | Pre-release local (`./scripts/bench.sh desktop`) |
| Idle CPU (`t=12s..15s`) | `< 1%` | **`2%`** | Pre-release local (`./scripts/bench.sh desktop`) |

> **Why runtime RAM/startup are local instead of CI hard gates:** GitHub Actions runners lack real mobile/desktop GPUs (x86_64 emulator / headless `llvmpipe`), so runtime numbers fluctuate sharply. Size checks are 100% deterministic and fail fast in CI.

## Mandatory Pre-Release Rule
Before tagging any release (`vX.Y.Z`):
1. Run `./scripts/bench.sh` against the release APK (on a real device via `adb`) and release Desktop binary.
2. Verify every metric is within the hard limits above (document any exception honestly).
3. Update benchmark tables in `README.md`, `README_ID.md`, `website/index.html`, and `website/script.js` with the real measured values (never copy or fabricate older numbers).
