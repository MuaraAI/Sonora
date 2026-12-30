use std::path::PathBuf;
use std::sync::{Arc, Mutex};

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::db::Database;

const MAX_IPC_LINE_BYTES: usize = 16 * 1024;
const MAX_IPC_CMD_QUEUE: usize = 16;

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct IpcSnapshot {
    pub title: String,
    pub artist: String,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub is_playing: bool,
    pub volume: f32,
    pub queue_len: usize,
    pub is_liked: bool,
    pub lyrics: Vec<String>,
    pub stats_total_ms: u64,
    pub stats_streak_days: u64,
    pub stats_date_range: String,
    pub stats_top_count: usize,
}

#[derive(Debug, Clone, PartialEq)]
pub enum IpcCommand {
    Play,
    Pause,
    Toggle,
    Next,
    Previous,
    Seek(u64),
    SetVolume(f32),
    ToggleLike,
    RefreshPlaylists,
    ForwardToAndroid {
        cmd: String,
        position_ms: Option<u64>,
    },
}

pub struct IpcState {
    db: Arc<Mutex<Database>>,
    snapshot: Mutex<IpcSnapshot>,
    cmd_queue: Mutex<Vec<IpcCommand>>,
}

impl IpcState {
    pub fn new(db: Arc<Mutex<Database>>) -> Self {
        Self {
            db,
            snapshot: Mutex::new(IpcSnapshot::default()),
            cmd_queue: Mutex::new(Vec::new()),
        }
    }

    pub fn update_snapshot(&self, snap: IpcSnapshot) {
        if let Ok(mut guard) = self.snapshot.lock() {
            *guard = snap;
        }
    }

    pub fn current_snapshot(&self) -> IpcSnapshot {
        self.snapshot
            .lock()
            .map(|g| g.clone())
            .unwrap_or_default()
    }

    pub fn drain_commands(&self) -> Vec<IpcCommand> {
        let mut q = self.cmd_queue.lock().unwrap_or_else(|e| e.into_inner());
        std::mem::take(&mut *q)
    }

    fn push_cmd(&self, cmd: IpcCommand) {
        let mut q = self.cmd_queue.lock().unwrap_or_else(|e| e.into_inner());
        if q.len() >= MAX_IPC_CMD_QUEUE {
            q.remove(0);
        }
        q.push(cmd);
    }

