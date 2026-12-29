use rodio::Source;
use serde::{Deserialize, Serialize};
use std::f32::consts::PI;
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

pub const EQ_FREQS_HZ: [f32; 5] = [60.0, 230.0, 910.0, 3600.0, 14000.0];
pub const EQ_LABELS: [&str; 5] = ["60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz"];

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub enum EqPreset {
    #[default]
    Flat,
    Bass,
    Vocal,
    Pop,
    Rock,
    Custom,
}

impl EqPreset {
    pub const ALL: [EqPreset; 6] = [
        Self::Flat,
        Self::Bass,
        Self::Vocal,
        Self::Pop,
        Self::Rock,
        Self::Custom,
    ];

    pub fn label(self) -> &'static str {
        match self {
            Self::Flat => "Flat",
            Self::Bass => "Bass",
            Self::Vocal => "Vocal",
            Self::Pop => "Pop",
            Self::Rock => "Rock",
            Self::Custom => "Custom",
        }
    }

    pub fn gains_db(self) -> [f32; 5] {
        match self {
            Self::Flat => [0.0, 0.0, 0.0, 0.0, 0.0],
            Self::Bass => [6.0, 3.0, 0.0, -1.0, 0.0],
            Self::Vocal => [-2.0, 0.0, 4.0, 3.0, 1.0],
            Self::Pop => [-1.0, 2.0, 4.0, 3.0, 1.0],
            Self::Rock => [5.0, 2.0, -1.0, 3.0, 5.0],
            Self::Custom => [0.0, 0.0, 0.0, 0.0, 0.0],
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EqSettings {
    pub enabled: bool,
    pub preset: EqPreset,
    pub bands_db: [f32; 5],
}

impl Default for EqSettings {
    fn default() -> Self {
        Self {
            enabled: false,
            preset: EqPreset::Flat,
            bands_db: [0.0; 5],
        }
    }
}

#[derive(Clone, Copy)]
struct BiquadCoeffs {
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
}

impl BiquadCoeffs {
    fn peaking(sample_rate: f32, freq: f32, q: f32, gain_db: f32) -> Self {
        let clamped_freq = freq.min(sample_rate * 0.45).max(20.0);
        let a = 10.0f32.powf(gain_db / 40.0);
        let omega = 2.0 * PI * clamped_freq / sample_rate.max(8000.0);
        let sin_w = omega.sin();
        let cos_w = omega.cos();
        let alpha = sin_w / (2.0 * q);
        let a0 = 1.0 + alpha / a;
        Self {
            b0: (1.0 + alpha * a) / a0,
            b1: (-2.0 * cos_w) / a0,
            b2: (1.0 - alpha * a) / a0,
            a1: (-2.0 * cos_w) / a0,
            a2: (1.0 - alpha / a) / a0,
        }
    }
}

#[derive(Clone, Copy, Default)]
struct BiquadState {
    x1: f32,
    x2: f32,
    y1: f32,
    y2: f32,
}

impl BiquadState {
    fn process(&mut self, c: BiquadCoeffs, x: f32) -> f32 {
        let y = c.b0 * x + c.b1 * self.x1 + c.b2 * self.x2 - c.a1 * self.y1 - c.a2 * self.y2;
        self.x2 = self.x1;
        self.x1 = x;
        self.y2 = self.y1;
        self.y1 = y;
        y
    }
}

pub struct EqSource<I> {
    inner: I,
    shared: Arc<Mutex<EqSettings>>,
    level_out: Arc<AtomicU32>,
    rms_accum: f32,
    cached: EqSettings,
    any_band_active: bool,
    coeffs: [BiquadCoeffs; 5],
    states: Vec<[BiquadState; 5]>,
    ch_idx: usize,
    sample_counter: u32,
    sample_rate: f32,
    channels: usize,
}

impl<I: Source> EqSource<I> {
    pub fn new(inner: I, shared: Arc<Mutex<EqSettings>>, level_out: Arc<AtomicU32>) -> Self {
        let sr = inner.sample_rate().get() as f32;
        let ch = (inner.channels().get() as usize).max(1);
        let cached = shared.lock().map(|g| g.clone()).unwrap_or_default();
        let any_band_active = cached.bands_db.iter().any(|g| g.abs() > 0.05);
        let coeffs = compute_coeffs(sr, &cached.bands_db);
        Self {
            inner,
            shared,
            level_out,
            rms_accum: 0.0,
            cached,
            any_band_active,
            coeffs,
            states: vec![[BiquadState::default(); 5]; ch],
            ch_idx: 0,
            sample_counter: 0,
            sample_rate: sr,
            channels: ch,
        }
    }
}

fn compute_coeffs(sample_rate: f32, gains_db: &[f32; 5]) -> [BiquadCoeffs; 5] {
    [
        BiquadCoeffs::peaking(sample_rate, EQ_FREQS_HZ[0], 1.2, gains_db[0].clamp(-12.0, 12.0)),
        BiquadCoeffs::peaking(sample_rate, EQ_FREQS_HZ[1], 1.2, gains_db[1].clamp(-12.0, 12.0)),
        BiquadCoeffs::peaking(sample_rate, EQ_FREQS_HZ[2], 1.2, gains_db[2].clamp(-12.0, 12.0)),
        BiquadCoeffs::peaking(sample_rate, EQ_FREQS_HZ[3], 1.2, gains_db[3].clamp(-12.0, 12.0)),
        BiquadCoeffs::peaking(sample_rate, EQ_FREQS_HZ[4], 1.0, gains_db[4].clamp(-12.0, 12.0)),
    ]
}

impl<I: Source> Iterator for EqSource<I> {
    type Item = f32;

    fn next(&mut self) -> Option<Self::Item> {
        let mut s = self.inner.next()?;
        if self.sample_counter == 0 {
            let rms = (self.rms_accum / 1024.0).sqrt().clamp(0.0, 1.0);
            self.level_out.store(rms.to_bits(), Ordering::Relaxed);
            self.rms_accum = 0.0;
            if let Ok(latest) = self.shared.try_lock() {
                if latest.enabled != self.cached.enabled || latest.bands_db != self.cached.bands_db {
                    if latest.enabled != self.cached.enabled {
                        for st in &mut self.states {
                            *st = [BiquadState::default(); 5];
                        }
                    }
                    self.cached = latest.clone();
                    self.any_band_active = self.cached.bands_db.iter().any(|g| g.abs() > 0.05);
                    self.coeffs = compute_coeffs(self.sample_rate, &self.cached.bands_db);
                }
            }
        }
        self.sample_counter = (self.sample_counter + 1) & 1023;

        if self.cached.enabled && self.any_band_active {
            let ch = self.ch_idx;
            if let Some(ch_states) = self.states.get_mut(ch) {
                for i in 0..5 {
                    if self.cached.bands_db[i].abs() > 0.05 {
                        s = ch_states[i].process(self.coeffs[i], s);
                    }
                }
                if !s.is_finite() {
                    s = 0.0;
                }
                // Continuous C1 soft limiter avoids harsh digital clipping on high EQ boosts
                let mag = s.abs();
                if mag > 0.9 {
                    s = s.signum() * (0.9 + 0.1 * ((mag - 0.9) * 10.0).tanh());
                }
            }
        }
        if s.is_finite() {
            self.rms_accum += s * s;
        }
        self.ch_idx += 1;
        if self.ch_idx >= self.channels {
            self.ch_idx = 0;
        }
        Some(s)
    }
}

impl<I: Source> Source for EqSource<I> {
    fn current_span_len(&self) -> Option<usize> {
        self.inner.current_span_len()
    }

    fn channels(&self) -> rodio::ChannelCount {
        self.inner.channels()
    }

    fn sample_rate(&self) -> rodio::SampleRate {
        self.inner.sample_rate()
    }

    fn total_duration(&self) -> Option<Duration> {
        self.inner.total_duration()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn biquad_stays_finite_and_presets_match_bands() {
        assert_eq!(EqPreset::Bass.gains_db()[0], 6.0);
        let coeffs = compute_coeffs(44100.0, &EqPreset::Rock.gains_db());
        let mut st = [BiquadState::default(); 5];
        for n in 0..256 {
            let mut x = (n as f32 * 0.1).sin() * 0.5;
            for i in 0..5 {
                x = st[i].process(coeffs[i], x);
            }
            assert!(x.is_finite());
        }
        // Soft limiter keeps extreme signals bounded and C1-continuous around 0.9
        let extreme = 4.0f32;
        let limited = extreme.signum() * (0.9 + 0.1 * ((extreme.abs() - 0.9) * 10.0).tanh());
        assert!(limited > 0.9 && limited <= 1.0);
    }
}
