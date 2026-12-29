use super::models::{RepeatMode, Track};
use rand::Rng;

#[derive(Debug, Default)]
pub struct QueueManager {
    pub items: Vec<Track>,
    pub repeat_targets: Vec<u8>,
    pub current_index: Option<usize>,
    pub current_iteration: u8,
    pub shuffle: bool,
    pub repeat_mode: RepeatMode,
    shuffle_history: Vec<usize>,
}

impl QueueManager {
    pub fn set_queue(&mut self, tracks: Vec<Track>, start_index: usize, repeat_counts: Vec<u8>) {
        let len = tracks.len();
        self.items = tracks;
        self.repeat_targets = (0..len)
            .map(|i| repeat_counts.get(i).copied().unwrap_or(1).clamp(1, 20))
            .collect();
        self.current_index = if len == 0 {
            None
        } else {
            Some(start_index.min(len - 1))
        };
        self.current_iteration = 1;
        self.shuffle_history.clear();
    }

    pub fn current(&self) -> Option<&Track> {
        self.current_index.and_then(|i| self.items.get(i))
    }

    pub fn current_repeat_target(&self) -> u8 {
        self.current_index
            .and_then(|i| self.repeat_targets.get(i).copied())
            .unwrap_or(1)
    }

    pub fn add_to_end(&mut self, track: Track) {
        self.items.push(track);
        self.repeat_targets.push(1);
        if self.current_index.is_none() {
            self.current_index = Some(0);
            self.current_iteration = 1;
        }
    }

    pub fn play_next(&mut self, track: Track) {
        let insert_at = self
            .current_index
            .map(|i| i + 1)
            .unwrap_or(0)
            .min(self.items.len());
        self.items.insert(insert_at, track);
        self.repeat_targets.insert(insert_at, 1);
        if self.current_index.is_none() {
            self.current_index = Some(0);
            self.current_iteration = 1;
        }
    }

    pub fn insert_at(&mut self, index: usize, track: Track, repeat_count: u8) {
        let pos = index.min(self.items.len());
        self.items.insert(pos, track);
        self.repeat_targets.insert(pos, repeat_count.clamp(1, 20));
        if let Some(cur) = self.current_index {
            if pos <= cur {
                self.current_index = Some(cur + 1);
            }
        } else {
            self.current_index = Some(pos);
            self.current_iteration = 1;
        }
    }

    pub fn remove_at(&mut self, index: usize) -> Option<Track> {
        if index >= self.items.len() {
            return None;
        }
        let was_current = self.current_index == Some(index);
        let removed = self.items.remove(index);
        self.repeat_targets.remove(index);
        self.shuffle_history.retain(|&h| h != index);
        for h in &mut self.shuffle_history {
            if *h > index {
                *h -= 1;
            }
        }
        self.current_index = match self.current_index {
            None => None,
            Some(_) if self.items.is_empty() => None,
            Some(cur) if index < cur => Some(cur - 1),
            Some(cur) if index == cur => Some(cur.min(self.items.len() - 1)),
            Some(cur) => Some(cur),
        };
        if was_current {
            self.current_iteration = 1;
        }
        Some(removed)
    }

    pub fn move_item(&mut self, from: usize, to: usize) {
        if from >= self.items.len() || to >= self.items.len() || from == to {
            return;
        }
        let track = self.items.remove(from);
        let rep = self.repeat_targets.remove(from);
        self.items.insert(to, track);
        self.repeat_targets.insert(to, rep);
        self.current_index = self.current_index.map(|cur| {
            if cur == from {
                to
            } else if from < cur && to >= cur {
                cur - 1
            } else if from > cur && to <= cur {
                cur + 1
            } else {
                cur
            }
        });
    }

    pub fn skip_to(&mut self, index: usize) -> Option<&Track> {
        if index >= self.items.len() {
            return None;
        }
        self.current_index = Some(index);
        self.current_iteration = 1;
        self.current()
    }

