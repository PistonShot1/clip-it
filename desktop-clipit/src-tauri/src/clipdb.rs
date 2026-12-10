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
                    "CREATE TABLE IF NOT EXISTS clips (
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