    pub fn handle_request(&self, req: &Value) -> Value {
        let cmd = req
            .get("cmd")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim()
            .to_lowercase();
        let target_android = req
            .get("target")
            .and_then(|v| v.as_str())
            .map(|t| t.eq_ignore_ascii_case("android"))
            .unwrap_or(false);

        if target_android {
            let norm = match cmd.as_str() {
                "play" | "pause" | "toggle" | "next" => Some(cmd.clone()),
                "play_pause" => Some("toggle".to_string()),
                "prev" | "previous" => Some("prev".to_string()),
                "seek" => Some("seek".to_string()),
                _ => None,
            };
            return match norm {
                Some(c) => {
                    let pos = if c == "seek" {
                        req.get("position_ms").and_then(|v| v.as_u64())
                    } else {
                        None
                    };
                    if c == "seek" && pos.is_none() {
                        return json!({ "ok": false, "error": "Missing numeric position_ms" });
                    }
                    self.push_cmd(IpcCommand::ForwardToAndroid {
                        cmd: c.clone(),
                        position_ms: pos,
                    });
                    json!({
                        "ok": true,
                        "data": { "target": "android", "queued": c, "position_ms": pos }
                    })
                }
                None => json!({ "ok": false, "error": format!("Unsupported android target command: {cmd}") }),
            };
        }

        match cmd.as_str() {
            "status" | "now_playing" => {
                let s = self.current_snapshot();
                json!({
                    "ok": true,
                    "data": {
                        "title": s.title,
                        "artist": s.artist,
                        "position_ms": s.position_ms,
                        "duration_ms": s.duration_ms,
                        "is_playing": s.is_playing,
                        "volume": (s.volume * 100.0).round() / 100.0,
                        "queue_len": s.queue_len,
                        "is_liked": s.is_liked,
                    }
                })
            }
            "play" => {
                self.push_cmd(IpcCommand::Play);
                json!({ "ok": true, "data": { "action": "play" } })
            }
            "pause" => {
                self.push_cmd(IpcCommand::Pause);
                json!({ "ok": true, "data": { "action": "pause" } })
            }
            "toggle" | "play_pause" => {
                self.push_cmd(IpcCommand::Toggle);
                json!({ "ok": true, "data": { "action": "toggle" } })
            }
            "next" => {
                self.push_cmd(IpcCommand::Next);
                json!({ "ok": true, "data": { "action": "next" } })
            }
            "prev" | "previous" => {
                self.push_cmd(IpcCommand::Previous);
                json!({ "ok": true, "data": { "action": "previous" } })
            }
            "seek" => match req.get("position_ms").and_then(|v| v.as_u64()) {
                Some(ms) => {
                    self.push_cmd(IpcCommand::Seek(ms));
                    json!({ "ok": true, "data": { "position_ms": ms } })
                }
                None => json!({ "ok": false, "error": "Missing numeric position_ms" }),
            },
            "volume" | "set_volume" => match req.get("level").and_then(|v| v.as_f64()) {
                Some(raw) => {
                    let normalized = normalize_volume(raw);
                    self.push_cmd(IpcCommand::SetVolume(normalized));
                    json!({ "ok": true, "data": { "volume": normalized } })
                }
                None => json!({ "ok": false, "error": "Missing numeric level (0-1 or 0-100)" }),
            },
            "like" | "toggle_like" => {
                self.push_cmd(IpcCommand::ToggleLike);
                json!({ "ok": true, "data": { "action": "toggle_like" } })
            }
            "playlists" | "list_playlists" => {
                let list = self
                    .db
                    .lock()
                    .ok()
                    .and_then(|db| db.list_playlists().ok())
                    .unwrap_or_default();
                let data: Vec<Value> = list
                    .into_iter()
                    .map(|p| {
                        json!({
                            "id": p.id,
                            "name": p.name,
                            "track_count": p.track_count,
                        })
                    })
                    .collect();
                json!({ "ok": true, "data": data })
            }
            "create_playlist" => {
                let name = req
                    .get("name")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .trim();
                if name.is_empty() || name.len() > 120 {
                    return json!({ "ok": false, "error": "Playlist name must be 1..120 chars" });
                }
                match self.db.lock().ok().and_then(|db| db.create_playlist(name).ok()) {
                    Some(id) => {
                        self.push_cmd(IpcCommand::RefreshPlaylists);
                        json!({ "ok": true, "data": { "id": id, "name": name } })
                    }
                    None => json!({ "ok": false, "error": "Failed to create playlist" }),
                }
            }
            "stats" | "get_stats" => {
                let s = self.current_snapshot();
                json!({
                    "ok": true,
                    "data": {
                        "total_ms": s.stats_total_ms,
                        "streak_days": s.stats_streak_days,
                        "date_range": s.stats_date_range,
                        "top_count": s.stats_top_count,
                    }
                })
            }
            "lyrics" | "get_lyrics" => {
                let s = self.current_snapshot();
                json!({
                    "ok": true,
                    "data": {
                        "title": s.title,
                        "artist": s.artist,
                        "lines": s.lyrics,
                    }
                })
            }
            _ => json!({ "ok": false, "error": format!("Unknown command: {cmd}") }),
        }
    }
}

pub fn normalize_volume(raw: f64) -> f32 {
    if !raw.is_finite() {
        return 1.0;
    }
    let val = if raw > 1.0 { raw / 100.0 } else { raw };
    val.clamp(0.0, 1.0) as f32
}

pub fn socket_path() -> PathBuf {
    if let Ok(dir) = std::env::var("XDG_RUNTIME_DIR") {
        let p = PathBuf::from(dir);
        if p.is_dir() {
            return p.join("sonora.sock");
        }
    }
    let user = std::env::var("USER").unwrap_or_else(|_| "user".to_string());
    let safe_user: String = user
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .collect();
    std::env::temp_dir().join(format!("sonora-{safe_user}.sock"))
}

#[cfg(unix)]
pub struct RunningIpcServer {
    pub state: Arc<IpcState>,
    stop: Arc<std::sync::atomic::AtomicBool>,
    path: PathBuf,
    handle: Option<std::thread::JoinHandle<()>>,
}

