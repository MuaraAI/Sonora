use std::collections::HashMap;
use std::net::{IpAddr, SocketAddr, UdpSocket};
use std::sync::{Arc, Mutex};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Key, Nonce};
use hmac::{Hmac, Mac};
use qrcode::{Color as QrColor, QrCode};
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{watch, Semaphore};

use crate::db::{Database, SyncPeerRecord};

type HmacSha256 = Hmac<Sha256>;

pub const SYNC_VERSION: u8 = 1;
pub const DEFAULT_SYNC_PORT: u16 = 54321;
pub const DEFAULT_DISCOVERY_PORT: u16 = 54322;
pub const DISCOVERY_PROBE: &[u8] = b"sonora_discover_v1";
pub const PAIR_TTL_SECS: i64 = 120;
pub const MAX_PAIR_ATTEMPTS: u8 = 5;
pub const MAX_FRAME_BYTES: usize = 64 * 1024;
pub const MAX_CLOCK_SKEW_MS: i64 = 30_000;
pub const MAX_CONCURRENT_CONNS: usize = 16;
pub const MAX_CMD_QUEUE_LEN: usize = 16;
pub const MAX_SEEN_NONCES: usize = 512;
pub const MAX_TRUSTED_PEERS: usize = 16;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PairingBundle {
    pub ip: String,
    pub port: u16,
    pub pin: String,
    pub key_hex: String,
    pub snr_id: String,
    pub expires_at: i64,
    pub attempts_left: u8,
    pub qr_uri: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct PlayerSnapshot {
    pub title: String,
    pub artist: String,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub is_playing: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncLikedTrackDto {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub duration_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncPlaylistDto {
    pub name: String,
    pub track_ids: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AndroidQueuedCmd {
    pub cmd: String,
    pub position_ms: Option<u64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum SyncMessage {
    PairReq {
        pin: String,
        device_name: String,
        snr_id: String,
        platform: String,
        ts_ms: i64,
    },
    PairOk {
        peer_id: String,
        device_token: String,
        host_name: String,
        host_snr_id: String,
    },
    PairErr {
        reason: String,
    },
    Auth {
        peer_id: String,
        ts_ms: i64,
        nonce: String,
        mac_hex: String,
    },
    AuthOk {
        host_name: String,
        host_snr_id: String,
    },
    AuthErr {
        reason: String,
    },
    PlayerCmd {
        peer_id: String,
        cmd: String,
        position_ms: Option<u64>,
        ts_ms: i64,
        nonce: String,
        mac_hex: String,
    },
    PlayerState {
        title: String,
        artist: String,
        position_ms: u64,
        duration_ms: u64,
        is_playing: bool,
    },
    SyncPull {
        peer_id: String,
        ts_ms: i64,
        nonce: String,
        mac_hex: String,
    },
    SyncSnapshot {
        liked_tracks: Vec<SyncLikedTrackDto>,
        playlists: Vec<SyncPlaylistDto>,
    },
    PollAndroidCmds {
        peer_id: String,
        ts_ms: i64,
        nonce: String,
        mac_hex: String,
    },
    AndroidCmdBatch {
        cmds: Vec<AndroidQueuedCmd>,
    },
    Ping {
        ts_ms: i64,
        seq: u64,
    },
    Pong {
        ts_ms: i64,
        seq: u64,
    },
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum RemoteControlCmd {
    Play,
    Pause,
    TogglePlay,
    Next,
    Prev,
    Seek(u64),
}

pub fn parse_remote_cmd(cmd: &str, position_ms: Option<u64>) -> Option<RemoteControlCmd> {
    match cmd.trim().to_ascii_lowercase().as_str() {
        "play" => Some(RemoteControlCmd::Play),
        "pause" => Some(RemoteControlCmd::Pause),
        "toggle" | "toggle_play" => Some(RemoteControlCmd::TogglePlay),
        "next" => Some(RemoteControlCmd::Next),
        "prev" | "previous" => Some(RemoteControlCmd::Prev),
        "seek" => Some(RemoteControlCmd::Seek(position_ms.unwrap_or(0))),
        _ => None,
    }
}

pub fn now_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

pub fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

/// Strictly allows RFC1918 private IPv4 and IPv6 link-local addresses.
/// Public internet / WAN addresses are always rejected.
pub fn is_private_lan_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => {
            let o = v4.octets();
            o[0] == 10
                || (o[0] == 172 && (16..=31).contains(&o[1]))
                || (o[0] == 192 && o[1] == 168)
        }
        IpAddr::V6(v6) => {
            let seg0 = v6.segments()[0];
            (seg0 & 0xffc0) == 0xfe80
        }
    }
}

/// Detects the machine's preferred LAN IPv4 address without sending any packets.
pub fn detect_lan_ip() -> Option<IpAddr> {
    let sock = UdpSocket::bind("0.0.0.0:0").ok()?;
    let _ = sock.connect("192.168.1.1:80");
    if let Ok(local) = sock.local_addr() {
        if is_private_lan_ip(local.ip()) {
            return Some(local.ip());
        }
    }
    let sock2 = UdpSocket::bind("0.0.0.0:0").ok()?;
    let _ = sock2.connect("10.0.0.1:80");
    if let Ok(local) = sock2.local_addr() {
        if is_private_lan_ip(local.ip()) {
            return Some(local.ip());
        }
    }
    None
}

pub fn random_hex(bytes: usize) -> String {
    let mut buf = vec![0u8; bytes];
    rand::rng().fill_bytes(&mut buf);
    hex_encode(&buf)
}

pub fn generate_pin() -> String {
    let mut buf = [0u8; 4];
    rand::rng().fill_bytes(&mut buf);
    let num = u32::from_le_bytes(buf) % 1_000_000;
    format!("{num:06}")
}

pub fn hex_encode(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX[(b >> 4) as usize] as char);
        out.push(HEX[(b & 0x0f) as usize] as char);
    }
    out
}

pub fn hex_decode(s: &str) -> Option<Vec<u8>> {
    let clean = s.trim();
    if clean.len() % 2 != 0 {
        return None;
    }
    let mut out = Vec::with_capacity(clean.len() / 2);
    let bytes = clean.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        let hi = hex_nibble(bytes[i])?;
        let lo = hex_nibble(bytes[i + 1])?;
        out.push((hi << 4) | lo);
        i += 2;
    }
    Some(out)
}

fn hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

pub fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

pub fn compute_auth_mac(token_hex: &str, nonce: &str, ts_ms: i64) -> Option<String> {
    let key = hex_decode(token_hex)?;
    let mut mac = <HmacSha256 as Mac>::new_from_slice(&key).ok()?;
    mac.update(nonce.as_bytes());
    mac.update(b":");
    mac.update(ts_ms.to_string().as_bytes());
    Some(hex_encode(&mac.finalize().into_bytes()))
}

pub fn verify_auth_mac(token_hex: &str, nonce: &str, ts_ms: i64, mac_hex: &str) -> bool {
    let now = now_ms();
    if (now - ts_ms).abs() > MAX_CLOCK_SKEW_MS {
        return false;
    }
    let Some(expected) = compute_auth_mac(token_hex, nonce, ts_ms) else {
        return false;
    };
    let Some(exp_bytes) = hex_decode(&expected) else {
        return false;
    };
    let Some(got_bytes) = hex_decode(mac_hex) else {
        return false;
    };
    constant_time_eq(&exp_bytes, &got_bytes)
}

pub fn derive_key(secret_hex: &str) -> Option<[u8; 32]> {
    let raw = hex_decode(secret_hex)?;
    if raw.len() == 32 {
        let mut k = [0u8; 32];
        k.copy_from_slice(&raw);
        return Some(k);
    }
    let digest = Sha256::digest(&raw);
    let mut k = [0u8; 32];
    k.copy_from_slice(&digest);
    Some(k)
}

/// Encrypts a plaintext payload using AES-256-GCM with a fresh random 96-bit nonce.
/// Wire format: `[12-byte nonce][ciphertext + 16-byte tag]`.
pub fn encrypt_frame(key: &[u8; 32], plaintext: &[u8]) -> Result<Vec<u8>, String> {
    let cipher = Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(key));
    let mut nonce_bytes = [0u8; 12];
    rand::rng().fill_bytes(&mut nonce_bytes);
    let nonce = Nonce::from_slice(&nonce_bytes);
    let ct = cipher
        .encrypt(nonce, plaintext)
        .map_err(|e| format!("encrypt failed: {e}"))?;
    let mut out = Vec::with_capacity(12 + ct.len());
    out.extend_from_slice(&nonce_bytes);
    out.extend_from_slice(&ct);
    Ok(out)
}

