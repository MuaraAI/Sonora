#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
BRIDGE_MR="$SCRIPT_DIR/bridge.mr"
HEADER_OUT="$SCRIPT_DIR/mediora_bridge.h"
JNI_LIBS="$REPO_ROOT/android/app/src/main/jniLibs"

if ! command -v mora >/dev/null 2>&1; then
    echo "Error: 'mora' compiler not found in PATH (>= 0.6.5 required)." >&2
    exit 1
fi

if [ -z "${ANDROID_NDK_HOME:-}" ] && [ -z "${ANDROID_HOME:-}" ]; then
    echo "Error: ANDROID_NDK_HOME (or ANDROID_HOME with ndk/ installed) is not set." >&2
    exit 1
fi

build_abi() {
    local abi="$1"
    local target="$2"
    local out_dir="$JNI_LIBS/$abi"
    mkdir -p "$out_dir"
    echo "Building libmediora.so for $abi ($target)..."
    MORA_NATIVE_COMPILER=rust mora build "$BRIDGE_MR" \
        --shared \
        --target "$target" \
        --emit-header "$HEADER_OUT" \
        -o "$out_dir/libmediora.so"
}

build_abi "arm64-v8a" "aarch64-linux-android"
if [ "${BUILD_X86_64:-1}" = "1" ]; then
    build_abi "x86_64" "x86_64-linux-android"
fi

echo "Done. Header: $HEADER_OUT"