#[cfg(unix)]
impl RunningIpcServer {
    pub fn start(db: Arc<Mutex<Database>>) -> Result<Self, String> {
        use std::io::{BufRead, BufReader, Read, Write};
        use std::os::unix::fs::PermissionsExt;
        use std::os::unix::net::UnixListener;
        use std::sync::atomic::{AtomicBool, Ordering};
        use std::time::Duration;

        let path = socket_path();
        if path.exists() {
            if std::os::unix::net::UnixStream::connect(&path).is_ok() {
                return Err(format!("IPC socket already in use: {}", path.display()));
            }
            let _ = std::fs::remove_file(&path);
        }

        let listener =
            UnixListener::bind(&path).map_err(|e| format!("Failed to bind IPC socket: {e}"))?;
        std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o600))
            .map_err(|e| format!("Failed to restrict IPC socket permissions: {e}"))?;
        listener
            .set_nonblocking(true)
            .map_err(|e| format!("Failed to set IPC socket nonblocking: {e}"))?;

        let state = Arc::new(IpcState::new(db));
        let stop = Arc::new(AtomicBool::new(false));
        let state_bg = Arc::clone(&state);
        let stop_bg = Arc::clone(&stop);

        let handle = std::thread::Builder::new()
            .name("sonora-ipc".to_string())
            .spawn(move || {
                while !stop_bg.load(Ordering::Relaxed) {
                    match listener.accept() {
                        Ok((mut stream, _)) => {
                            let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
                            let _ = stream.set_write_timeout(Some(Duration::from_secs(3)));
                            let mut line = String::new();
                            let ok = BufReader::new(stream.try_clone().unwrap_or_else(|_| {
                                panic!("unix stream clone failed");
                            }))
                            .take(MAX_IPC_LINE_BYTES as u64)
                            .read_line(&mut line);
                            let resp = match ok {
                                Ok(0) => continue,
                                Ok(_) => match serde_json::from_str::<Value>(line.trim()) {
                                    Ok(req) => state_bg.handle_request(&req),
                                    Err(_) => json!({ "ok": false, "error": "Invalid JSON" }),
                                },
                                Err(_) => json!({ "ok": false, "error": "Read error" }),
                            };
                            if let Ok(mut bytes) = serde_json::to_vec(&resp) {
                                bytes.push(b'\n');
                                let _ = stream.write_all(&bytes);
                                let _ = stream.flush();
                            }
                        }
                        Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                            std::thread::sleep(Duration::from_millis(80));
                        }
                        Err(_) => {
                            std::thread::sleep(Duration::from_millis(120));
                        }
                    }
                }
            })
            .map_err(|e| format!("Failed to spawn IPC thread: {e}"))?;

        Ok(Self {
            state,
            stop,
            path,
            handle: Some(handle),
        })
    }

    pub fn stop(mut self) {
        self.shutdown();
    }

    fn shutdown(&mut self) {
        self.stop.store(true, std::sync::atomic::Ordering::Relaxed);
        if let Some(h) = self.handle.take() {
            let _ = h.join();
        }
        let _ = std::fs::remove_file(&self.path);
    }
}

#[cfg(unix)]
impl Drop for RunningIpcServer {
    fn drop(&mut self) {
        self.shutdown();
    }
}

#[cfg(not(unix))]
pub struct RunningIpcServer {
    pub state: Arc<IpcState>,
}

#[cfg(not(unix))]
impl RunningIpcServer {
    pub fn start(_db: Arc<Mutex<Database>>) -> Result<Self, String> {
        Err("Local IPC socket is currently supported on Linux and macOS only.".to_string())
    }

    pub fn stop(self) {}
}

#[cfg(unix)]
pub fn send_ipc_request(req: &Value) -> Result<Value, String> {
    use std::io::{BufRead, BufReader, Write};
    use std::os::unix::net::UnixStream;
    use std::time::Duration;

    let path = socket_path();
    let mut stream = UnixStream::connect(&path).map_err(|_| {
        format!(
            "Cannot reach Sonora at {}. Open Sonora and enable Settings → AI & CLI Control.",
            path.display()
        )
    })?;
    let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
    let _ = stream.set_write_timeout(Some(Duration::from_secs(3)));

    let mut payload = serde_json::to_vec(req).map_err(|e| e.to_string())?;
    payload.push(b'\n');
    stream.write_all(&payload).map_err(|e| e.to_string())?;
    stream.flush().map_err(|e| e.to_string())?;

    let mut line = String::new();
    BufReader::new(stream)
        .read_line(&mut line)
        .map_err(|e| e.to_string())?;
    serde_json::from_str(line.trim()).map_err(|e| format!("Invalid response: {e}"))
}