/// Decrypts a frame produced by `encrypt_frame`.
pub fn decrypt_frame(key: &[u8; 32], frame: &[u8]) -> Result<Vec<u8>, String> {
    if frame.len() < 12 + 16 {
        return Err("frame too short".to_string());
    }
    let (nonce_bytes, ct) = frame.split_at(12);
    let cipher = Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(key));
    let nonce = Nonce::from_slice(nonce_bytes);
    cipher
        .decrypt(nonce, ct)
        .map_err(|_| "authentication tag mismatch".to_string())
}

pub fn build_qr_uri(ip: &str, port: u16, pin: &str, key_hex: &str, snr_id: &str) -> String {
    format!(
        "sonora://pair?v={SYNC_VERSION}&ip={}&port={port}&pin={}&key={}&id={}",
        urlencoding::encode(ip),
        urlencoding::encode(pin),
        urlencoding::encode(key_hex),
        urlencoding::encode(snr_id),
    )
}

pub fn new_pairing_bundle(ip: &str, port: u16, snr_id: &str) -> PairingBundle {
    let pin = generate_pin();
    let key_hex = random_hex(32);
    let expires_at = now_secs() + PAIR_TTL_SECS;
    let qr_uri = build_qr_uri(ip, port, &pin, &key_hex, snr_id);
    PairingBundle {
        ip: ip.to_string(),
        port,
        pin,
        key_hex,
        snr_id: snr_id.to_string(),
        expires_at,
        attempts_left: MAX_PAIR_ATTEMPTS,
        qr_uri,
    }
}

