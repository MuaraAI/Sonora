use serde_json::{json, Value};
use std::io::{Read, Write};
use std::sync::{Arc, Condvar, Mutex};
use std::thread;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

pub const DISCORD_APP_ID: &str = "1587483514498973758";
const SONORA_SITE_URL: &str = "https://sonora.muaraai.com";

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PresenceTrack {
    pub title: String,
    pub artist: String,
    pub artwork_url: Option<String>,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub is_playing: bool,
}

struct RpcShared {
    enabled: bool,
    current: Option<PresenceTrack>,
    dirty: bool,
    shutdown: bool,
}

#[derive(Clone)]
pub struct DiscordRpc {
    shared: Arc<(Mutex<RpcShared>, Condvar)>,
}

impl DiscordRpc {
    pub fn spawn(initial_enabled: bool) -> Self {
        let shared = Arc::new((
            Mutex::new(RpcShared {
                enabled: initial_enabled,
                current: None,
                dirty: false,
                shutdown: false,
            }),
            Condvar::new(),
        ));
        let bg = Arc::clone(&shared);
        thread::Builder::new()
            .name("sonora-discord-rpc".to_string())
            .spawn(move || {
                let mut conn: Option<IpcStream> = None;
                let mut last_sent: Option<(String, String, bool, u64)> = None;
                let mut nonce: u64 = 1;
                let mut backoff = Duration::from_secs(0);

                loop {
                    let (enabled, track_opt, shutdown) = {
                        let (lock, cv) = &*bg;
                        let Ok(mut guard) = lock.lock() else {
                            break;
                        };
                        if !guard.dirty && !guard.shutdown {
                            let wait = if guard.enabled && conn.is_none() && guard.current.is_some() {
                                backoff.min(Duration::from_secs(15)).max(Duration::from_secs(1))
                            } else {
                                Duration::from_secs(5)
                            };
                            if let Ok((g, _)) = cv.wait_timeout(guard, wait) {
                                guard = g;
                            } else {
                                break;
                            }
                        }
                        guard.dirty = false;
                        (guard.enabled, guard.current.clone(), guard.shutdown)
                    };

                    if shutdown {
                        if let Some(ref mut s) = conn {
                            let _ = send_activity(s, None, &mut nonce);
                        }
                        break;
                    }
                    if !enabled {
                        if let Some(ref mut s) = conn {
                            let _ = send_activity(s, None, &mut nonce);
                        }
                        conn = None;
                        last_sent = None;
                        continue;
                    }
                    let Some(track) = track_opt else {
                        if last_sent.is_some() {
                            if let Some(ref mut s) = conn {
                                if send_activity(s, None, &mut nonce).is_err() {
                                    conn = None;
                                }
                            }
                            last_sent = None;
                        }
                        continue;
                    };

                    if !track.is_playing {
                        if last_sent.as_ref().map(|x| x.2) != Some(false) {
                            last_sent = Some((track.title.clone(), track.artist.clone(), false, 0));
                            if let Some(ref mut s) = conn {
                                if send_activity(s, None, &mut nonce).is_err() {
                                    conn = None;
                                }
                            }
                        }
                        continue;
                    }

                    let now_sec = SystemTime::now()
                        .duration_since(UNIX_EPOCH)
                        .map(|d| d.as_secs())
                        .unwrap_or(0);
                    let start_sec = now_sec.saturating_sub(track.position_ms / 1000);

                    let should_send = match &last_sent {
                        None => true,
                        Some((t, a, playing, prev_start)) => {
                            !*playing
                                || t != &track.title
                                || a != &track.artist
                                || start_sec.abs_diff(*prev_start) > 3
                        }
                    };
                    if !should_send && conn.is_some() {
                        continue;
                    }

                    if conn.is_none() {
                        match connect_and_handshake(DISCORD_APP_ID) {
                            Some(s) => {
                                conn = Some(s);
                                backoff = Duration::from_secs(0);
                            }
                            None => {
                                backoff = if backoff.is_zero() {
                                    Duration::from_secs(5)
                                } else {
                                    (backoff * 2).min(Duration::from_secs(30))
                                };
                                continue;
                            }
                        }
                    }

                    let payload = build_activity_json(&track, now_sec);
                    if let Some(ref mut s) = conn {
                        if send_activity(s, Some(payload), &mut nonce).is_ok() {
                            last_sent = Some((
                                track.title.clone(),
                                track.artist.clone(),
                                true,
                                start_sec,
                            ));
                        } else {
                            conn = None;
                            last_sent = None;
                        }
                    }
                }
            })
            .ok();

        Self { shared }
    }