#[cfg(not(unix))]
pub fn send_ipc_request(_req: &Value) -> Result<Value, String> {
    Err("Local IPC socket is currently supported on Linux and macOS only.".to_string())
}

pub fn mcp_tools_list() -> Value {
    json!({
        "tools": [
            { "name": "sonora_status", "description": "Get currently playing track, playback position, volume, and queue length.", "inputSchema": { "type": "object", "properties": {} } },
            { "name": "sonora_play", "description": "Resume playback (desktop or paired android).", "inputSchema": { "type": "object", "properties": { "target": { "type": "string", "enum": ["desktop", "android"] } } } },
            { "name": "sonora_pause", "description": "Pause playback (desktop or paired android).", "inputSchema": { "type": "object", "properties": { "target": { "type": "string", "enum": ["desktop", "android"] } } } },
            { "name": "sonora_toggle", "description": "Toggle play/pause (desktop or paired android).", "inputSchema": { "type": "object", "properties": { "target": { "type": "string", "enum": ["desktop", "android"] } } } },
            { "name": "sonora_next", "description": "Skip to the next track (desktop or paired android).", "inputSchema": { "type": "object", "properties": { "target": { "type": "string", "enum": ["desktop", "android"] } } } },
            { "name": "sonora_previous", "description": "Go back to the previous track (desktop or paired android).", "inputSchema": { "type": "object", "properties": { "target": { "type": "string", "enum": ["desktop", "android"] } } } },
            { "name": "sonora_seek", "description": "Seek playback to position_ms (desktop or paired android).", "inputSchema": { "type": "object", "properties": { "position_ms": { "type": "integer", "minimum": 0 }, "target": { "type": "string", "enum": ["desktop", "android"] } }, "required": ["position_ms"] } },
            { "name": "sonora_set_volume", "description": "Set playback volume (0.0-1.0 or 0-100).", "inputSchema": { "type": "object", "properties": { "level": { "type": "number", "minimum": 0, "maximum": 100 } }, "required": ["level"] } },
            { "name": "sonora_toggle_like", "description": "Toggle like status on the current track.", "inputSchema": { "type": "object", "properties": {} } },
            { "name": "sonora_list_playlists", "description": "List saved playlists and their track counts.", "inputSchema": { "type": "object", "properties": {} } },
            { "name": "sonora_create_playlist", "description": "Create a new empty playlist.", "inputSchema": { "type": "object", "properties": { "name": { "type": "string", "minLength": 1, "maxLength": 120 } }, "required": ["name"] } },
            { "name": "sonora_get_stats", "description": "Get 7-day listening statistics summary.", "inputSchema": { "type": "object", "properties": {} } },
            { "name": "sonora_get_lyrics", "description": "Get loaded lyrics lines for the current track.", "inputSchema": { "type": "object", "properties": {} } }
        ]
    })
}

