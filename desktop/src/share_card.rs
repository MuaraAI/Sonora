use crate::domain::models::{format_duration_human, format_duration_ms, ListeningStat};
use crate::theme::{FONT_BODY, FONT_DISPLAY_BOLD, FONT_MONO};
use ab_glyph::{Font, FontRef, PxScale, ScaleFont};
use image::{Rgba, RgbaImage};
use qrcode::{Color as QrColor, QrCode};
use std::path::PathBuf;
use std::sync::OnceLock;

fn bold_font() -> &'static FontRef<'static> {
    static F: OnceLock<FontRef<'static>> = OnceLock::new();
    F.get_or_init(|| FontRef::try_from_slice(FONT_DISPLAY_BOLD).expect("bold font"))
}

fn body_font() -> &'static FontRef<'static> {
    static F: OnceLock<FontRef<'static>> = OnceLock::new();
    F.get_or_init(|| FontRef::try_from_slice(FONT_BODY).expect("body font"))
}

fn mono_font() -> &'static FontRef<'static> {
    static F: OnceLock<FontRef<'static>> = OnceLock::new();
    F.get_or_init(|| FontRef::try_from_slice(FONT_MONO).expect("mono font"))
}

const BG: [u8; 4] = [0x0F, 0x11, 0x15, 0xFF];
const SURFACE: [u8; 4] = [0x17, 0x1A, 0x20, 0xFF];
const TEXT: [u8; 4] = [0xF0, 0xEE, 0xE9, 0xFF];
const MUTED: [u8; 4] = [0xA3, 0xA8, 0xB2, 0xFF];
const ACCENT: [u8; 4] = [0x2D, 0xC4, 0x9A, 0xFF];
const WHITE: [u8; 4] = [0xFF, 0xFF, 0xFF, 0xFF];
const QR_URL: &str = "https://sonora.muaraai.com";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CardFormat {
    Story9x16,
    Portrait4x5,
    Square1x1,
}

impl CardFormat {
    pub fn dimensions(self) -> (u32, u32) {
        match self {
            Self::Story9x16 => (1080, 1920),
            Self::Portrait4x5 => (1080, 1350),
            Self::Square1x1 => (1080, 1080),
        }
    }

