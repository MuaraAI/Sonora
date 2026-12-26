# Cara Build Sonora dari Source

[English](building.md) | [Bahasa Indonesia](building_ID.md)

## Kebutuhan

- `mora` `>= 0.6.5` (tersedia di `PATH`)
- Checkout lokal [MuaraAI/mediora](https://github.com/MuaraAI/mediora) di `../temp/yt-dlp-mora/mediora` relatif dari root repo (atau sesuaikan path import di `native/mediora_bridge/bridge.mr`)
- JDK 17
- Android SDK `35` (`build-tools;35.0.0`), Android NDK `27.2.12479018`, CMake `3.22.1`
- Gradle `8.10.2`

## 1. Tes bridge native Mediora

```bash
mora check native/mediora_bridge/bridge.mr
mora test native/mediora_bridge/tests/
```

## 2. Cross-compile `libmediora.so` untuk Android

Atur `ANDROID_NDK_HOME` (atau `ANDROID_HOME`), lalu jalankan:

```bash
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
./native/mediora_bridge/build-android.sh
```

Script ini menghasilkan `native/mediora_bridge/mediora_bridge.h` dan menaruh library ke:

- `android/app/src/main/jniLibs/arm64-v8a/libmediora.so`
- `android/app/src/main/jniLibs/x86_64/libmediora.so` (isi `BUILD_X86_64=0` untuk melewati)

## 3. Build dan tes aplikasi Android

```bash
cd android
gradle testDebugUnitTest assembleRelease
```

APK release per ABI tersimpan di `android/app/build/outputs/apk/release/`.

## 4. Instal ke HP via `adb`

```bash
adb devices
adb install -r android/app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk
```

Untuk pengujian harian di HP, gunakan `gradle assembleDebug` lalu instal `app-arm64-v8a-debug.apk`.