    pub fn set_enabled(&self, enabled: bool) {
        let (lock, cv) = &*self.shared;
        if let Ok(mut g) = lock.lock() {
            g.enabled = enabled;
            g.dirty = true;
            cv.notify_one();
        }
    }

    pub fn update(&self, track: PresenceTrack) {
        let (lock, cv) = &*self.shared;
        if let Ok(mut g) = lock.lock() {
            let changed = g.current.as_ref().map(|c| {
                c.title != track.title
                    || c.artist != track.artist
                    || c.is_playing != track.is_playing
                    || c.position_ms.abs_diff(track.position_ms) > 3000
            }).unwrap_or(true);
            g.current = Some(track);
            if changed {
                g.dirty = true;
                cv.notify_one();
            }
        }
    }

    pub fn clear(&self) {
        let (lock, cv) = &*self.shared;
        if let Ok(mut g) = lock.lock() {
            if g.current.is_some() {
                g.current = None;
                g.dirty = true;
                cv.notify_one();
            }
        }
    }
}

impl Drop for DiscordRpc {
    fn drop(&mut self) {
        if Arc::strong_count(&self.shared) == 2 {
            let (lock, cv) = &*self.shared;
            if let Ok(mut g) = lock.lock() {
                g.shutdown = true;
                cv.notify_one();
            }
        }
    }
}

pub fn build_activity_json(track: &PresenceTrack, now_sec: u64) -> Value {
    let start_sec = now_sec.saturating_sub(track.position_ms / 1000);
    let mut activity = json!({
        "type": 2,
        "name": "Sonora",
        "details": clip_rpc(&track.title, 128),
        "state": clip_rpc(&track.artist, 128),
        "assets": {
            "large_text": "Sonora",
        },
        "buttons": [
            { "label": "Get Sonora", "url": SONORA_SITE_URL }
        ]
    });

    if track.duration_ms > 0 {
        let remaining_sec = track.duration_ms.saturating_sub(track.position_ms) / 1000;
        let end_sec = now_sec.saturating_add(remaining_sec);
        activity["timestamps"] = json!({
            "start": start_sec,
            "end": end_sec,
        });
    } else {
        activity["timestamps"] = json!({ "start": start_sec });
    }

    // Never leak local file:// paths or arbitrary HTTPS URLs to Discord
    if let Some(url) = track.artwork_url.as_deref() {
        if url.len() <= 256 && crate::remote::youtube::is_allowed_artwork_url(url) {
            activity["assets"]["large_image"] = json!(url);
        }
    }

    activity
}

pub fn encode_ipc_frame(opcode: u32, payload: &Value) -> Vec<u8> {
    let body = serde_json::to_vec(payload).unwrap_or_default();
    let mut buf = Vec::with_capacity(8 + body.len());
    buf.extend_from_slice(&opcode.to_le_bytes());
    buf.extend_from_slice(&(body.len() as u32).to_le_bytes());
    buf.extend_from_slice(&body);
    buf
}

fn send_activity(stream: &mut IpcStream, activity: Option<Value>, nonce: &mut u64) -> std::io::Result<()> {
    let n = *nonce;
    *nonce = nonce.wrapping_add(1);
    let frame = json!({
        "cmd": "SET_ACTIVITY",
        "args": {
            "pid": std::process::id(),
            "activity": activity,
        },
        "nonce": n.to_string(),
    });
    let bytes = encode_ipc_frame(1, &frame);
    stream.write_all(&bytes)?;
    drain_reply(stream);
    Ok(())
}

fn connect_and_handshake(client_id: &str) -> Option<IpcStream> {
    let mut stream = IpcStream::connect()?;
    let handshake = json!({ "v": 1, "client_id": client_id });
    let bytes = encode_ipc_frame(0, &handshake);
    stream.write_all(&bytes).ok()?;
    let mut hdr = [0u8; 8];
    stream.read_exact(&mut hdr).ok()?;
    let len = u32::from_le_bytes([hdr[4], hdr[5], hdr[6], hdr[7]]) as usize;
    if len > 65_536 {
        return None;
    }
    let mut body = vec![0u8; len];
    stream.read_exact(&mut body).ok()?;
    Some(stream)
}