/// Renders a crisp RGBA QR code PNG buffer for display in `iced::widget::image`.
pub fn render_qr_png(uri: &str, size_px: u32) -> Option<Vec<u8>> {
    let code = QrCode::new(uri.as_bytes()).ok()?;
    let quiet = 4u32;
    let module_count = code.width() as u32;
    let total_modules = module_count + quiet * 2;
    let scale = (size_px / total_modules).max(2);
    let dim = total_modules * scale;
    let mut img = image::RgbaImage::from_pixel(dim, dim, image::Rgba([255, 255, 255, 255]));
    for y in 0..module_count {
        for x in 0..module_count {
            if code[(x as usize, y as usize)] == QrColor::Dark {
                let px0 = (x + quiet) * scale;
                let py0 = (y + quiet) * scale;
                for dy in 0..scale {
                    for dx in 0..scale {
                        img.put_pixel(px0 + dx, py0 + dy, image::Rgba([16, 20, 20, 255]));
                    }
                }
            }
        }
    }
    let mut buf = Vec::new();
    let mut cursor = std::io::Cursor::new(&mut buf);
    img.write_to(&mut cursor, image::ImageFormat::Png).ok()?;
    Some(buf)
}

pub fn build_discovery_reply(snr_id: &str, host_name: &str, sync_port: u16) -> Vec<u8> {
    let payload = serde_json::json!({
        "type": "sonora_here",
        "v": SYNC_VERSION,
        "snr_id": snr_id,
        "port": sync_port,
        "name": host_name.chars().take(64).collect::<String>(),
    });
    serde_json::to_vec(&payload).unwrap_or_default()
}

pub fn format_pin_display(pin: &str) -> String {
    if pin.len() == 6 {
        format!("{} {}", &pin[..3], &pin[3..])
    } else {
        pin.to_string()
    }
}

async fn read_len_prefixed(stream: &mut TcpStream) -> Result<Vec<u8>, String> {
    let mut len_buf = [0u8; 4];
    stream
        .read_exact(&mut len_buf)
        .await
        .map_err(|e| e.to_string())?;
    let len = u32::from_be_bytes(len_buf) as usize;
    if len == 0 || len > MAX_FRAME_BYTES {
        return Err("invalid frame length".to_string());
    }
    let mut data = vec![0u8; len];
    stream
        .read_exact(&mut data)
        .await
        .map_err(|e| e.to_string())?;
    Ok(data)
}

async fn write_len_prefixed(stream: &mut TcpStream, data: &[u8]) -> Result<(), String> {
    if data.len() > MAX_FRAME_BYTES {
        return Err("outbound frame exceeds limit".to_string());
    }
    let len = data.len() as u32;
    tokio::time::timeout(Duration::from_secs(5), async {
        stream
            .write_all(&len.to_be_bytes())
            .await
            .map_err(|e| e.to_string())?;
        stream.write_all(data).await.map_err(|e| e.to_string())?;
        stream.flush().await.map_err(|e| e.to_string())
    })
    .await
    .map_err(|_| "write timeout".to_string())?
}

pub struct SyncServerState {
    pub bundle: Mutex<PairingBundle>,
    pub db: Arc<Mutex<Database>>,
    pub host_name: String,
    pub host_snr_id: String,
    pub snapshot: Mutex<PlayerSnapshot>,
    pub cmd_queue: Mutex<Vec<RemoteControlCmd>>,
    pub android_cmd_queue: Mutex<Vec<AndroidQueuedCmd>>,
    pub seen_nonces: Mutex<HashMap<(String, String), i64>>,
}

