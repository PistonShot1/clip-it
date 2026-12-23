package co.quantyr.clipit.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Clip history (sent and received) in the platform's SQLite. */
class ClipDb(context: Context) : SQLiteOpenHelper(context, "clips.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE clips (
                id TEXT PRIMARY KEY,
                direction TEXT NOT NULL,
                text TEXT NOT NULL,
                device TEXT NOT NULL,
                ts INTEGER NOT NULL
            )"""
        )
        db.execSQL("CREATE INDEX clips_ts ON clips(ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    /** Newest first. */
    fun all(limit: Int = MAX_CLIPS): List<HistoryItem> =
        readableDatabase.rawQuery(
            "SELECT id, direction, text, device, ts FROM clips ORDER BY ts DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(HistoryItem(c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getString(0)))
            }
        }

    fun insert(item: HistoryItem) {
        val db = writableDatabase
        db.insertWithOnConflict(
            "clips", null,
            ContentValues().apply {
                put("id", item.id); put("direction", item.direction); put("text", item.text)
                put("device", item.device); put("ts", item.ts)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        // Keep the newest MAX_CLIPS.
        db.execSQL("DELETE FROM clips WHERE id NOT IN (SELECT id FROM clips ORDER BY ts DESC LIMIT $MAX_CLIPS)")
    }

    fun delete(id: String) {
        writableDatabase.delete("clips", "id = ?", arrayOf(id))
    }

    fun clear() {
        writableDatabase.delete("clips", null, null)
    }

    /** Deletes clips copied before [cutoffMs] (Unix ms). */
    fun deleteOlderThan(cutoffMs: Long) {
        writableDatabase.delete("clips", "ts < ?", arrayOf(cutoffMs.toString()))
    }

    companion object {
        const val MAX_CLIPS = 1000
    }
}
