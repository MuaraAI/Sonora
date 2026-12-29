use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub enum TrackSource {
    #[default]
    YouTube,
    Local,
}

impl TrackSource {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::YouTube => "YOUTUBE",
            Self::Local => "LOCAL",
        }
    }

    pub fn from_db(s: &str) -> Self {
        if s.eq_ignore_ascii_case("LOCAL") {
            Self::Local
        } else {
            Self::YouTube
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::YouTube => "YouTube",
            Self::Local => "Local",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Track {
    pub id: String,
    pub source: TrackSource,
    pub title: String,
    pub artist: String,
    pub album: Option<String>,
    pub duration_ms: u64,
    pub artwork_uri: Option<String>,
    pub local_path: Option<String>,
    pub is_liked: bool,
    pub liked_at: Option<i64>,
}

impl Track {
    pub fn video_id(&self) -> Option<&str> {
        let vid = self.id.strip_prefix("yt:")?;
        if vid.len() == 11
            && vid
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-')
        {
            Some(vid)
        } else {
            None
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Playlist {
    pub id: i64,
    pub name: String,
    pub track_count: usize,
    pub artworks: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PlaylistEntry {
    pub track: Track,
    pub position: i64,
    pub repeat_count: u8,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ListeningStat {
    pub track_id: String,
    pub title: String,
    pub artist: String,
    pub artwork_uri: Option<String>,
    pub total_ms: u64,
    pub play_count: u64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub enum AudioQuality {
    Low,
    #[default]
    Medium,
    High,
}

impl AudioQuality {
    pub fn next(self) -> Self {
        match self {
            Self::Low => Self::Medium,
            Self::Medium => Self::High,
            Self::High => Self::Low,
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::Low => "64 kbps",
            Self::Medium => "128 kbps",
            Self::High => "Best",
        }
    }

    pub fn from_str_lossy(s: &str) -> Self {
        match s {
            "Low" => Self::Low,
            "High" => Self::High,
            _ => Self::Medium,
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            Self::Low => "Low",
            Self::Medium => "Medium",
            Self::High => "High",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum RepeatMode {
    #[default]
    Off,
    All,
    One,
}

impl RepeatMode {
    pub fn next(self) -> Self {
        match self {
            Self::Off => Self::All,
            Self::All => Self::One,
            Self::One => Self::Off,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum StatsPeriod {
    Today,
    #[default]
    Week,
    Month,
    AllTime,
}

pub fn format_duration_ms(ms: u64) -> String {
    let total_sec = ms / 1000;
    let h = total_sec / 3600;
    let m = (total_sec % 3600) / 60;
    let s = total_sec % 60;
    if h > 0 {
        format!("{h}:{m:02}:{s:02}")
    } else {
        format!("{m}:{s:02}")
    }
}

pub fn format_duration_human(ms: u64) -> String {
    if ms == 0 {
        return "0m".to_string();
    }
    if ms < 60_000 {
        return "<1m".to_string();
    }
    let total_min = ms / 60_000;
    let h = total_min / 60;
    let m = total_min % 60;
    if h > 0 {
        format!("{h}h {m}m")
    } else {
        format!("{m}m")
    }
}

#[cfg(test)]
mod tests {
    use super::{format_duration_human, format_duration_ms};

    #[test]
    fn formats_durations() {
        assert_eq!(format_duration_ms(0), "0:00");
        assert_eq!(format_duration_ms(65_000), "1:05");
        assert_eq!(format_duration_ms(3_723_000), "1:02:03");
        assert_eq!(format_duration_human(0), "0m");
        assert_eq!(format_duration_human(30_000), "<1m");
        assert_eq!(format_duration_human(2_700_000), "45m");
        assert_eq!(format_duration_human(11_100_000), "3h 5m");
    }
}