impl SyncServerState {
    /// Rejects replayed `(peer_id, nonce)` pairs within the ±30s timestamp window.
    fn record_nonce(&self, peer_id: &str, nonce: &str, ts_ms: i64) -> bool {
        if nonce.trim().is_empty() || nonce.len() > 64 {
            return false;
        }
        let now = now_ms();
        let mut seen = self.seen_nonces.lock().unwrap_or_else(|e| e.into_inner());
        seen.retain(|_, exp| *exp >= now);
        let key = (peer_id.to_string(), nonce.to_string());
        if seen.contains_key(&key) {
            return false;
        }
        if seen.len() >= MAX_SEEN_NONCES {
            if let Some(oldest_key) = seen
                .iter()
                .min_by_key(|(_, exp)| **exp)
                .map(|(k, _)| k.clone())
            {
                seen.remove(&oldest_key);
            }
        }
        seen.insert(key, ts_ms + MAX_CLOCK_SKEW_MS);
        true
    }

    pub fn clear_commands(&self) {
        if let Ok(mut q) = self.cmd_queue.lock() {
            q.clear();
        }
    }
    pub fn update_snapshot(&self, snap: PlayerSnapshot) {
        if let Ok(mut guard) = self.snapshot.lock() {
            *guard = snap;
        }
    }

