# Cara Build dari Source

[English](building.md) | [Bahasa Indonesia](building_ID.md)

APK Android Sonora dibangun dengan Gradle dan secara opsional mengompilasi bridge Mora Mediora (`libmediora.so`) lewat Android NDK.

## Kebutuhan Toolchain

- JDK 17
- Android SDK (`compileSdk 35`, `targetSdk 35`, `minSdk 26`)
- Android NDK `27.2.12479018` dan CMake `3.22.1`
- Compiler Mora (`mora 0.6.5+`) dan source [MuaraAI/mediora](https://github.com/MuaraAI/mediora) di `temp/yt-dlp-mora/mediora` (opsional jika hanya membangun stub JNI)

## 1. Build bridge Mediora (opsional)

```bash
./native/mediora_bridge/build-android.sh
```

Perintah ini mengompilasi `native/mediora_bridge/bridge.mr` ke:

- `android/app/src/main/jniLibs/arm64-v8a/libmediora.so`
- `android/app/src/main/jniLibs/x86_64/libmediora.so` (isi `BUILD_X86_64=0` untuk melewati x86_64)

Jika file `.so` tersebut tidak ada, `android/app/src/main/cpp/CMakeLists.txt` akan mengompilasi stub aman untuk `libsonora_jni.so`. Pencarian dan streaming YouTube di Android tetap berjalan lewat `YouTubeClient.kt`.

## 2. Jalankan test dan build APK

```bash
cd android
gradle testDebugUnitTest assembleRelease
```

Hasil split APK ada di `android/app/build/outputs/apk/release/`:

- `app-arm64-v8a-release.apk` (perangkat fisik modern)
- `app-x86_64-release.apk` (emulator)

### Signing rilis

`android/app/build.gradle.kts` membaca konfigurasi signing dari environment variable:

- `SONORA_KEYSTORE_PATH`
- `SONORA_KEYSTORE_PASSWORD`
- `SONORA_KEY_ALIAS`
- `SONORA_KEY_PASSWORD`

Jangan pernah commit keystore atau kredensial ke git. Jika variabel tersebut kosong, Gradle akan memakai debug signing config. Perlu diingat, `UpdateChecker` memverifikasi sertifikat signing terhadap aplikasi yang sudah terpasang, jadi mengganti key akan membuat update in-app ditolak.

## 3. Install lewat `adb`

```bash
adb install -r android/app/build/outputs/apk/release/app-arm64-v8a-release.apk
```

## 4. Verifikasi checksum rilis

Setiap GitHub Release menyertakan `SHA256SUMS.txt` yang dibuat oleh CI:

```bash
grep 'app-arm64-v8a-release.apk' SHA256SUMS.txt | sha256sum -c -
```
