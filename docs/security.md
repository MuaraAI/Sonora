# Security & Privacy (`0.0.24`)

[English](security.md) | [Bahasa Indonesia](security_ID.md)

Every security and privacy control listed below is directly implemented and verifiable in the Sonora source code (`desktop/src/` and `android/app/src/main/java/`).

---

## Core Privacy Principles

- **Zero Login / Zero OAuth**: No accounts, login cookies, or cloud tokens required. Local identity uses a randomly generated `SNR-` ID stored only in your local database.
- **Zero Cloud & Zero Telemetry**: No Sonora servers, analytics SDKs, ad networks, or crash-reporting trackers exist in `desktop/Cargo.toml` or `android/app/build.gradle.kts`.
- **Minimal Auditable Stack**: Apache-2.0 open source (`NOTICE`), pure-Rust Desktop with `rustls` (no OpenSSL), stripped fat-LTO release builds, and SHA-256 release checksums.

---

## Security Controls Matrix

| Control | Platform | Exact Mechanism | Primary Source |
| --- | --- | --- | --- |
| **Encrypted local backups (v2)** | Desktop & Android | `SNRA` magic + 33B v2 header bound as **AES-256-GCM AAD**; **PBKDF2-HMAC-SHA256** (`210,000` iterations); key/password buffers zeroed after use; 25 MB import cap. | `desktop/src/backup.rs`, `BackupCrypto.kt` |
| **OS backup & cleartext disabled** | Android | `android:allowBackup="false"`, no `usesCleartextTraffic="true"`, `FileProvider` `exported="false"`. | `AndroidManifest.xml` |
| **File permissions (`0600`)** | Desktop | `sonora.db`, `-wal`, `-shm`, atomic backups, and temp import DBs restricted to Unix mode `0o600`. | `desktop/src/db/mod.rs`, `backup.rs`, `importer.rs` |
| **Keystore token encryption** | Android | Paired `sonora-sync` `deviceToken` encrypted via **Android Keystore AES-256-GCM** (`enc1:` prefix + random IV). | `SonoraSyncClient.kt` |
| **Encrypted LAN-only sync** | Desktop & Android | 4B length-prefixed TCP frames (64 KB max) with **AES-256-GCM**; strictly RFC1918 IPv4 / `fe80::` IPv6 link-local only (numeric literals on Android to block DNS rebinding/TOCTOU). | `desktop/src/sync.rs`, `SonoraSyncClient.kt` |
| **One-time QR/PIN & anti-replay** | Desktop & Android | 6-digit CSPRNG PIN + 256-bit key, 120s TTL, 5-attempt cap, constant-time compare, per-command **HMAC-SHA256**, `±30s` clock skew, 512-entry `(peer_id, nonce)` replay cache, peer ID binding. | `desktop/src/sync.rs`, `SonoraSyncClient.kt` |
| **Sync DoS bounds** | Desktop | `Semaphore(16)` connections, `cmd_queue` cap `16`, `MAX_TRUSTED_PEERS = 16`, 10s read / 5s write timeouts. | `desktop/src/sync.rs` |
| **Zero-secret LAN discovery** | Desktop & Android | UDP probe `sonora_discover_v1` (`port 54322`) returns only `type`, `v`, `snr_id`, `port`, and truncated `name` — never PINs, keys, or tokens. | `desktop/src/sync.rs`, `SonoraSyncClient.kt` |
| **Opt-in local IPC / CLI / MCP** | Desktop | `$XDG_RUNTIME_DIR/sonora.sock` mode **`0o600`**, 16 KB line cap, 3s timeouts, 16-item queue; **default `Off`** (`ai_control_enabled = false`); never exposes tokens, backup passwords, or destructive deletes. | `desktop/src/ipc.rs`, `desktop/src/app.rs` |
| **Strict URL / host allowlists** | Desktop & Android | HTTPS-only, no userinfo, port 443 only on YouTube streams, artwork, external links, and updater hosts; manual redirect validation (`instanceFollowRedirects = false`, max 3–5 hops) and bounded response reads. | `youtube.rs`, `YouTubeClient.kt`, `UpdateChecker.kt`, `MedioraBridge.kt` |
| **Safe playlist/archive import** | Desktop & Android | 64 MB archive/entry caps, ZIP traversal rejection, M3U UNC/network path rejection + audio extension allowlist, SQLite opened `READ_ONLY` with `PRAGMA trusted_schema = OFF; PRAGMA query_only = ON;` (Desktop), row/column caps (`500` tracks/playlist, `501` CSV rows). | `desktop/src/importer.rs`, `PlaylistImporter.kt` |
| **Signed in-app updates** | Android | Canonical path containment under `cacheDir/updates`, anti-downgrade version check, `packageName` match, and **SHA-256 signing certificate check** before launching installer. | `UpdateChecker.kt` |

---

## Honest Security Notes & Non-Goals

- **No X25519 ephemeral forward secrecy in LAN Sync**: pairing uses a QR-delivered 256-bit pre-shared key and a static per-peer `device_token`. Extracting a long-term token from a paired device could allow decrypting previously captured LAN traffic.
- **No cloud E2EE (by design)**: there is no cloud server or relay.
- **Local SQLite relies on OS disk encryption**: `sonora.db` uses `0600` permissions on Unix and relies on LUKS / FileVault / BitLocker / Android FBE for full-disk encryption at rest.
- **Android Keystore fallback**: `SyncTokenCipher.encrypt()` falls back to plaintext if an OEM Keystore throws an exception so pairing does not break on defective devices.
- **Discord RPC defaults On (opt-out)**: unlike LAN Sync and AI/CLI Control (both default `Off`), Desktop Discord Rich Presence defaults to `true` and can be disabled in Settings.
- **Third-party QR scanner (Android)**: uses `com.google.android.gms:play-services-code-scanner:16.1.0` (avoids requesting `CAMERA` permission directly).
- **Upstream network metadata**: streaming YouTube or importing public playlist URLs contacts Google/YouTube domains directly (with no login cookies).
- **Desktop auto-update**: checks GitHub Releases metadata and opens allowlisted release links in your browser; it does not auto-download or execute binaries itself.