    pub fn slug(self) -> &'static str {
        match self {
            Self::Story9x16 => "9x16",
            Self::Portrait4x5 => "4x5",
            Self::Square1x1 => "1x1",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum CardBackdrop {
    #[default]
    Rings,
    Bars,
    Diagonal,
    Dots,
}

impl CardBackdrop {
    pub fn next(self) -> Self {
        match self {
            Self::Rings => Self::Bars,
            Self::Bars => Self::Diagonal,
            Self::Diagonal => Self::Dots,
            Self::Dots => Self::Rings,
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::Rings => "Rings",
            Self::Bars => "Bars",
            Self::Diagonal => "Diagonal",
            Self::Dots => "Dots",
        }
    }
}

#[derive(Debug, Clone)]
pub struct WrappedOptions {
    pub format: CardFormat,
    pub top_n: usize,
    pub backdrop: CardBackdrop,
    pub show_user_id: bool,
    pub show_data_usage_mb: Option<f64>,
    pub date_range: String,
    pub yt_ms: u64,
    pub local_ms: u64,
    pub timezone_label: String,
}

impl Default for WrappedOptions {
    fn default() -> Self {
        Self {
            format: CardFormat::Story9x16,
            top_n: 5,
            backdrop: CardBackdrop::Rings,
            show_user_id: true,
            show_data_usage_mb: None,
            date_range: String::new(),
            yt_ms: 0,
            local_ms: 0,
            timezone_label: "Local".to_string(),
        }
    }
}

pub fn render_wrapped_png(
    opts: &WrappedOptions,
    period_label: &str,
    total_ms: u64,
    streak_days: u64,
    user_id: &str,
    items: &[ListeningStat],
) -> RgbaImage {
    let (w, h) = opts.format.dimensions();
    let mut img = RgbaImage::from_pixel(w, h, Rgba(BG));
    draw_backdrop(&mut img, opts.backdrop);

    let bold = bold_font();
    let body = body_font();
    let mono = mono_font();

    let pad = 76i32;
    draw_sonora_mark(&mut img, pad as u32, pad as u32, 68);
    draw_text(&mut img, bold, 44.0, "sonora", pad + 88, pad + 50, TEXT);
    let period_line = if opts.date_range.is_empty() {
        period_label.to_ascii_uppercase()
    } else {
        format!("{} · {}", period_label.to_ascii_uppercase(), opts.date_range)
    };
    draw_text(&mut img, mono, 22.0, &period_line, pad, pad + 128, ACCENT);

    let hero = format_duration_human(total_ms);
    draw_text(&mut img, mono, 96.0, &hero, pad, pad + 230, TEXT);
    let subtitle = match opts.show_data_usage_mb {
        Some(mb) => format!("Active listening · {streak_days}-day streak · {mb:.1} MB"),
        None => format!("Active listening · {streak_days}-day streak"),
    };
    draw_text(&mut img, body, 26.0, &subtitle, pad, pad + 278, MUTED);

    // YouTube vs Local split bar
    let bar_y = (pad + 306) as u32;
    let bar_w = (w as i32 - pad * 2) as u32;
    let split_total = (opts.yt_ms + opts.local_ms).max(1) as f32;
    let yt_ratio = (opts.yt_ms as f32 / split_total).clamp(0.0, 1.0);
    draw_rounded_rect(&mut img, pad as u32, bar_y, bar_w, 12, 6, SURFACE);
    if opts.yt_ms > 0 {
        let fill_w = ((bar_w as f32) * yt_ratio).round().max(12.0) as u32;
        draw_rounded_rect(&mut img, pad as u32, bar_y, fill_w.min(bar_w), 12, 6, ACCENT);
    }
    let split_legend = format!(
        "YouTube {}  ·  Local/Offline {}",
        format_duration_human(opts.yt_ms),
        format_duration_human(opts.local_ms)
    );
    draw_text(&mut img, mono, 20.0, &split_legend, pad, bar_y as i32 + 40, MUTED);

    let list_top = pad + 382;
    let row_h = if h >= 1900 {
        160
    } else if h >= 1350 {
        120
    } else {
        86
    };
    let take_n = opts.top_n.clamp(1, 5);
    for (idx, item) in items.iter().take(take_n).enumerate() {
        let y = list_top + (idx as i32) * row_h;
        draw_rounded_rect(
            &mut img,
            pad as u32,
            y as u32,
            (w as i32 - pad * 2) as u32,
            (row_h - 16) as u32,
            16,
            SURFACE,
        );
        draw_text(
            &mut img,
            mono,
            28.0,
            &format!("{:02}", idx + 1),
            pad + 26,
            y + (row_h / 2) - 2,
            ACCENT,
        );
        let right_label = format!("{}x · {}", item.play_count, format_duration_ms(item.total_ms));
        let right_w = measure_text(mono, 22.0, &right_label);
        let right_x = w as i32 - pad - 26 - right_w.ceil() as i32;
        draw_text(
            &mut img,
            mono,
            22.0,
            &right_label,
            right_x,
            y + (row_h / 2) + 2,
            ACCENT,
        );
        let max_title = if right_x - (pad + 96) < 420 { 20 } else { 28 };
        draw_text(
            &mut img,
            bold,
            28.0,
            &clip(&item.title, max_title),
            pad + 92,
            y + (row_h / 2) - 10,
            TEXT,
        );
        draw_text(
            &mut img,
            body,
            21.0,
            &clip(&item.artist, max_title + 4),
            pad + 92,
            y + (row_h / 2) + 20,
            MUTED,
        );
    }

    let foot_user = if opts.show_user_id { user_id } else { "" };
    draw_footer(&mut img, mono, w, h, pad, foot_user, &opts.timezone_label);
    img
}

pub fn render_lyric_png(quote: &str, title: &str, artist: &str, user_id: &str) -> RgbaImage {
    let (w, h) = (1080u32, 1350u32);
    let mut img = RgbaImage::from_pixel(w, h, Rgba(BG));
    draw_acoustic_rings(&mut img);

    let bold = bold_font();
    let body = body_font();
    let mono = mono_font();

    let pad = 80i32;
    draw_sonora_mark(&mut img, pad as u32, pad as u32, 64);
    draw_text(&mut img, bold, 40.0, "sonora", pad + 82, pad + 46, TEXT);

    draw_text(&mut img, bold, 120.0, "“", pad - 6, 360, ACCENT);
    let wrapped = wrap_text(quote.trim(), 22);
    for (i, line) in wrapped.iter().take(7).enumerate() {
        draw_text(
            &mut img,
            bold,
            54.0,
            line,
            pad,
            450 + (i as i32) * 74,
            TEXT,
        );
    }

    draw_rounded_rect(&mut img, pad as u32, 960, (w as i32 - pad * 2) as u32, 2, 1, ACCENT);
    draw_text(&mut img, bold, 34.0, &clip(title, 32), pad, 1020, TEXT);
    draw_text(&mut img, body, 28.0, &clip(artist, 36), pad, 1066, MUTED);

    draw_footer(&mut img, mono, w, h, pad, user_id, "Local");
    img
}

pub fn preview_rgba(img: &RgbaImage, max_w: u32) -> (u32, u32, Vec<u8>) {
    let (w, h) = img.dimensions();
    if w <= max_w {
        return (w, h, img.clone().into_raw());
    }
    let new_w = max_w.max(1);
    let new_h = ((h as f32) * (new_w as f32 / w as f32)).round().max(1.0) as u32;
    let resized =
        image::imageops::resize(img, new_w, new_h, image::imageops::FilterType::Triangle);
    (new_w, new_h, resized.into_raw())
}

pub fn save_card_png(img: &RgbaImage, prefix: &str) -> Result<PathBuf, String> {
    let dir = dirs::picture_dir()
        .unwrap_or_else(|| dirs::home_dir().unwrap_or_else(std::env::temp_dir))
        .join("Sonora");
    std::fs::create_dir_all(&dir).map_err(|e| format!("Dir error: {e}"))?;
    let ts = chrono::Local::now().format("%Y%m%d_%H%M%S_%3f");
    let dest = dir.join(format!("sonora_{prefix}_{ts}.png"));
    img.save(&dest).map_err(|e| format!("Save PNG error: {e}"))?;
    Ok(dest)
}

fn draw_footer(
    img: &mut RgbaImage,
    mono: &FontRef<'_>,
    w: u32,
    h: u32,
    pad: i32,
    user_id: &str,
    tz_label: &str,
) {
    let date = chrono::Local::now().format("%Y-%m-%d %H:%M").to_string();
    let ts_label = if tz_label.is_empty() {
        date
    } else {
        format!("{date} ({tz_label})")
    };
    if !user_id.is_empty() {
        draw_text(img, mono, 20.0, user_id, pad, h as i32 - pad - 44, MUTED);
    }
    draw_text(img, mono, 20.0, &ts_label, pad, h as i32 - pad - 14, MUTED);
    let qr_size = 156u32;
    let qr_x = w - pad as u32 - qr_size;
    let qr_y = h - pad as u32 - qr_size - 28;
    draw_qr_badge(img, QR_URL, qr_x, qr_y, qr_size);
    draw_text(
        img,
        mono,
        18.0,
        "sonora.muaraai.com",
        qr_x as i32 - 22,
        h as i32 - pad - 2,
        MUTED,
    );
}

fn draw_backdrop(img: &mut RgbaImage, backdrop: CardBackdrop) {
    let (w, h) = img.dimensions();
    match backdrop {
        CardBackdrop::Rings => draw_acoustic_rings(img),
        CardBackdrop::Bars => {
            let count = 18u32;
            let gap = w / count;
            for i in 0..count {
                let bh = 180 + ((i * 97) % 420);
                let x = i * gap + gap / 4;
                let bw = (gap / 3).max(8);
                draw_rounded_rect(img, x, 0, bw, bh.min(h), bw / 2, [0x2D, 0xC4, 0x9A, 18]);
            }
        }
        CardBackdrop::Diagonal => {
            for y in (0..h).step_by(2) {
                for x in (0..w).step_by(2) {
                    if ((x + y) % 90) < 3 {
                        blend_pixel(img, x, y, [0x2D, 0xC4, 0x9A, 20]);
                    }
                }
            }
        }
        CardBackdrop::Dots => {
            let step = 48u32;
            for y in (24..h).step_by(step as usize) {
                for x in (24..w).step_by(step as usize) {
                    draw_rounded_rect(img, x, y, 5, 5, 2, [0x2D, 0xC4, 0x9A, 24]);
                }
            }
        }
    }
}

fn draw_acoustic_rings(img: &mut RgbaImage) {
    let (w, h) = img.dimensions();
    let cx = (w as f32) * 0.85;
    let cy = (h as f32) * 0.14;
    // Compare squared distance bands per ring without sqrt() or double-blending pixels.
    let bands: Vec<(f32, f32)> = [160.0f32, 260.0, 360.0, 480.0, 620.0]
        .into_iter()
        .map(|r| ((r - 1.1).powi(2), (r + 1.1).powi(2)))
        .collect();
    for y in 0..h {
        let dy = y as f32 - cy;
        let dy2 = dy * dy;
        for x in 0..w {
            let dx = x as f32 - cx;
            let d2 = dx * dx + dy2;
            if bands.iter().any(|&(lo, hi)| d2 >= lo && d2 <= hi) {
                blend_pixel(img, x, y, [0x2D, 0xC4, 0x9A, 22]);
            }
        }
    }
}

fn draw_sonora_mark(img: &mut RgbaImage, x: u32, y: u32, size: u32) {
    draw_rounded_rect(img, x, y, size, size, size / 4, SURFACE);
    let scale = size as f32 / 64.0;
    let bars = [
        (12.25, 21.0, 5.5, 16.0, [0x2D, 0xC4, 0x9A, 170]),
        (20.75, 14.0, 5.5, 22.0, ACCENT),
        (29.25, 14.0, 5.5, 36.0, TEXT),
        (37.75, 28.0, 5.5, 22.0, ACCENT),
        (46.25, 27.0, 5.5, 16.0, [0x2D, 0xC4, 0x9A, 170]),
    ];
    for (bx, by, bw, bh, c) in bars {
        draw_rounded_rect(
            img,
            x + (bx * scale) as u32,
            y + (by * scale) as u32,
            (bw * scale).max(2.0) as u32,
            (bh * scale).max(4.0) as u32,
            ((bw * scale) / 2.0).max(1.0) as u32,
            c,
        );
    }
}

fn draw_qr_badge(img: &mut RgbaImage, data: &str, x: u32, y: u32, size: u32) {
    let Ok(code) = QrCode::new(data.as_bytes()) else {
        return;
    };
    draw_rounded_rect(img, x, y, size, size, 12, WHITE);
    let mods = code.width() as u32;
    let quiet = 12u32;
    let inner = size.saturating_sub(quiet * 2);
    let cell = (inner / mods).max(1);
    let offset = (size - cell * mods) / 2;
    for my in 0..mods {
        for mx in 0..mods {
            if code[(mx as usize, my as usize)] == QrColor::Dark {
                let px0 = x + offset + mx * cell;
                let py0 = y + offset + my * cell;
                for py in py0..(py0 + cell).min(img.height()) {
                    for px in px0..(px0 + cell).min(img.width()) {
                        img.put_pixel(px, py, Rgba(BG));
                    }
                }
            }
        }
    }
}

fn draw_rounded_rect(img: &mut RgbaImage, x0: u32, y0: u32, w: u32, h: u32, r: u32, color: [u8; 4]) {
    let (iw, ih) = img.dimensions();
    let max_x = (x0 + w).min(iw);
    let max_y = (y0 + h).min(ih);
    for y in y0..max_y {
        for x in x0..max_x {
            let mut inside = true;
            if r > 0 {
                let cx = if x < x0 + r {
                    Some(x0 + r)
                } else if x >= x0 + w.saturating_sub(r) {
                    Some((x0 + w.saturating_sub(r)).saturating_sub(1))
                } else {
                    None
                };
                let cy = if y < y0 + r {
                    Some(y0 + r)
                } else if y >= y0 + h.saturating_sub(r) {
                    Some((y0 + h.saturating_sub(r)).saturating_sub(1))
                } else {
                    None
                };
                if let (Some(cx), Some(cy)) = (cx, cy) {
                    let dx = x as f32 - cx as f32;
                    let dy = y as f32 - cy as f32;
                    if dx * dx + dy * dy > (r as f32) * (r as f32) {
                        inside = false;
                    }
                }
            }
            if inside {
                blend_pixel(img, x, y, color);
            }
        }
    }
}

fn measure_text(font: &FontRef<'_>, px: f32, text: &str) -> f32 {
    let scaled = font.as_scaled(PxScale::from(px));
    let mut width = 0.0f32;
    let mut prev = None;
    for ch in text.chars() {
        let gid = scaled.glyph_id(ch);
        if let Some(p) = prev {
            width += scaled.kern(p, gid);
        }
        prev = Some(gid);
        width += scaled.h_advance(gid);
    }
    width
}

fn draw_text(
    img: &mut RgbaImage,
    font: &FontRef<'_>,
    px: f32,
    text: &str,
    start_x: i32,
    baseline_y: i32,
    color: [u8; 4],
) {
    let scaled = font.as_scaled(PxScale::from(px));
    let mut caret_x = start_x as f32;
    let mut prev = None;
    for ch in text.chars() {
        let gid = scaled.glyph_id(ch);
        if let Some(p) = prev {
            caret_x += scaled.kern(p, gid);
        }
        prev = Some(gid);
        let glyph = gid.with_scale_and_position(
            PxScale::from(px),
            ab_glyph::point(caret_x, baseline_y as f32),
        );
        if let Some(outlined) = font.outline_glyph(glyph) {
            let bounds = outlined.px_bounds();
            outlined.draw(|gx, gy, cov| {
                let x = bounds.min.x as i32 + gx as i32;
                let y = bounds.min.y as i32 + gy as i32;
                if x >= 0 && y >= 0 && (x as u32) < img.width() && (y as u32) < img.height() {
                    let a = (cov * color[3] as f32).clamp(0.0, 255.0) as u8;
                    if a > 0 {
                        blend_pixel(img, x as u32, y as u32, [color[0], color[1], color[2], a]);
                    }
                }
            });
        }
        caret_x += scaled.h_advance(gid);
    }
}

fn blend_pixel(img: &mut RgbaImage, x: u32, y: u32, src: [u8; 4]) {
    let dst = img.get_pixel(x, y).0;
    let sa = src[3] as f32 / 255.0;
    let inv = 1.0 - sa;
    let out = [
        (src[0] as f32 * sa + dst[0] as f32 * inv).clamp(0.0, 255.0) as u8,
        (src[1] as f32 * sa + dst[1] as f32 * inv).clamp(0.0, 255.0) as u8,
        (src[2] as f32 * sa + dst[2] as f32 * inv).clamp(0.0, 255.0) as u8,
        255,
    ];
    img.put_pixel(x, y, Rgba(out));
}

fn wrap_text(s: &str, max_chars: usize) -> Vec<String> {
    let mut lines = Vec::new();
    let mut cur = String::new();
    for word in s.split_whitespace() {
        if cur.is_empty() {
            cur.push_str(word);
        } else if cur.chars().count() + 1 + word.chars().count() <= max_chars {
            cur.push(' ');
            cur.push_str(word);
        } else {
            lines.push(cur);
            cur = word.to_string();
        }
    }
    if !cur.is_empty() {
        lines.push(cur);
    }
    lines
}

fn clip(s: &str, max: usize) -> String {
    if s.chars().count() <= max {
        s.to_string()
    } else {
        let mut out: String = s.chars().take(max.saturating_sub(1)).collect();
        out.push('…');
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn renders_wrapped_and_lyric_cards_with_qr() {
        let items = vec![ListeningStat {
            track_id: "yt:abc".into(),
            title: "Rumah Ke Rumah".into(),
            artist: "Hindia".into(),
            artwork_uri: None,
            total_ms: 840_000,
            play_count: 3,
        }];
        let wrapped = render_wrapped_png(
            &WrappedOptions::default(),
            "This Week",
            840_000,
            4,
            "SNR-TEST",
            &items,
        );
        assert_eq!(wrapped.dimensions(), (1080, 1920));
        let bars = render_wrapped_png(
            &WrappedOptions {
                format: CardFormat::Square1x1,
                top_n: 3,
                backdrop: CardBackdrop::Bars,
                show_user_id: false,
                show_data_usage_mb: Some(12.4),
                date_range: "23 Dec 2026 – 29 Dec 2026".into(),
                yt_ms: 600_000,
                local_ms: 240_000,
                timezone_label: "WIB (+7)".into(),
            },
            "All Time",
            840_000,
            4,
            "SNR-TEST",
            &items,
        );
        assert_eq!(bars.dimensions(), (1080, 1080));
        let lyric = render_lyric_png("Bawa aku kembali ke rumah", "Rumah Ke Rumah", "Hindia", "SNR-TEST");
        assert_eq!(lyric.dimensions(), (1080, 1350));
    }
}