fn drain_reply(stream: &mut IpcStream) {
    let mut hdr = [0u8; 8];
    if stream.read_exact(&mut hdr).is_ok() {
        let len = u32::from_le_bytes([hdr[4], hdr[5], hdr[6], hdr[7]]) as usize;
        if len <= 65_536 {
            let mut body = vec![0u8; len];
            let _ = stream.read_exact(&mut body);
        }
    }
}

fn clip_rpc(s: &str, max_chars: usize) -> String {
    let trimmed = s.trim();
    if trimmed.is_empty() {
        return "Sonora".to_string();
    }
    let count = trimmed.chars().count();
    if count == 1 {
        return format!("{trimmed} ");
    }
    if count <= max_chars {
        trimmed.to_string()
    } else {
        let mut out: String = trimmed.chars().take(max_chars.saturating_sub(1)).collect();
        out.push('…');
        out
    }
}

#[cfg(unix)]
struct IpcStream(std::os::unix::net::UnixStream);

#[cfg(unix)]
impl IpcStream {
    fn connect() -> Option<Self> {
        let mut roots = Vec::new();
        if let Ok(xdg) = std::env::var("XDG_RUNTIME_DIR") {
            if !xdg.trim().is_empty() {
                roots.push(xdg);
            }
        }
        if roots.is_empty() {
            for key in ["TMPDIR", "TMP", "TEMP"] {
                if let Ok(val) = std::env::var(key) {
                    if !val.trim().is_empty() {
                        roots.push(val);
                    }
                }
            }
            roots.push("/tmp".to_string());
        }

        let prefixes = [
            "",
            "/app/com.discordapp.Discord",
            "/snap.discord",
            "/.flatpak/com.discordapp.Discord/xdg-run",
        ];
        for root in roots {
            let base = root.trim_end_matches('/');
            for prefix in prefixes {
                for idx in 0..10 {
                    let path = format!("{base}{prefix}/discord-ipc-{idx}");
                    if let Ok(sock) = std::os::unix::net::UnixStream::connect(&path) {
                        let _ = sock.set_read_timeout(Some(Duration::from_millis(800)));
                        let _ = sock.set_write_timeout(Some(Duration::from_millis(800)));
                        return Some(Self(sock));
                    }
                }
            }
        }
        None
    }
}

#[cfg(unix)]
impl Read for IpcStream {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        self.0.read(buf)
    }
}

#[cfg(unix)]
impl Write for IpcStream {
    fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
        self.0.write(buf)
    }

    fn flush(&mut self) -> std::io::Result<()> {
        self.0.flush()
    }
}

#[cfg(windows)]
struct IpcStream(std::fs::File);

#[cfg(windows)]
impl IpcStream {
    fn connect() -> Option<Self> {
        for idx in 0..10 {
            let path = format!(r"\\.\pipe\discord-ipc-{idx}");
            if let Ok(file) = std::fs::OpenOptions::new().read(true).write(true).open(&path) {
                return Some(Self(file));
            }
        }
        None
    }
}

#[cfg(windows)]
impl Read for IpcStream {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        self.0.read(buf)
    }
}

#[cfg(windows)]
impl Write for IpcStream {
    fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
        self.0.write(buf)
    }

    fn flush(&mut self) -> std::io::Result<()> {
        self.0.flush()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_listening_activity_and_ipc_frame_safely() {
        let yt = PresenceTrack {
            title: "Satu Bulan".into(),
            artist: "Bernadya".into(),
            artwork_url: Some("https://i.ytimg.com/vi/abc/sddefault.jpg".into()),
            position_ms: 60_000,
            duration_ms: 200_000,
            is_playing: true,
        };
        let act = build_activity_json(&yt, 1_700_000_100);
        assert_eq!(act["type"], 2);
        assert_eq!(act["details"], "Satu Bulan");
        assert_eq!(act["state"], "Bernadya");
        assert_eq!(act["timestamps"]["start"], 1_700_000_040);
        assert_eq!(act["timestamps"]["end"], 1_700_000_240);
        assert_eq!(act["assets"]["large_image"], "https://i.ytimg.com/vi/abc/sddefault.jpg");

        let frame = encode_ipc_frame(1, &act);
        assert_eq!(&frame[..4], &1u32.to_le_bytes());
        let len = u32::from_le_bytes([frame[4], frame[5], frame[6], frame[7]]) as usize;
        assert_eq!(len, frame.len() - 8);

        let local = PresenceTrack {
            artwork_url: Some("file:///home/user/secret/cover.png".into()),
            ..yt
        };
        let local_act = build_activity_json(&local, 1_700_000_100);
        assert!(local_act["assets"].get("large_image").is_none());
    }
}