pub fn handle_mcp_jsonrpc<F>(req: &Value, send: F) -> Option<Value>
where
    F: Fn(&Value) -> Result<Value, String>,
{
    let id = req.get("id").cloned();
    let method = req.get("method").and_then(|v| v.as_str()).unwrap_or("");

    // Notifications carry no `id` and expect no response.
    let id = id?;

    let result = match method {
        "initialize" => Ok(json!({
            "protocolVersion": "2024-11-05",
            "capabilities": { "tools": {} },
            "serverInfo": {
                "name": "sonora",
                "version": env!("CARGO_PKG_VERSION")
            }
        })),
        "ping" => Ok(json!({})),
        "tools/list" => Ok(mcp_tools_list()),
        "tools/call" => {
            let params = req.get("params").unwrap_or(&Value::Null);
            let tool = params.get("name").and_then(|v| v.as_str()).unwrap_or("");
            let args = params.get("arguments").cloned().unwrap_or_else(|| json!({}));
            let cmd = match tool {
                "sonora_status" => Some("status"),
                "sonora_play" => Some("play"),
                "sonora_pause" => Some("pause"),
                "sonora_toggle" => Some("toggle"),
                "sonora_next" => Some("next"),
                "sonora_previous" => Some("previous"),
                "sonora_seek" => Some("seek"),
                "sonora_set_volume" => Some("volume"),
                "sonora_toggle_like" => Some("like"),
                "sonora_list_playlists" => Some("playlists"),
                "sonora_create_playlist" => Some("create_playlist"),
                "sonora_get_stats" => Some("stats"),
                "sonora_get_lyrics" => Some("lyrics"),
                _ => None,
            };
            match cmd {
                Some(c) => {
                    let mut ipc_req = args;
                    if let Some(obj) = ipc_req.as_object_mut() {
                        obj.insert("cmd".to_string(), Value::String(c.to_string()));
                    } else {
                        ipc_req = json!({ "cmd": c });
                    }
                    match send(&ipc_req) {
                        Ok(resp) => {
                            let is_err = !resp.get("ok").and_then(|v| v.as_bool()).unwrap_or(false);
                            Ok(json!({
                                "content": [{ "type": "text", "text": resp.to_string() }],
                                "isError": is_err
                            }))
                        }
                        Err(err) => Ok(json!({
                            "content": [{ "type": "text", "text": err }],
                            "isError": true
                        })),
                    }
                }
                None => Err((-32602, format!("Unknown tool: {tool}"))),
            }
        }
        _ => Err((-32601, format!("Method not found: {method}"))),
    };

    Some(match result {
        Ok(res) => json!({ "jsonrpc": "2.0", "id": id, "result": res }),
        Err((code, msg)) => json!({ "jsonrpc": "2.0", "id": id, "error": { "code": code, "message": msg } }),
    })
}

pub fn run_cli(args: &[String]) -> i32 {
    if args.is_empty() || matches!(args[0].as_str(), "-h" | "--help" | "help") {
        println!(
            "Usage: sonora ctl [--target desktop|android] <command> [args]\n\nCommands:\n  status | now_playing\n  play | pause | toggle | next | prev | like\n  seek <position_ms>\n  volume <0-100>\n  playlists\n  playlist create <name>\n  stats | lyrics"
        );
        return 0;
    }

    let mut target: Option<&str> = None;
    let mut rest = args;
    if args.len() >= 2 && args[0] == "--target" {
        target = Some(args[1].as_str());
        rest = &args[2..];
    }
    if rest.is_empty() {
        eprintln!("Missing command. Run `sonora ctl --help`.");
        return 1;
    }

    let mut req = match rest[0].as_str() {
        "seek" => {
            let Some(ms) = rest.get(1).and_then(|s| s.parse::<u64>().ok()) else {
                eprintln!("Usage: sonora ctl seek <position_ms>");
                return 1;
            };
            json!({ "cmd": "seek", "position_ms": ms })
        }
        "volume" => {
            let Some(lvl) = rest.get(1).and_then(|s| s.parse::<f64>().ok()) else {
                eprintln!("Usage: sonora ctl volume <0-100>");
                return 1;
            };
            json!({ "cmd": "volume", "level": lvl })
        }
        "playlist" if rest.get(1).map(|s| s.as_str()) == Some("create") => {
            let name = rest[2..].join(" ");
            if name.trim().is_empty() {
                eprintln!("Usage: sonora ctl playlist create <name>");
                return 1;
            }
            json!({ "cmd": "create_playlist", "name": name })
        }
        cmd => json!({ "cmd": cmd }),
    };
    if let Some(t) = target {
        if let Some(obj) = req.as_object_mut() {
            obj.insert("target".to_string(), Value::String(t.to_string()));
        }
    }

    match send_ipc_request(&req) {
        Ok(resp) => {
            println!("{resp}");
            if resp.get("ok").and_then(|v| v.as_bool()).unwrap_or(false) {
                0
            } else {
                1
            }
        }
        Err(err) => {
            eprintln!("{err}");
            1
        }
    }
}

