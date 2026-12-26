# Building Sonora from Source

[English](building.md) | [Bahasa Indonesia](building_ID.md)

## Requirements

- `mora` `>= 0.6.5` (installed on `PATH`)
- Local checkout of [MuaraAI/mediora](https://github.com/MuaraAI/mediora) at `../temp/yt-dlp-mora/mediora` relative to the repo root (or adjust the import path in `native/mediora_bridge/bridge.mr`)
- JDK 17
- Android SDK `35` (`build-tools;35.0.0`), Android NDK `27.2.12479018`, CMake `3.22.1`
- Gradle `8.10.2`

## 1. Test the Mediora native bridge

```bash
mora check native/mediora_bridge/bridge.mr
mora test native/mediora_bridge/tests/
```

## 2. Cross-compile `libmediora.so` for Android

Set `ANDROID_NDK_HOME` (or `ANDROID_HOME`), then run:

```bash
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
./native/mediora_bridge/build-android.sh
```

This script generates `native/mediora_bridge/mediora_bridge.h` and writes shared libraries to:

- `android/app/src/main/jniLibs/arm64-v8a/libmediora.so`
- `android/app/src/main/jniLibs/x86_64/libmediora.so` (set `BUILD_X86_64=0` to skip)

## 3. Build and test the Android app

```bash
cd android
gradle testDebugUnitTest assembleRelease
```

Release APKs split per ABI are written to `android/app/build/outputs/apk/release/`.

## 4. Install on a connected device

```bash
adb devices
adb install -r android/app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk
```

For quick local debugging, use `gradle assembleDebug` and install `app-arm64-v8a-debug.apk`.
