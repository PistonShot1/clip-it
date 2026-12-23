//! Clip history (sent and received) in SQLite, next to clipit.json.

use std::path::Path;

use rusqlite::{params, Connection};

use crate::engine::HistoryItem;

pub const MAX_CLIPS: usize = 1000;

pub struct ClipDb {
    conn: Option<Connection>,
}

impl ClipDb {
    pub fn open(dir: &Path) -> Self {
        let conn = Connection::open(dir.join("clips.sqlite"))
            .and_then(|c| {
                c.execute_batch(
                    // Overwrite deleted clips on disk: they can be passwords.
                    "PRAGMA secure_delete = ON;
                    CREATE TABLE IF NOT EXISTS clips (
                        id TEXT PRIMARY KEY,
                        direction TEXT NOT NULL,
                        text TEXT NOT NULL,
                        device TEXT NOT NULL,
                        ts INTEGER NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS clips_ts ON clips(ts);",
                )?;
                Ok(c)
            })
            .map_err(|e| eprintln!("[clipit] clip history unavailable: {e}"))
            .ok();
        Self { conn }
    }

    /// Newest first.
    pub fn all(&self) -> Vec<HistoryItem> {
        let Some(c) = &self.conn else { return vec![] };
        let Ok(mut stmt) = c.prepare("SELECT id, direction, text, device, ts FROM clips ORDER BY ts DESC LIMIT ?1") else {
            return vec![];
        };
        stmt.query_map([MAX_CLIPS as i64], |r| {
            let dir: String = r.get(1)?;
            Ok(HistoryItem::new(r.get(0)?, if dir == "in" { "in" } else { "out" }, r.get(2)?, r.get(3)?, r.get(4)?))
        })
        .map(|rows| rows.flatten().collect())
        .unwrap_or_default()
    }

    /// Deletes clips copied before `cutoff_ms` (Unix ms).
    pub fn delete_older_than(&self, cutoff_ms: i64) {
        let Some(c) = &self.conn else { return };
        let _ = c.execute("DELETE FROM clips WHERE ts < ?1", [cutoff_ms]);
    }

    pub fn delete(&self, id: &str) {
        let Some(c) = &self.conn else { return };
        let _ = c.execute("DELETE FROM clips WHERE id = ?1", [id]);
    }

    pub fn delete_all(&self) {
        let Some(c) = &self.conn else { return };
        let _ = c.execute("DELETE FROM clips", []);
    }

    pub fn insert(&self, h: &HistoryItem) {
        let Some(c) = &self.conn else { return };
        let _ = c.execute(
            "INSERT OR REPLACE INTO clips (id, direction, text, device, ts) VALUES (?1, ?2, ?3, ?4, ?5)",
            params![h.id, h.direction, h.text, h.device, h.ts],
        );
        let _ = c.execute(
            "DELETE FROM clips WHERE id NOT IN (SELECT id FROM clips ORDER BY ts DESC LIMIT ?1)",
            [MAX_CLIPS as i64],
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn delete_older_than_keeps_newer_clips() {
        let dir = std::env::temp_dir().join(format!("clipit-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();
        let db = ClipDb::open(&dir);
        db.insert(&HistoryItem::new("old".into(), "in", "a".into(), "d".into(), 1_000));
        db.insert(&HistoryItem::new("new".into(), "out", "b".into(), "d".into(), 5_000));
        db.delete_older_than(2_000);
        let ids: Vec<String> = db.all().into_iter().map(|h| h.id).collect();
        assert_eq!(ids, vec!["new".to_string()]);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn delete_removes_one_clip_and_delete_all_the_rest() {
        let dir = std::env::temp_dir().join(format!("clipit-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();
        let db = ClipDb::open(&dir);
        for (id, ts) in [("a", 1), ("b", 2), ("c", 3)] {
            db.insert(&HistoryItem::new(id.into(), "in", "t".into(), "d".into(), ts));
        }
        db.delete("b");
        let ids: Vec<String> = db.all().into_iter().map(|h| h.id).collect();
        assert_eq!(ids, vec!["c".to_string(), "a".to_string()]);
        db.delete_all();
        assert!(db.all().is_empty());
        let _ = std::fs::remove_dir_all(&dir);
    }
}