pub fn run_mcp_stdio() -> i32 {
    use std::io::{self, BufRead, Write};

    let stdin = io::stdin();
    let stdout = io::stdout();
    let mut out = stdout.lock();

    for line in stdin.lock().lines() {
        let Ok(line) = line else {
            break;
        };
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        let Ok(req) = serde_json::from_str::<Value>(trimmed) else {
            let err = json!({
                "jsonrpc": "2.0",
                "id": Value::Null,
                "error": { "code": -32700, "message": "Parse error" }
            });
            let _ = writeln!(out, "{err}");
            let _ = out.flush();
            continue;
        };
        if let Some(resp) = handle_mcp_jsonrpc(&req, send_ipc_request) {
            if writeln!(out, "{resp}").is_err() || out.flush().is_err() {
                break;
            }
        }
    }
    0
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalize_volume_clamps_both_scales() {
        assert!((normalize_volume(0.5) - 0.5).abs() < 1e-6);
        assert!((normalize_volume(75.0) - 0.75).abs() < 1e-6);
        assert!((normalize_volume(-10.0) - 0.0).abs() < 1e-6);
        assert!((normalize_volume(200.0) - 1.0).abs() < 1e-6);
        assert!((normalize_volume(f64::NAN) - 1.0).abs() < 1e-6);
    }

    #[test]
    fn mcp_initialize_list_and_call_work() {
        let init = json!({ "jsonrpc": "2.0", "id": 1, "method": "initialize" });
        let init_resp = handle_mcp_jsonrpc(&init, |_| unreachable!()).unwrap();
        assert_eq!(init_resp["result"]["serverInfo"]["name"], "sonora");

        let notif = json!({ "jsonrpc": "2.0", "method": "notifications/initialized" });
        assert!(handle_mcp_jsonrpc(&notif, |_| unreachable!()).is_none());

        let list = json!({ "jsonrpc": "2.0", "id": 2, "method": "tools/list" });
        let list_resp = handle_mcp_jsonrpc(&list, |_| unreachable!()).unwrap();
        let tools = list_resp["result"]["tools"].as_array().unwrap();
        assert!(tools.iter().any(|t| t["name"] == "sonora_play"));
        assert!(tools.iter().any(|t| t["name"] == "sonora_create_playlist"));

        let call = json!({
            "jsonrpc": "2.0",
            "id": 3,
            "method": "tools/call",
            "params": { "name": "sonora_seek", "arguments": { "position_ms": 12000 } }
        });
        let call_resp = handle_mcp_jsonrpc(&call, |req| {
            assert_eq!(req["cmd"], "seek");
            assert_eq!(req["position_ms"], 12000);
            Ok(json!({ "ok": true, "data": { "position_ms": 12000 } }))
        })
        .unwrap();
        assert_eq!(call_resp["result"]["isError"], false);

        let unknown = json!({ "jsonrpc": "2.0", "id": 4, "method": "nope/method" });
        let err_resp = handle_mcp_jsonrpc(&unknown, |_| unreachable!()).unwrap();
        assert_eq!(err_resp["error"]["code"], -32601);
    }

    #[test]
    fn ipc_state_validates_and_queues_commands() {
        let db = Arc::new(Mutex::new(Database::open_in_memory().unwrap()));
        let state = IpcState::new(db);

        let bad_vol = state.handle_request(&json!({ "cmd": "volume" }));
        assert_eq!(bad_vol["ok"], false);

        let bad_pl = state.handle_request(&json!({ "cmd": "create_playlist", "name": "   " }));
        assert_eq!(bad_pl["ok"], false);

        let ok_pl = state.handle_request(&json!({ "cmd": "create_playlist", "name": "Focus" }));
        assert_eq!(ok_pl["ok"], true);
        let listed = state.handle_request(&json!({ "cmd": "playlists" }));
        assert_eq!(listed["data"].as_array().unwrap().len(), 1);

        let _ = state.handle_request(&json!({ "cmd": "play" }));
        let _ = state.handle_request(&json!({ "cmd": "volume", "level": 60 }));
        let cmds = state.drain_commands();
        assert!(cmds.contains(&IpcCommand::Play));
        assert!(cmds.contains(&IpcCommand::RefreshPlaylists));
        assert!(cmds.iter().any(|c| matches!(c, IpcCommand::SetVolume(v) if (*v - 0.6).abs() < 1e-5)));
    }
}
