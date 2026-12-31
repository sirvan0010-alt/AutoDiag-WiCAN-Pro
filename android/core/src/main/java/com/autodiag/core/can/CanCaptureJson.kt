package com.autodiag.core.can

import org.json.JSONArray
import org.json.JSONObject

/** Deterministic JSON representation of a captured CAN session for evidence artifacts. */
object CanCaptureJson {
    const val FORMAT = "autodiag-can-capture-v1"
    fun encode(session: CanCaptureSession): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("startedAtNanos", session.startedAtNanos)
            .put("droppedRecords", session.droppedRecords)
            .put("timestampRegressions", session.timestampRegressions)
            .put("frameCount", session.frameCount)
        session.startedAtEpochMillis?.let { root.put("startedAtEpochMillis", it) }
        val records = JSONArray()
        session.records.forEach { record ->
            val frame = record.frame
            val item = JSONObject()
                .put("timestampNanos", record.timestampNanos)
                .put("frameTimestampNanos", frame.timestampNanos ?: JSONObject.NULL)
                .put("canId", frame.id)
                .put("extended", frame.isExtended)
                .put("remote", frame.isRemote)
                .put("data", frame.data.joinToString("") { "%02X".format(it.toInt() and 0xFF) })
            frame.remoteDlc?.let { item.put("remoteDlc", it) }
            records.put(item)
        }
        return root.put("records", records).toString()
    }
    fun decode(json: String): CanCaptureSession {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "Unsupported CAN capture format" }
        val recordsJson = root.optJSONArray("records")
            ?: throw IllegalArgumentException("Capture records are missing")
        val records = buildList(recordsJson.length()) {
            for (index in 0 until recordsJson.length()) {
                val item = recordsJson.getJSONObject(index)
                val hex = item.optString("data")
                require(hex.length % 2 == 0 && hex.all { it.digitToIntOrNull(16) != null }) {
                    "Invalid CAN payload hex"
                }
                val data = ByteArray(hex.length / 2) { offset ->
                    hex.substring(offset * 2, offset * 2 + 2).toInt(16).toByte()
                }
                val remote = item.optBoolean("remote", false)
                val frameTimestamp = when {
                    !item.has("frameTimestampNanos") -> item.getLong("timestampNanos")
                    item.isNull("frameTimestampNanos") -> null
                    else -> item.getLong("frameTimestampNanos")
                }
                add(CanCaptureRecord(item.getLong("timestampNanos"), CanFrame(
                    id = item.getLong("canId"), data = data, timestampNanos = frameTimestamp,
                    isExtended = item.optBoolean("extended", false), isRemote = remote,
                    remoteDlc = if (remote) item.optInt("remoteDlc", 0) else null
                )))
            }
        }
        require(root.getInt("frameCount") == records.size) { "Capture frame count mismatch" }
        val dropped = root.optLong("droppedRecords", 0L)
        val regressions = root.optLong("timestampRegressions", 0L)
        require(dropped >= 0L && regressions >= 0L) { "Invalid capture-quality counters" }
        return CanCaptureSession(root.getLong("startedAtNanos"), records, dropped, regressions,
            if (root.has("startedAtEpochMillis")) root.getLong("startedAtEpochMillis") else null)
    }
}
