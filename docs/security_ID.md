# Keamanan & Privasi (`0.0.24`)

[English](security.md) | [Bahasa Indonesia](security_ID.md)

Seluruh kontrol keamanan dan privasi di bawah ini diimplementasikan dan dapat diverifikasi langsung di kode sumber Sonora (`desktop/src/` dan `android/app/src/main/java/`).

---

## Prinsip Privasi Utama

- **Tanpa Login / Tanpa OAuth**: Tidak butuh akun, cookie login, atau token cloud. Identitas lokal berupa ID acak `SNR-` yang hanya tersimpan di database perangkatmu.
- **Tanpa Cloud & Tanpa Telemetry**: Tidak ada server Sonora, SDK analitik, iklan, maupun pelacak crash di `desktop/Cargo.toml` maupun `android/app/build.gradle.kts`.
- **Stack Minimal & Bisa Diaudit**: Open-source Apache-2.0 (`NOTICE`), Desktop Rust murni dengan `rustls` (tanpa OpenSSL), build release stripped fat-LTO, dan checksum SHA-256 pada rilis.

---

## Matriks Kontrol Keamanan

| Kontrol | Platform | Mekanisme Nyata | Lokasi Sumber |
| --- | --- | --- | --- |
| **Backup lokal terenkripsi (v2)** | Desktop & Android | Header v2 33B (`SNRA`) terikat sebagai **AES-256-GCM AAD**; **PBKDF2-HMAC-SHA256** (`210.000` iterasi); buffer key/password di-zeroing; batas impor 25 MB. | `desktop/src/backup.rs`, `BackupCrypto.kt` |
| **Backup OS & cleartext nonaktif** | Android | `android:allowBackup="false"`, tanpa `usesCleartextTraffic="true"`, `FileProvider` `exported="false"`. | `AndroidManifest.xml` |
| **Permission file (`0600`)** | Desktop | `sonora.db`, `-wal`, `-shm`, backup atomik, dan DB impor sementara dibatasi ke mode Unix `0o600`. | `desktop/src/db/mod.rs`, `backup.rs`, `importer.rs` |
| **Enkripsi token Keystore** | Android | `deviceToken` pairing `sonora-sync` dienkripsi memakai **Android Keystore AES-256-GCM** (prefix `enc1:` + IV acak). | `SonoraSyncClient.kt` |
| **LAN Sync terenkripsi** | Desktop & Android | Frame TCP 4B length-prefixed (maks 64 KB) dengan **AES-256-GCM**; hanya menerima IP RFC1918 / `fe80::` (IP literal numerik di Android untuk blokir DNS rebinding/TOCTOU). | `desktop/src/sync.rs`, `SonoraSyncClient.kt` |
| **Pairing QR/PIN & anti-replay** | Desktop & Android | PIN CSPRNG 6 digit + key 256-bit, TTL 120 detik, maks 5 percobaan, compare constant-time, **HMAC-SHA256** per perintah, skew `±30s`, cache replay 512 entri, binding `peer_id`. | `desktop/src/sync.rs`, `SonoraSyncClient.kt` |
| **Batas DoS Sync** | Desktop | `Semaphore(16)` koneksi, batas `cmd_queue` 16, `MAX_TRUSTED_PEERS = 16`, timeout baca 10s / tulis 5s. | `desktop/src/sync.rs` |
| **Auto-discovery tanpa rahasia** | Desktop & Android | Probe UDP `sonora_discover_v1` (`port 54322`) hanya membalas `type`, `v`, `snr_id`, `port`, dan `name` — tanpa PIN, key, atau token. | `desktop/src/sync.rs`, `SonoraSyncClient.kt` |
| **IPC / CLI / MCP opt-in** | Desktop | `$XDG_RUNTIME_DIR/sonora.sock` mode **`0o600`**, batas 16 KB, timeout 3s, antrian 16; **default `Off`** (`ai_control_enabled = false`); tidak pernah membuka token, password backup, atau hapus permanen. | `desktop/src/ipc.rs`, `desktop/src/app.rs` |
| **Allowlist URL / host ketat** | Desktop & Android | Hanya HTTPS tanpa userinfo & port 443 untuk stream YouTube, artwork, link eksternal, dan updater; validasi redirect manual (`instanceFollowRedirects = false`, maks 3–5 hop) dan batas ukuran baca. | `youtube.rs`, `YouTubeClient.kt`, `UpdateChecker.kt`, `MedioraBridge.kt` |
| **Impor playlist/arsip aman** | Desktop & Android | Batas arsip/entri 64 MB, tolak path traversal ZIP, tolak UNC/network path M3U + allowlist ekstensi audio, SQLite `READ_ONLY` dengan `PRAGMA trusted_schema = OFF; PRAGMA query_only = ON;` (Desktop), batas baris (`500` track/playlist, `501` baris CSV). | `desktop/src/importer.rs`, `PlaylistImporter.kt` |
| **Update Android terverifikasi** | Android | Cek path kanonik di `cacheDir/updates`, cegah downgrade versi, cocokkan `packageName`, dan verifikasi **sertifikat signing SHA-256** sebelum membuka installer. | `UpdateChecker.kt` |

---

## Catatan Keamanan Jujur & Non-Goals

- **Belum ada X25519 forward secrecy pada LAN Sync**: pairing menggunakan pre-shared key 256-bit dari QR dan `device_token` statis per perangkat.
- **Tidak ada E2EE cloud (sesuai desain)**: karena tidak ada server cloud atau relay.
- **SQLite lokal bergantung pada enkripsi disk OS**: `sonora.db` memakai permission `0600` di Unix dan mengandalkan LUKS / FileVault / BitLocker / Android FBE.
- **Fallback Android Keystore**: `SyncTokenCipher.encrypt()` kembali ke plaintext bila Keystore OEM melempar exception agar pairing tidak gagal pada perangkat tertentu.
- **Discord RPC default On (opt-out)**: berbeda dari LAN Sync dan AI/CLI Control (keduanya default `Off`), Discord Rich Presence Desktop aktif secara default dan bisa dimatikan di Pengaturan.
- **Scanner QR pihak ketiga (Android)**: memakai `com.google.android.gms:play-services-code-scanner:16.1.0` (tanpa meminta izin `CAMERA` langsung).
- **Metadata jaringan upstream**: memutar YouTube atau mengimpor playlist publik otomatis menghubungi domain Google/YouTube (tanpa cookie login).
- **Update Desktop**: hanya mengecek metadata rilis GitHub dan membuka tautan ber-allowlist di browser; tidak mengunduh atau menjalankan binary secara otomatis.