    pub fn current_snapshot(&self) -> PlayerSnapshot {
        self.snapshot
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn drain_commands(&self) -> Vec<RemoteControlCmd> {
        let mut q = self.cmd_queue.lock().unwrap_or_else(|e| e.into_inner());
        std::mem::take(&mut *q)
    }

    pub fn handle_player_cmd(
        &self,
        peer_id: &str,
        cmd: &str,
        position_ms: Option<u64>,
        ts_ms: i64,
        nonce: &str,
        mac_hex: &str,
    ) -> Result<SyncMessage, String> {
        let token_hex = self
            .db
            .lock()
            .ok()
            .and_then(|db| db.list_sync_peers().ok())
            .and_then(|peers| peers.into_iter().find(|p| p.peer_id == peer_id))
            .map(|p| p.token_hex)
            .ok_or_else(|| "Unknown or revoked peer".to_string())?;
        if !verify_auth_mac(&token_hex, nonce, ts_ms, mac_hex) {
            return Err("Invalid HMAC or expired timestamp".to_string());
        }
        if !self.record_nonce(peer_id, nonce, ts_ms) {
            return Err("Replayed nonce rejected".to_string());
        }
        if let Some(parsed) = parse_remote_cmd(cmd, position_ms) {
            let mut q = self.cmd_queue.lock().unwrap_or_else(|e| e.into_inner());
            if q.len() >= MAX_CMD_QUEUE_LEN {
                q.remove(0);
            }
            q.push(parsed);
        }
        let s = self.current_snapshot();
        Ok(SyncMessage::PlayerState {
            title: s.title,
            artist: s.artist,
            position_ms: s.position_ms,
            duration_ms: s.duration_ms,
            is_playing: s.is_playing,
        })
    }

    pub fn queue_android_cmd(&self, cmd: String, position_ms: Option<u64>) {
        let mut q = self
            .android_cmd_queue
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        if q.len() >= MAX_CMD_QUEUE_LEN {
            q.remove(0);
        }
        q.push(AndroidQueuedCmd { cmd, position_ms });
    }

    pub fn handle_poll_android_cmds(
        &self,
        peer_id: &str,
        ts_ms: i64,
        nonce: &str,
        mac_hex: &str,
    ) -> Result<SyncMessage, String> {
        let token_hex = self
            .db
            .lock()
            .ok()
            .and_then(|db| db.list_sync_peers().ok())
            .and_then(|peers| peers.into_iter().find(|p| p.peer_id == peer_id))
            .map(|p| p.token_hex)
            .ok_or_else(|| "Unknown or revoked peer".to_string())?;
        if !verify_auth_mac(&token_hex, nonce, ts_ms, mac_hex) {
            return Err("Invalid HMAC or expired timestamp".to_string());
        }
        if !self.record_nonce(peer_id, nonce, ts_ms) {
            return Err("Replayed nonce rejected".to_string());
        }
        let mut q = self
            .android_cmd_queue
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let cmds = std::mem::take(&mut *q);
        Ok(SyncMessage::AndroidCmdBatch { cmds })
    }

    pub fn handle_sync_pull(
        &self,
        peer_id: &str,
        ts_ms: i64,
        nonce: &str,
        mac_hex: &str,
    ) -> Result<SyncMessage, String> {
        let db = self.db.lock().map_err(|_| "DB lock error".to_string())?;
        let token_hex = db
            .list_sync_peers()
            .ok()
            .and_then(|peers| peers.into_iter().find(|p| p.peer_id == peer_id))
            .map(|p| p.token_hex)
            .ok_or_else(|| "Unknown or revoked peer".to_string())?;
        if !verify_auth_mac(&token_hex, nonce, ts_ms, mac_hex) {
            return Err("Invalid HMAC or expired timestamp".to_string());
        }
        if !self.record_nonce(peer_id, nonce, ts_ms) {
            return Err("Replayed nonce rejected".to_string());
        }
        let liked_tracks = db
            .list_tracks(None, true)
            .unwrap_or_default()
            .into_iter()
            .take(500)
            .map(|t| SyncLikedTrackDto {
                id: t.id,
                title: t.title,
                artist: t.artist,
                duration_ms: t.duration_ms,
            })
            .collect();
        let playlists = db
            .list_playlists()
            .unwrap_or_default()
            .into_iter()
            .take(100)
            .map(|pl| {
                let track_ids = db
                    .list_playlist_entries(pl.id)
                    .unwrap_or_default()
                    .into_iter()
                    .take(500)
                    .map(|e| e.track.id)
                    .collect();
                SyncPlaylistDto {
                    name: pl.name,
                    track_ids,
                }
            })
            .collect();
        Ok(SyncMessage::SyncSnapshot {
            liked_tracks,
            playlists,
        })
    }
    pub fn regenerate_bundle(&self) -> PairingBundle {
        let mut b = self.bundle.lock().unwrap_or_else(|e| e.into_inner());
        let next = new_pairing_bundle(&b.ip, b.port, &self.host_snr_id);
        *b = next.clone();
        next
    }

    pub fn current_bundle(&self) -> PairingBundle {
        self.bundle.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    /// Processes a decrypted pairing request and enforces TTL, attempt limit,
    /// and constant-time PIN comparison.
    pub fn handle_pair_req(
        &self,
        pin: &str,
        device_name: &str,
        snr_id: &str,
        platform: &str,
        ts_ms: i64,
    ) -> SyncMessage {
        if (now_ms() - ts_ms).abs() > MAX_CLOCK_SKEW_MS {
            return SyncMessage::PairErr {
                reason: "Clock skew too large".to_string(),
            };
        }
        let mut b = self.bundle.lock().unwrap_or_else(|e| e.into_inner());
        if now_secs() > b.expires_at {
            let ip = b.ip.clone();
            let port = b.port;
            *b = new_pairing_bundle(&ip, port, &self.host_snr_id);
            return SyncMessage::PairErr {
                reason: "PIN expired; regenerated QR".to_string(),
            };
        }
        if !constant_time_eq(b.pin.trim().as_bytes(), pin.trim().as_bytes()) {
            b.attempts_left = b.attempts_left.saturating_sub(1);
            if b.attempts_left == 0 {
                let ip = b.ip.clone();
                let port = b.port;
                *b = new_pairing_bundle(&ip, port, &self.host_snr_id);
                return SyncMessage::PairErr {
                    reason: "Too many failed attempts; regenerated QR".to_string(),
                };
            }
            return SyncMessage::PairErr {
                reason: "Invalid PIN".to_string(),
            };
        }
        let peer_id = format!("peer_{}", random_hex(8));
        let token_hex = random_hex(32);
        let now = now_secs();
        let peer = SyncPeerRecord {
            peer_id: peer_id.clone(),
            device_name: device_name.trim().chars().take(64).collect(),
            snr_id: snr_id.trim().chars().take(32).collect(),
            platform: platform.trim().chars().take(24).collect(),
            token_hex: token_hex.clone(),
            paired_at: now,
            last_seen_at: now,
        };
        // Rotate pairing bundle after every successful pair (one-time PIN).
        let ip = b.ip.clone();
        let port = b.port;
        *b = new_pairing_bundle(&ip, port, &self.host_snr_id);
        drop(b);

        if let Ok(db) = self.db.lock() {
            if let Err(e) = db.upsert_sync_peer(&peer) {
                return SyncMessage::PairErr {
                    reason: format!("DB error: {e}"),
                };
            }
        }
        SyncMessage::PairOk {
            peer_id,
            device_token: token_hex,
            host_name: self.host_name.clone(),
            host_snr_id: self.host_snr_id.clone(),
        }
    }
}

pub struct RunningSyncServer {
    pub state: Arc<SyncServerState>,
    shutdown_tx: watch::Sender<bool>,
}

impl RunningSyncServer {
    pub async fn start(
        db: Arc<Mutex<Database>>,
        host_name: String,
        host_snr_id: String,
    ) -> Result<Self, String> {
        let lan_ip = detect_lan_ip().ok_or_else(|| {
            "No private LAN IP found (connect to Wi-Fi or hotspot)".to_string()
        })?;
        let bind_addr = SocketAddr::new(lan_ip, DEFAULT_SYNC_PORT);
        let listener = match TcpListener::bind(bind_addr).await {
            Ok(l) => l,
            Err(_) => TcpListener::bind(SocketAddr::new(lan_ip, 0))
                .await
                .map_err(|e| format!("Failed to bind sync port: {e}"))?,
        };
        let port = listener
            .local_addr()
            .map_err(|e| format!("Failed to read sync port: {e}"))?
            .port();
        let ip_str = lan_ip.to_string();
        let discovery_reply = build_discovery_reply(&host_snr_id, &host_name, port);
        let bundle = new_pairing_bundle(&ip_str, port, &host_snr_id);
        let state = Arc::new(SyncServerState {
            bundle: Mutex::new(bundle),
            db,
            host_name,
            host_snr_id,
            snapshot: Mutex::new(PlayerSnapshot::default()),
            cmd_queue: Mutex::new(Vec::new()),
            android_cmd_queue: Mutex::new(Vec::new()),
            seen_nonces: Mutex::new(HashMap::new()),
        });
        let (shutdown_tx, mut shutdown_rx) = watch::channel(false);
        let mut discovery_shutdown_rx = shutdown_rx.clone();
        let srv_state = Arc::clone(&state);
        let conn_sem = Arc::new(Semaphore::new(MAX_CONCURRENT_CONNS));

        // Optional non-sensitive UDP LAN discovery responder (zero secrets broadcast).
        tokio::spawn(async move {
            let Ok(udp) = tokio::net::UdpSocket::bind(SocketAddr::new(
                IpAddr::V4(std::net::Ipv4Addr::UNSPECIFIED),
                DEFAULT_DISCOVERY_PORT,
            ))
            .await
            else {
                return;
            };
            let _ = udp.set_broadcast(true);
            let mut buf = [0u8; 64];
            loop {
                tokio::select! {
                    _ = discovery_shutdown_rx.changed() => {
                        if *discovery_shutdown_rx.borrow() {
                            break;
                        }
                    }
                    res = udp.recv_from(&mut buf) => {
                        let Ok((n, src)) = res else {
                            continue;
                        };
                        if !is_private_lan_ip(src.ip()) {
                            continue;
                        }
                        if &buf[..n] == DISCOVERY_PROBE {
                            let _ = udp.send_to(&discovery_reply, src).await;
                        }
                    }
                }
            }
        });

        tokio::spawn(async move {
            loop {
                tokio::select! {
                    _ = shutdown_rx.changed() => {
                        if *shutdown_rx.borrow() {
                            break;
                        }
                    }
                    accepted = listener.accept() => {
                        let Ok((stream, addr)) = accepted else {
                            continue;
                        };
                        if !is_private_lan_ip(addr.ip()) {
                            continue;
                        }
                        let Ok(permit) = Arc::clone(&conn_sem).try_acquire_owned() else {
                            drop(stream);
                            continue;
                        };
                        let st = Arc::clone(&srv_state);
                        tokio::spawn(async move {
                            let _permit = permit;
                            let _ = handle_connection(stream, st).await;
                        });
                    }
                }
            }
        });

        Ok(Self { state, shutdown_tx })
    }

    pub fn stop(&self) {
        let _ = self.shutdown_tx.send(true);
    }
}

impl Drop for RunningSyncServer {
    fn drop(&mut self) {
        self.stop();
    }
}

async fn handle_connection(mut stream: TcpStream, state: Arc<SyncServerState>) -> Result<(), String> {
    let raw = tokio::time::timeout(Duration::from_secs(10), read_len_prefixed(&mut stream))
        .await
        .map_err(|_| "timeout".to_string())??;

    // 1. Try active QR pairing key first (for pair_req / ping).
    let pair_key_hex = state.current_bundle().key_hex;
    if let Some(pair_key) = derive_key(&pair_key_hex) {
        if let Ok(plain) = decrypt_frame(&pair_key, &raw) {
            let msg: SyncMessage = serde_json::from_slice(&plain).map_err(|e| e.to_string())?;
            let reply = match msg {
                SyncMessage::PairReq {
                    pin,
                    device_name,
                    snr_id,
                    platform,
                    ts_ms,
                } => state.handle_pair_req(&pin, &device_name, &snr_id, &platform, ts_ms),
                SyncMessage::Ping { ts_ms, seq } => SyncMessage::Pong { ts_ms, seq },
                _ => SyncMessage::PairErr {
                    reason: "Expected pair_req".to_string(),
                },
            };
            let reply_bytes = serde_json::to_vec(&reply).map_err(|e| e.to_string())?;
            let encrypted = encrypt_frame(&pair_key, &reply_bytes)?;
            return write_len_prefixed(&mut stream, &encrypted).await;
        }
    }

    // 2. Otherwise try trusted peer device_token keys (bounded to MAX_TRUSTED_PEERS).
    let peers: Vec<SyncPeerRecord> = state
        .db
        .lock()
        .ok()
        .and_then(|db| db.list_sync_peers().ok())
        .unwrap_or_default()
        .into_iter()
        .take(MAX_TRUSTED_PEERS)
        .collect();
    for peer in peers {
        let Some(key) = derive_key(&peer.token_hex) else {
            continue;
        };
        let Ok(plain) = decrypt_frame(&key, &raw) else {
            continue;
        };
        let msg: SyncMessage = serde_json::from_slice(&plain).map_err(|e| e.to_string())?;
        let reply = match msg {
            SyncMessage::PlayerCmd {
                peer_id,
                cmd,
                position_ms,
                ts_ms,
                nonce,
                mac_hex,
            } => {
                if peer_id != peer.peer_id {
                    SyncMessage::AuthErr {
                        reason: "Peer ID mismatch".to_string(),
                    }
                } else {
                    match state.handle_player_cmd(
                        &peer_id,
                        &cmd,
                        position_ms,
                        ts_ms,
                        &nonce,
                        &mac_hex,
                    ) {
                        Ok(m) => m,
                        Err(reason) => SyncMessage::AuthErr { reason },
                    }
                }
            }
            SyncMessage::SyncPull {
                peer_id,
                ts_ms,
                nonce,
                mac_hex,
            } => {
                if peer_id != peer.peer_id {
                    SyncMessage::AuthErr {
                        reason: "Peer ID mismatch".to_string(),
                    }
                } else {
                    match state.handle_sync_pull(&peer_id, ts_ms, &nonce, &mac_hex) {
                        Ok(m) => m,
                        Err(reason) => SyncMessage::AuthErr { reason },
                    }
                }
            }
            SyncMessage::PollAndroidCmds {
                peer_id,
                ts_ms,
                nonce,
                mac_hex,
            } => {
                if peer_id != peer.peer_id {
                    SyncMessage::AuthErr {
                        reason: "Peer ID mismatch".to_string(),
                    }
                } else {
                    match state.handle_poll_android_cmds(&peer_id, ts_ms, &nonce, &mac_hex) {
                        Ok(m) => m,
                        Err(reason) => SyncMessage::AuthErr { reason },
                    }
                }
            }
            SyncMessage::Ping { ts_ms, seq } => SyncMessage::Pong { ts_ms, seq },
            _ => SyncMessage::AuthErr {
                reason: "Unsupported peer command".to_string(),
            },
        };
        let reply_bytes = serde_json::to_vec(&reply).map_err(|e| e.to_string())?;
        let encrypted = encrypt_frame(&key, &reply_bytes)?;
        return write_len_prefixed(&mut stream, &encrypted).await;
    }

    Err("unauthenticated frame".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_public_ips_and_allows_rfc1918() {
        assert!(is_private_lan_ip("192.168.1.12".parse().unwrap()));
        assert!(is_private_lan_ip("10.0.0.5".parse().unwrap()));
        assert!(is_private_lan_ip("172.16.0.1".parse().unwrap()));
        assert!(is_private_lan_ip("fe80::1".parse().unwrap()));
        assert!(!is_private_lan_ip("8.8.8.8".parse().unwrap()));
        assert!(!is_private_lan_ip("172.32.0.1".parse().unwrap()));
        assert!(!is_private_lan_ip("1.1.1.1".parse().unwrap()));
    }

    #[test]
    fn aes_gcm_roundtrip_and_tamper_detection() {
        let key_hex = random_hex(32);
        let key = derive_key(&key_hex).unwrap();
        let payload = br#"{"type":"pair_req","pin":"849201"}"#;
        let enc = encrypt_frame(&key, payload).unwrap();
        assert_ne!(&enc[12..], payload);
        let dec = decrypt_frame(&key, &enc).unwrap();
        assert_eq!(dec, payload);

        let mut tampered = enc.clone();
        let last = tampered.len() - 1;
        tampered[last] ^= 0x55;
        assert!(decrypt_frame(&key, &tampered).is_err());
    }

    #[test]
    fn hmac_auth_and_pairing_attempt_limit() {
        let token = random_hex(32);
        let nonce = random_hex(12);
        let ts = now_ms();
        let mac = compute_auth_mac(&token, &nonce, ts).unwrap();
        assert!(verify_auth_mac(&token, &nonce, ts, &mac));
        assert!(!verify_auth_mac(&token, &nonce, ts - 60_000, &mac));

        let db = Arc::new(Mutex::new(Database::open_in_memory().unwrap()));
        let bundle = new_pairing_bundle("192.168.1.10", 54321, "SNR-HOST01");
        let pin = bundle.pin.clone();
        let state = SyncServerState {
            bundle: Mutex::new(bundle),
            db: Arc::clone(&db),
            host_name: "Test PC".to_string(),
            host_snr_id: "SNR-HOST01".to_string(),
            snapshot: Mutex::new(PlayerSnapshot::default()),
            cmd_queue: Mutex::new(Vec::new()),
            android_cmd_queue: Mutex::new(Vec::new()),
            seen_nonces: Mutex::new(HashMap::new()),
        };

        let bad = state.handle_pair_req("000000", "Phone", "SNR-1", "android", now_ms());
        assert!(matches!(bad, SyncMessage::PairErr { .. }));

        let ok = state.handle_pair_req(&pin, "Realme", "SNR-PHONE", "android", now_ms());
        assert!(matches!(ok, SyncMessage::PairOk { .. }));

        // PIN rotated after success — reusing it must fail.
        let reuse = state.handle_pair_req(&pin, "Evil", "SNR-X", "android", now_ms());
        assert!(matches!(reuse, SyncMessage::PairErr { .. }));

        let peers = db.lock().unwrap().list_sync_peers().unwrap();
        assert_eq!(peers.len(), 1);
        assert_eq!(peers[0].device_name, "Realme");

        // Remote command requires valid HMAC from a non-revoked peer.
        let p = &peers[0];
        let cmd_nonce = random_hex(12);
        let cmd_ts = now_ms();
        let cmd_mac = compute_auth_mac(&p.token_hex, &cmd_nonce, cmd_ts).unwrap();
        let ok_cmd = state.handle_player_cmd(
            &p.peer_id,
            "toggle",
            None,
            cmd_ts,
            &cmd_nonce,
            &cmd_mac,
        );
        assert!(matches!(ok_cmd, Ok(SyncMessage::PlayerState { .. })));
        assert_eq!(state.drain_commands(), vec![RemoteControlCmd::TogglePlay]);

        let bad_cmd = state.handle_player_cmd(
            &p.peer_id,
            "pause",
            None,
            cmd_ts,
            &cmd_nonce,
            "00".repeat(32).as_str(),
        );
        assert!(bad_cmd.is_err());

        // Replaying the same nonce must be rejected.
        let replay_cmd = state.handle_player_cmd(
            &p.peer_id,
            "toggle",
            None,
            cmd_ts,
            &cmd_nonce,
            &cmd_mac,
        );
        assert!(replay_cmd.is_err());

        // Sync pull with fresh nonce succeeds; bad HMAC fails.
        let pull_nonce = random_hex(12);
        let pull_ts = now_ms();
        let pull_mac = compute_auth_mac(&p.token_hex, &pull_nonce, pull_ts).unwrap();
        let pull_ok = state.handle_sync_pull(&p.peer_id, pull_ts, &pull_nonce, &pull_mac);
        assert!(matches!(pull_ok, Ok(SyncMessage::SyncSnapshot { .. })));
        let pull_bad = state.handle_sync_pull(&p.peer_id, pull_ts, &pull_nonce, "ff".repeat(32).as_str());
        assert!(pull_bad.is_err());
    }

    #[test]
    fn renders_valid_qr_png_and_uri() {
        let uri = build_qr_uri("192.168.1.12", 54321, "849201", &random_hex(32), "SNR-ABC");
        assert!(uri.starts_with("sonora://pair?v=1&ip=192.168.1.12&port=54321&pin=849201"));
        let png = render_qr_png(&uri, 220).expect("qr png");
        assert!(png.starts_with(b"\x89PNG"));
    }

    #[test]
    fn discovery_reply_contains_no_secrets() {
        let raw = build_discovery_reply("SNR-HOST01", "Omarchy", 54321);
        let s = String::from_utf8(raw).unwrap();
        assert!(s.contains("\"sonora_here\""));
        assert!(s.contains("\"SNR-HOST01\""));
        assert!(s.contains("54321"));
        assert!(!s.contains("token"));
        assert!(!s.contains("pin"));
        assert!(!s.contains("key"));
    }
}