    pub fn next(&mut self, auto_advance: bool) -> Option<&Track> {
        let cur = self.current_index?;
        if self.items.is_empty() {
            return None;
        }
        if auto_advance {
            if self.repeat_mode == RepeatMode::One {
                return self.current();
            }
            let target = self.current_repeat_target();
            if self.current_iteration < target {
                self.current_iteration += 1;
                return self.current();
            }
        }
        self.current_iteration = 1;
        let next_idx = if self.shuffle && self.items.len() > 1 {
            self.shuffle_history.push(cur);
            if self.shuffle_history.len() > 50 {
                self.shuffle_history.remove(0);
            }
            let mut rng = rand::rng();
            let mut candidate = cur;
            while candidate == cur {
                candidate = rng.random_range(0..self.items.len());
            }
            candidate
        } else if cur + 1 < self.items.len() {
            cur + 1
        } else if self.repeat_mode == RepeatMode::All || !auto_advance {
            0
        } else {
            return None;
        };
        self.current_index = Some(next_idx);
        self.current()
    }

    pub fn previous(&mut self) -> Option<&Track> {
        let cur = self.current_index?;
        if self.items.is_empty() {
            return None;
        }
        self.current_iteration = 1;
        let prev_idx = if self.shuffle {
            if let Some(prev) = self.shuffle_history.pop() {
                if prev < self.items.len() {
                    prev
                } else {
                    cur.saturating_sub(1)
                }
            } else if cur > 0 {
                cur - 1
            } else {
                self.items.len() - 1
            }
        } else if cur > 0 {
            cur - 1
        } else {
            self.items.len() - 1
        };
        self.current_index = Some(prev_idx);
        self.current()
    }

    pub fn clear(&mut self) {
        self.items.clear();
        self.repeat_targets.clear();
        self.shuffle_history.clear();
        self.current_index = None;
        self.current_iteration = 1;
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::models::TrackSource;

    fn sample(id: &str) -> Track {
        Track {
            id: id.to_string(),
            source: TrackSource::YouTube,
            title: id.to_string(),
            artist: "Artist".to_string(),
            album: None,
            duration_ms: 180_000,
            artwork_uri: None,
            local_path: None,
            is_liked: false,
            liked_at: None,
        }
    }

    #[test]
    fn honors_per_track_repeat_count_before_advancing() {
        let mut q = QueueManager::default();
        q.set_queue(vec![sample("a"), sample("b")], 0, vec![3, 1]);
        assert_eq!(q.next(true).unwrap().id, "a");
        assert_eq!(q.current_iteration, 2);
        assert_eq!(q.next(true).unwrap().id, "a");
        assert_eq!(q.current_iteration, 3);
        assert_eq!(q.next(true).unwrap().id, "b");
        assert_eq!(q.current_iteration, 1);
        assert!(q.next(true).is_none());
    }

    #[test]
    fn move_item_tracks_current_index() {
        let mut q = QueueManager::default();
        q.set_queue(vec![sample("a"), sample("b"), sample("c")], 1, vec![]);
        q.move_item(1, 0);
        assert_eq!(q.current().unwrap().id, "b");
        assert_eq!(q.current_index, Some(0));
    }

    #[test]
    fn remove_before_current_preserves_iteration() {
        let mut q = QueueManager::default();
        q.set_queue(vec![sample("a"), sample("b")], 1, vec![1, 3]);
        assert_eq!(q.next(true).unwrap().id, "b");
        assert_eq!(q.current_iteration, 2);
        q.remove_at(0);
        assert_eq!(q.current().unwrap().id, "b");
        assert_eq!(q.current_iteration, 2);
    }

    #[test]
    fn shuffle_previous_uses_history() {
        let mut q = QueueManager::default();
        q.set_queue(vec![sample("a"), sample("b"), sample("c"), sample("d")], 0, vec![]);
        q.shuffle = true;
        let next_id = q.next(false).unwrap().id.clone();
        assert_ne!(next_id, "a");
        assert_eq!(q.previous().unwrap().id, "a");
    }
}
