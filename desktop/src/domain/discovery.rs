use crate::domain::models::Track;
use rand::seq::SliceRandom;
use std::collections::HashSet;

const MAX_SINGLE_DURATION_MS: u64 = 10 * 60 * 1000;

const BLOCKED_KEYWORDS: &[&str] = &[
    "full album",
    "compilation",
    "kumpulan",
    "playlist",
    "1 hour",
    "2 hour",
    "3 hour",
    "nonstop",
    "non stop",
    "megamix",
    "medley",
    "mixtape",
];

const EXPLORE_POOL: &[&str] = &[
    "Hindia",
    "hipdut",
    "Nadin Amizah",
    "Tulus",
    "Bernadya",
    ".Feast",
    "nightcore",
    "indie indonesia",
    "lo-fi beats",
    "pop indonesia",
    "LANY",
    "Billie Eilish",
    "The Weeknd",
    "Daniel Caesar",
    "Juicy Luicy",
    "Sheila On 7",
];

pub fn build_discovery_queries(top_artists: &[String], liked_artists: &[String]) -> Vec<String> {
    let mut rng = rand::rng();
    let ignored = ["", "youtube", "unknown artist", "local audio", "local folder"];

    let mut personal: Vec<String> = top_artists
        .iter()
        .take(5)
        .chain(liked_artists.iter().take(5))
        .map(|s| s.trim().to_string())
        .filter(|s| s.len() >= 2 && !ignored.contains(&s.to_ascii_lowercase().as_str()))
        .collect();
    personal.shuffle(&mut rng);

    let mut explore: Vec<&str> = EXPLORE_POOL.to_vec();
    explore.shuffle(&mut rng);

    let mut picked = Vec::new();
    if let Some(first) = personal.into_iter().next() {
        picked.push(first);
    }
    for q in explore {
        if picked.len() >= 2 {
            break;
        }
        if !picked.iter().any(|p| p.eq_ignore_ascii_case(q)) {
            picked.push(q.to_string());
        }
    }
    picked
}

pub fn filter_single_tracks(tracks: Vec<Track>) -> Vec<Track> {
    let mut seen_ids = HashSet::new();
    let mut seen_titles = HashSet::new();
    let mut out: Vec<Track> = tracks
        .into_iter()
        .filter(|t| {
            if t.duration_ms > MAX_SINGLE_DURATION_MS {
                return false;
            }
            let lower = t.title.to_ascii_lowercase();
            if BLOCKED_KEYWORDS.iter().any(|kw| lower.contains(kw)) {
                return false;
            }
            if !seen_ids.insert(t.id.clone()) {
                return false;
            }
            let key = (
                t.title.trim().to_ascii_lowercase(),
                t.artist.trim().to_ascii_lowercase(),
            );
            seen_titles.insert(key)
        })
        .collect();
    out.shuffle(&mut rand::rng());
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::models::TrackSource;

    fn mk(id: &str, title: &str, dur_ms: u64) -> Track {
        Track {
            id: id.into(),
            source: TrackSource::YouTube,
            title: title.into(),
            artist: "Artist".into(),
            album: None,
            duration_ms: dur_ms,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        }
    }

    #[test]
    fn filters_compilations_and_long_mixes() {
        let filtered = filter_single_tracks(vec![
            mk("a", "Normal Song", 180_000),
            mk("b", "1 Hour Lo-Fi Nonstop", 200_000),
            mk("c", "Too Long", 15 * 60 * 1000),
            mk("a", "Duplicate", 180_000),
        ]);
        assert_eq!(filtered.len(), 1);
        assert_eq!(filtered[0].id, "a");
    }

    #[test]
    fn picks_two_discovery_queries() {
        let qs = build_discovery_queries(&["Hindia".into()], &[]);
        assert_eq!(qs.len(), 2);
    }
}
