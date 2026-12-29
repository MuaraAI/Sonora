pub mod cache;
pub mod eq;

use eq::{EqSettings, EqSource};
use rodio::{Decoder, DeviceSinkBuilder, Player, Source};
use std::fs::File;
use std::io::BufReader;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;

#[derive(Debug, Clone, Default)]
pub struct AudioSnapshot {
    pub is_playing: bool,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub ended_seq: u64,
    pub error_seq: u64,
    pub error: Option<String>,
}

enum AudioCmd {
    PlayFile { path: PathBuf, start_ms: u64, speed: f32 },
    Pause,
    Resume,
    Stop,
    Seek(u64),
    SetVolume(f32),
    SetSpeed(f32),
}

#[derive(Clone)]
pub struct AudioEngine {
    tx: Sender<AudioCmd>,
    snapshot: Arc<Mutex<AudioSnapshot>>,
    eq_state: Arc<Mutex<EqSettings>>,
    level: Arc<AtomicU32>,
}

impl AudioEngine {
    pub fn spawn(initial_volume: f32, initial_eq: EqSettings) -> Self {
        let (tx, rx) = mpsc::channel::<AudioCmd>();
        let snapshot = Arc::new(Mutex::new(AudioSnapshot::default()));
        let eq_state = Arc::new(Mutex::new(initial_eq));
        let level = Arc::new(AtomicU32::new(0.0f32.to_bits()));
        let snap_bg = Arc::clone(&snapshot);
        let eq_bg = Arc::clone(&eq_state);
        let lvl_bg = Arc::clone(&level);

        thread::Builder::new()
            .name("sonora-audio".to_string())
            .spawn(move || {
                let mut stream_handle = DeviceSinkBuilder::open_default_sink()
                    .ok()
                    .map(|mut h| {
                        h.log_on_drop(false);
                        h
                    });
                if stream_handle.is_none() {
                    if let Ok(mut s) = snap_bg.lock() {
                        s.error = Some("No audio output device found".to_string());
                        s.error_seq = s.error_seq.wrapping_add(1);
                    }
                }
                let mut player: Option<Player> = stream_handle
                    .as_ref()
                    .map(|h| Player::connect_new(h.mixer()));
                let mut volume = initial_volume.clamp(0.0, 1.0);
                if let Some(p) = player.as_ref() {
                    p.set_volume(volume);
                }
                let mut has_active_track = false;
                let mut paused = false;

                loop {
                    let cmd = if has_active_track && !paused {
                        rx.recv_timeout(Duration::from_millis(120))
                    } else {
                        rx.recv()
                            .map_err(|_| mpsc::RecvTimeoutError::Disconnected)
                    };
                    match cmd {
                        Ok(AudioCmd::PlayFile { path, start_ms, speed }) => {
                            let speed = speed.clamp(0.5, 2.5);
                            if stream_handle.is_none() {
                                stream_handle = DeviceSinkBuilder::open_default_sink()
                                    .ok()
                                    .map(|mut h| {
                                        h.log_on_drop(false);
                                        h
                                    });
                            }
                            let Some(handle) = stream_handle.as_ref() else {
                                has_active_track = false;
                                paused = false;
                                if let Some(old) = player.take() {
                                    old.stop();
                                }
                                if let Ok(mut s) = snap_bg.lock() {
                                    s.error = Some("No audio output device available".to_string());
                                    s.error_seq = s.error_seq.wrapping_add(1);
                                    s.is_playing = false;
                                }
                                continue;
                            };
                            match File::open(&path).ok().and_then(|f| {
                                Decoder::try_from(BufReader::new(f)).ok()
                            }) {
                                Some(source) => {
                                    let dur_ms = source
                                        .total_duration()
                                        .map(|d| d.as_millis() as u64)
                                        .unwrap_or(0);
                                    let new_player = Player::connect_new(handle.mixer());
                                    new_player.set_volume(volume);
                                    new_player.set_speed(speed);
                                    new_player.append(EqSource::new(
                                        source,
                                        Arc::clone(&eq_bg),
                                        Arc::clone(&lvl_bg),
                                    ));
                                    if start_ms > 0 {
                                        let _ = new_player.try_seek(Duration::from_millis(start_ms));
                                    }
                                    if let Some(old) = player.replace(new_player) {
                                        old.stop();
                                    }
                                    has_active_track = true;
                                    paused = false;
                                    if let Ok(mut s) = snap_bg.lock() {
                                        s.is_playing = true;
                                        s.position_ms = start_ms;
                                        s.duration_ms = dur_ms;
                                        s.error = None;
                                    }
                                }
                                None => {
                                    has_active_track = false;
                                    paused = false;
                                    if let Some(old) = player.take() {
                                        old.stop();
                                    }
                                    if let Ok(mut s) = snap_bg.lock() {
                                        s.is_playing = false;
                                        s.position_ms = 0;
                                        s.error = Some("Unsupported or unreadable audio file".to_string());
                                        s.error_seq = s.error_seq.wrapping_add(1);
                                    }
                                }
                            }
                        }
                        Ok(AudioCmd::Pause) => {
                            paused = true;
                            lvl_bg.store(0.0f32.to_bits(), Ordering::Relaxed);
                            if let Some(p) = player.as_ref() {
                                p.pause();
                            }
                            if let Ok(mut s) = snap_bg.lock() {
                                s.is_playing = false;
                            }
                        }
                        Ok(AudioCmd::Resume) => {
                            paused = false;
                            if let Some(p) = player.as_ref() {
                                p.play();
                            }
                            if let Ok(mut s) = snap_bg.lock() {
                                s.is_playing = has_active_track;
                            }
                        }
                        Ok(AudioCmd::Stop) => {
                            has_active_track = false;
                            paused = false;
                            lvl_bg.store(0.0f32.to_bits(), Ordering::Relaxed);
                            if let Some(p) = player.as_ref() {
                                p.stop();
                            }
                            if let Ok(mut s) = snap_bg.lock() {
                                s.is_playing = false;
                                s.position_ms = 0;
                            }
                        }
                        Ok(AudioCmd::Seek(ms)) => {
                            if let Some(p) = player.as_ref() {
                                let _ = p.try_seek(Duration::from_millis(ms));
                            }
                            if let Ok(mut s) = snap_bg.lock() {
                                s.position_ms = ms;
                            }
                        }
                        Ok(AudioCmd::SetVolume(v)) => {
                            volume = v.clamp(0.0, 1.0);
                            if let Some(p) = player.as_ref() {
                                p.set_volume(volume);
                            }
                        }
                        Ok(AudioCmd::SetSpeed(sp)) => {
                            if let Some(p) = player.as_ref() {
                                p.set_speed(sp.clamp(0.5, 2.5));
                            }
                        }
                        Err(mpsc::RecvTimeoutError::Timeout) => {}
                        Err(mpsc::RecvTimeoutError::Disconnected) => break,
                    }

                    if has_active_track {
                        if let Some(p) = player.as_ref() {
                            if p.empty() {
                                has_active_track = false;
                                paused = false;
                                lvl_bg.store(0.0f32.to_bits(), Ordering::Relaxed);
                                if let Ok(mut s) = snap_bg.lock() {
                                    s.is_playing = false;
                                    s.position_ms = s.duration_ms;
                                    s.ended_seq = s.ended_seq.wrapping_add(1);
                                }
                            } else if !paused {
                                let pos = p.get_pos().as_millis() as u64;
                                if let Ok(mut s) = snap_bg.lock() {
                                    s.position_ms = pos;
                                    s.is_playing = true;
                                }
                            }
                        }
                    }
                }
            })
            .expect("spawn audio thread");

        Self {
            tx,
            snapshot,
            eq_state,
            level,
        }
    }

