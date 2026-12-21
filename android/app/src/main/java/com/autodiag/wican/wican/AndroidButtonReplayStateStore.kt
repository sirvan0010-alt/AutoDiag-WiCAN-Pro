package com.autodiag.wican.wican

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.autodiag.core.buttons.ButtonReplayStateStore

/** Durable atomic replay counters and bounded event-ID deduplication. */
class AndroidButtonReplayStateStore(context: Context) : ButtonReplayStateStore, AutoCloseable {
    private val helper = ReplayDatabase(context.applicationContext)

    @Synchronized
    override fun lastCounter(deviceId: String): Long? {
        require(deviceId.isNotBlank())
        return lastCounter(helper.readableDatabase, deviceId)
    }

    @Synchronized
    override fun acceptIfNew(deviceId: String, monotonicCounter: Long, eventId: String): Boolean {
        require(deviceId.isNotBlank() && eventId.isNotBlank())
        require(monotonicCounter >= 0L)
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            if (existsEvent(db, eventId)) return false
            val previous = lastCounter(db, deviceId)
            if (previous != null && monotonicCounter <= previous) return false

            if (previous == null) {
                db.execSQL(
                    "INSERT INTO replay_counters(device_id,last_counter) VALUES(?,?)",
                    arrayOf(deviceId, monotonicCounter)
                )
            } else {
                db.execSQL(
                    "UPDATE replay_counters SET last_counter=? WHERE device_id=?",
                    arrayOf(monotonicCounter, deviceId)
                )
            }
            db.execSQL(
                "INSERT INTO replay_events(event_id,device_id,counter) VALUES(?,?,?)",
                arrayOf(eventId, deviceId, monotonicCounter)
            )
            pruneOldEvents(db, deviceId)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    override fun close() = helper.close()

    private fun existsEvent(db: SQLiteDatabase, eventId: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM replay_events WHERE event_id=? LIMIT 1",
            arrayOf(eventId)
        ).use { it.moveToFirst() }

    private fun lastCounter(db: SQLiteDatabase, deviceId: String): Long? =
        db.rawQuery(
            "SELECT last_counter FROM replay_counters WHERE device_id=?",
            arrayOf(deviceId)
        ).use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun pruneOldEvents(db: SQLiteDatabase, deviceId: String) {
        val staleIds = mutableListOf<String>()
        db.rawQuery(
            "SELECT event_id FROM replay_events WHERE device_id=? ORDER BY rowid DESC LIMIT -1 OFFSET ?",
            arrayOf(deviceId, MAX_EVENT_IDS_PER_DEVICE.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) staleIds += cursor.getString(0)
        }
        staleIds.forEach { id ->
            db.delete("replay_events", "event_id=?", arrayOf(id))
        }
    }

    private class ReplayDatabase(context: Context) : SQLiteOpenHelper(
        context,
        "button-replay-state-v1.db",
        null,
        DATABASE_VERSION
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE replay_counters(device_id TEXT PRIMARY KEY NOT NULL,last_counter INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE replay_events(event_id TEXT PRIMARY KEY NOT NULL,device_id TEXT NOT NULL,counter INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX replay_events_device_idx ON replay_events(device_id)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // No destructive fallback: future schema migrations must preserve replay state.
            throw IllegalStateException("UNSUPPORTED_REPLAY_DB_MIGRATION:" + oldVersion + "->" + newVersion)
        }

        private companion object {
            const val DATABASE_VERSION = 1
        }
    }

    private companion object {
        const val MAX_EVENT_IDS_PER_DEVICE = 2_048
    }
}
