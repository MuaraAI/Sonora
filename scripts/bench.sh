#!/usr/bin/env bash
set -euo pipefail

MODE="${1:-all}"
DESKTOP_BIN="${SONORA_DESKTOP_BIN:-$HOME/.local/bin/sonora}"
ANDROID_PKG="${SONORA_ANDROID_PKG:-com.muaraai.sonora}"
ANDROID_ACTIVITY="${ANDROID_PKG}/.MainActivity"

bench_android() {
  echo "=== ANDROID BENCHMARK ($ANDROID_PKG) ==="
  if ! command -v adb >/dev/null 2>&1; then
    echo "adb not found; skipping Android benchmark."
    return 0
  fi
  if ! adb get-state >/dev/null 2>&1; then
    echo "No adb device connected; skipping Android benchmark."
    return 0
  fi

  local times=()
  for i in 1 2 3 4; do
    local out t
    out="$(adb shell am start -W -S -n "$ANDROID_ACTIVITY" 2>&1)"
    t="$(echo "$out" | awk '/^TotalTime:/ {print $2}')"
    echo "Cold start Run $i: ${t:-n/a} ms"
    if [ "$i" -ge 2 ] && [ -n "${t:-}" ]; then
      times+=("$t")
    fi
    sleep 4
  done

  if [ "${#times[@]}" -gt 0 ]; then
    local median
    median="$(printf '%s\n' "${times[@]}" | sort -n | awk 'NR==2 {print $1}')"
    echo "Steady-state median (Runs 2-4): ${median:-${times[0]}} ms (budget: < 1200 ms)"
  fi

  echo "Waiting 15s for idle memory settle..."
  sleep 15
  adb shell dumpsys meminfo "$ANDROID_PKG" | grep -E "TOTAL PSS:|TOTAL RSS:|TOTAL SWAP PSS:|EGL mtrack|Native Heap|Dalvik Heap" | head -n 10
  echo "Budget: TOTAL PSS < 100 MiB (102400 KB), target < 75 MiB (76800 KB)"
}

bench_desktop() {
  echo "=== DESKTOP BENCHMARK ($DESKTOP_BIN) ==="
  if [ ! -x "$DESKTOP_BIN" ]; then
    echo "Desktop binary not found or not executable: $DESKTOP_BIN"
    return 0
  fi

  local bin_bytes
  bin_bytes="$(stat -c '%s' "$DESKTOP_BIN")"
  echo "Binary size: $bin_bytes bytes ($(awk -v b="$bin_bytes" 'BEGIN { printf "%.2f MiB", b/1048576 }')) (budget: <= 36 MiB)"

  local has_hypr=0
  command -v hyprctl >/dev/null 2>&1 && has_hypr=1

  local start_ns win_ms="n/a" spid
  start_ns="$(date +%s%N)"
  "$DESKTOP_BIN" >/tmp/sonora-bench.log 2>&1 &
  spid=$!
  trap 'kill "$spid" 2>/dev/null || true; wait "$spid" 2>/dev/null || true' RETURN

  if [ "$has_hypr" -eq 1 ]; then
    for _ in $(seq 1 200); do
      if hyprctl clients -j 2>/dev/null | grep -qi "\"pid\": $spid"; then
        win_ms="$(( ($(date +%s%N) - start_ns) / 1000000 ))"
        break
      fi
      sleep 0.01
    done
  fi
  echo "Cold startup (to live window): ${win_ms} ms (budget: < 600 ms)"

  sleep 12
  local t1 t2 clk cpu_pct
  t1="$(awk '{print $14+$15}' "/proc/$spid/stat")"
  sleep 3
  t2="$(awk '{print $14+$15}' "/proc/$spid/stat")"
  clk="$(getconf CLK_TCK)"
  cpu_pct="$(awk -v d="$((t2 - t1))" -v clk="$clk" 'BEGIN { printf "%.2f", (d / clk / 3.0) * 100 }')"

  echo "--- Memory (/proc/$spid/smaps_rollup) ---"
  grep -E "^(Rss|Pss|Pss_Anon|Private_Dirty):" "/proc/$spid/smaps_rollup" 2>/dev/null || true
  grep -E "^Threads:" "/proc/$spid/status" || true
  echo "Idle CPU (t=12s..15s): ${cpu_pct}% (budget: < 2%)"
  echo "Budget: [anon]+[heap] < 70 MiB, total PSS < 135 MiB"
}

case "$MODE" in
  android) bench_android ;;
  desktop) bench_desktop ;;
  all)
    bench_desktop
    echo ""
    bench_android
    ;;
  *)
    echo "Usage: $0 [all|desktop|android]"
    exit 1
    ;;
esac
