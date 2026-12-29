use image::RgbaImage;
use regex::Regex;
use std::sync::OnceLock;

pub fn normalize_artwork_uri(uri: &str) -> String {
    let clean = uri.trim();
    if clean.starts_with("https://i.ytimg.com/vi/") {
        let base = clean.split(['?', '#']).next().unwrap_or(clean);
        if let Some(prefix) = base.strip_suffix("/mqdefault.jpg") {
            return format!("{prefix}/sddefault.jpg");
        }
        if let Some(prefix) = base.strip_suffix("/hqdefault.jpg") {
            return format!("{prefix}/sddefault.jpg");
        }
        return base.to_string();
    }
    if clean.starts_with("https://lh3.googleusercontent.com/")
        || clean.starts_with("https://yt3.ggpht.com/")
    {
        static RE: OnceLock<Regex> = OnceLock::new();
        let re = RE.get_or_init(|| Regex::new(r"=w\d+-h\d+[^&]*").unwrap());
        return re.replace(clean, "=w800-h800-l90-rj").to_string();
    }
    clean.to_string()
}

pub fn hd_artwork_candidates(uri: &str) -> Vec<String> {
    let clean = uri.trim();
    if clean.starts_with("https://i.ytimg.com/vi/") {
        let base = clean.split(['?', '#']).next().unwrap_or(clean);
        if let Some((prefix, _)) = base.rsplit_once('/') {
            return vec![
                format!("{prefix}/maxresdefault.jpg"),
                format!("{prefix}/sddefault.jpg"),
                format!("{prefix}/hqdefault.jpg"),
            ];
        }
    }
    vec![clean.to_string()]
}

pub fn is_letterbox_candidate_ytimg_url(url: &str) -> bool {
    let clean = url.trim();
    let base = clean.split(['?', '#']).next().unwrap_or(clean);
    base.starts_with("https://i.ytimg.com/vi/")
        && (base.ends_with("/sddefault.jpg") || base.ends_with("/hqdefault.jpg"))
}

pub fn center_crop_square_rgba(img: RgbaImage) -> RgbaImage {
    let (w, h) = img.dimensions();
    if w == h || w == 0 || h == 0 {
        return img;
    }
    let side = w.min(h);
    let x = (w - side) / 2;
    let y = (h - side) / 2;
    image::imageops::crop_imm(&img, x, y, side, side).to_image()
}

pub fn letterbox_crop_height_4x3(width: u32, height: u32) -> Option<u32> {
    if width == 0 || height == 0 {
        return None;
    }
    let ratio = width as f32 / height as f32;
    if (ratio - (4.0 / 3.0)).abs() > 0.05 {
        return None;
    }
    let target_h = (width * 9) / 16;
    if target_h == 0 || target_h >= height {
        return None;
    }
    Some(target_h)
}

/// Crops baked-in 12.5% top/bottom black letterbox bars from 4:3 YouTube
/// `sddefault.jpg` / `hqdefault.jpg` frames to crisp 16:9 (matching Android v0.0.21).
pub fn crop_letterbox_4x3_rgba(img: RgbaImage) -> RgbaImage {
    let (w, h) = img.dimensions();
    let Some(target_h) = letterbox_crop_height_4x3(w, h) else {
        return img;
    };
    let bar_h = (h - target_h) / 2;
    if bar_h < 4 || w < 16 {
        return img;
    }
    let sample_ys = [
        (bar_h / 4).max(1),
        (bar_h / 2).max(1),
        ((bar_h * 3) / 4).max(1),
        h - 1 - (bar_h / 4).max(1),
        h - 1 - (bar_h / 2).max(1),
        h - 1 - ((bar_h * 3) / 4).max(1),
    ];
    let steps = 12u32;
    for y in sample_ys {
        for i in 0..steps {
            let x = (((i as f32 + 0.5) * w as f32) / steps as f32) as u32;
            let px = img.get_pixel(x.min(w - 1), y.min(h - 1));
            if px[0] > 24 || px[1] > 24 || px[2] > 24 {
                return img;
            }
        }
    }
    image::imageops::crop_imm(&img, 0, bar_h, w, target_h).to_image()
}

#[cfg(test)]
mod tests {
    use super::*;
    use image::Rgba;

    #[test]
    fn upgrades_ytimg_and_google_urls() {
        assert_eq!(
            normalize_artwork_uri("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg"),
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg"
        );
        assert_eq!(
            normalize_artwork_uri("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg?sqp=abc"),
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg"
        );
        assert_eq!(
            normalize_artwork_uri("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"),
            "https://lh3.googleusercontent.com/abc=w800-h800-l90-rj"
        );
        assert_eq!(
            hd_artwork_candidates("https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg"),
            vec![
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg",
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            ]
        );
        let sq = center_crop_square_rgba(RgbaImage::from_pixel(64, 36, Rgba([1, 2, 3, 255])));
        assert_eq!(sq.dimensions(), (36, 36));
    }

    #[test]
    fn crops_black_letterbox_bars_on_4x3_images() {
        let mut img = RgbaImage::from_pixel(64, 48, Rgba([200, 50, 50, 255]));
        for y in 0..6 {
            for x in 0..64 {
                img.put_pixel(x, y, Rgba([0, 0, 0, 255]));
                img.put_pixel(x, 47 - y, Rgba([0, 0, 0, 255]));
            }
        }
        let cropped = crop_letterbox_4x3_rgba(img);
        assert_eq!(cropped.dimensions(), (64, 36));
        assert_eq!(cropped.get_pixel(32, 0)[0], 200);
    }
}
