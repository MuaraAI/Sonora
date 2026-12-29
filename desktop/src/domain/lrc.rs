#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LyricLine {
    pub time_ms: Option<u64>,
    pub text: String,
}

pub fn parse_lrc(raw: &str) -> Vec<LyricLine> {
    let mut lines = Vec::new();
    for line in raw.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        let mut rest = trimmed;
        let mut stamps = Vec::new();
        while let Some((ts, after)) = parse_timestamp_prefix(rest) {
            stamps.push(ts);
            rest = after;
        }
        if !stamps.is_empty() {
            let clean = rest.trim();
            if !clean.is_empty() {
                for ts in stamps {
                    lines.push(LyricLine {
                        time_ms: Some(ts),
                        text: clean.to_string(),
                    });
                }
            }
        } else if !(trimmed.starts_with('[') && trimmed.ends_with(']') && trimmed.contains(':')) {
            lines.push(LyricLine {
                time_ms: None,
                text: trimmed.to_string(),
            });
        }
    }
    if lines.iter().any(|l| l.time_ms.is_some()) {
        lines.sort_by_key(|l| l.time_ms.unwrap_or(u64::MAX));
    }
    lines
}

pub fn active_line_index(lines: &[LyricLine], position_ms: u64) -> Option<usize> {
    let mut best = None;
    for (idx, line) in lines.iter().enumerate() {
        if let Some(t) = line.time_ms {
            if t <= position_ms {
                best = Some(idx);
            } else {
                break;
            }
        }
    }
    best
}

fn parse_timestamp_prefix(s: &str) -> Option<(u64, &str)> {
    if !s.starts_with('[') {
        return None;
    }
    let close = s.find(']')?;
    let inner = &s[1..close];
    let (min_str, sec_part) = inner.split_once(':')?;
    let mins: u64 = min_str.trim().parse().ok()?;
    let (sec_str, frac_str) = match sec_part.split_once('.') {
        Some((s, f)) => (s, Some(f)),
        None => (sec_part, None),
    };
    let secs: u64 = sec_str.trim().parse().ok()?;
    let millis: u64 = match frac_str {
        Some(f) if f.len() == 1 => f.parse::<u64>().ok()? * 100,
        Some(f) if f.len() == 2 => f.parse::<u64>().ok()? * 10,
        Some(f) if f.len() >= 3 => {
            let prefix: String = f.chars().take(3).collect();
            if prefix.len() == 3 {
                prefix.parse::<u64>().ok()?
            } else {
                return None;
            }
        }
        _ => 0,
    };
    Some((mins * 60_000 + secs * 1000 + millis, &s[close + 1..]))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_synced_lrc_and_finds_active_line() {
        let sample = "[ti:Demo]\n[00:10.50]First line\n[00:20.00]Second line\n";
        let lines = parse_lrc(sample);
        assert_eq!(lines.len(), 2);
        assert_eq!(lines[0].time_ms, Some(10_500));
        assert_eq!(active_line_index(&lines, 9_000), None);
        assert_eq!(active_line_index(&lines, 12_000), Some(0));
        assert_eq!(active_line_index(&lines, 25_000), Some(1));
    }

    #[test]
    fn parses_multi_timestamp_lrc_lines() {
        let sample = "[00:12.00][01:30.50]Chorus line\n";
        let lines = parse_lrc(sample);
        assert_eq!(lines.len(), 2);
        assert_eq!(lines[0].time_ms, Some(12_000));
        assert_eq!(lines[0].text, "Chorus line");
        assert_eq!(lines[1].time_ms, Some(90_500));
        assert_eq!(lines[1].text, "Chorus line");
    }
}