    pub fn audio_level(&self) -> f32 {
        f32::from_bits(self.level.load(Ordering::Relaxed)).clamp(0.0, 1.0)
    }

    pub fn update_eq(&self, settings: EqSettings) {
        if let Ok(mut guard) = self.eq_state.lock() {
            *guard = settings;
        }
    }

    pub fn play_file(&self, path: PathBuf, start_ms: u64, speed: f32) {
        let _ = self.tx.send(AudioCmd::PlayFile { path, start_ms, speed });
    }

    pub fn pause(&self) {
        let _ = self.tx.send(AudioCmd::Pause);
    }

    pub fn resume(&self) {
        let _ = self.tx.send(AudioCmd::Resume);
    }

    pub fn stop(&self) {
        let _ = self.tx.send(AudioCmd::Stop);
    }

    pub fn seek(&self, ms: u64) {
        let _ = self.tx.send(AudioCmd::Seek(ms));
    }

    pub fn set_volume(&self, volume: f32) {
        let _ = self.tx.send(AudioCmd::SetVolume(volume));
    }

    pub fn set_speed(&self, speed: f32) {
        let _ = self.tx.send(AudioCmd::SetSpeed(speed));
    }

    pub fn snapshot(&self) -> AudioSnapshot {
        self.snapshot.lock().map(|s| s.clone()).unwrap_or_default()
    }
}
