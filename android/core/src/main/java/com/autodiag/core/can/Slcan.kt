package com.autodiag.core.can

/** Incremental SLCAN parser with explicit malformed-input diagnostics and bounded buffering. */
class SlcanParser {
    sealed interface Event {
        data class Frame(val frame: CanFrame) : Event
        data class Error(val raw: String, val reason: String) : Event
    }

    private val line = StringBuilder()
    private var dropping = false

    fun accept(bytes: ByteArray): List<Event> {
        val events = mutableListOf<Event>()
        for (byte in bytes) {
            when (byte.toInt() and 0xFF) {
                0x0D -> {
                    if (dropping) events += Event.Error("", "SLCAN frame exceeds maximum length")
                    else if (line.isNotEmpty()) events += parse(line.toString())
                    line.setLength(0)
                    dropping = false
                }
                0x0A -> Unit
                else -> if (!dropping) {
                    if (line.length >= MAX_LINE_LENGTH) {
                        line.setLength(0)
                        dropping = true
                    } else line.append((byte.toInt() and 0xFF).toChar())
                }
            }
        }
        return events
    }

    fun reset() {
        line.setLength(0)
        dropping = false
    }

    private fun parse(raw: String): Event {
        val type = raw[0]
        val extended = type == 'T' || type == 'R'
        val remote = type == 'r' || type == 'R'
        if (type !in charArrayOf('t', 'T', 'r', 'R')) return Event.Error(raw, "Unsupported SLCAN frame type")
        val idDigits = if (extended) 8 else 3
        val headerLength = 1 + idDigits + 1
        if (raw.length < headerLength) return Event.Error(raw, "Truncated SLCAN frame")
        val id = raw.substring(1, 1 + idDigits).toLongOrNull(16)
            ?: return Event.Error(raw, "Invalid CAN identifier")
        val maxId = if (extended) 0x1FFFFFFF else 0x7FF
        if (id !in 0..maxId) return Event.Error(raw, "CAN identifier out of range")
        val dlc = raw[1 + idDigits].digitToIntOrNull(16)
            ?: return Event.Error(raw, "Invalid DLC")
        if (dlc !in 0..8) return Event.Error(raw, "DLC out of range")
        val expectedLength = headerLength + if (remote) 0 else dlc * 2
        if (raw.length != expectedLength) return Event.Error(raw, "SLCAN payload length mismatch")
        val data = if (remote) ByteArray(0) else ByteArray(dlc) { index ->
            raw.substring(headerLength + index * 2, headerLength + index * 2 + 2).toIntOrNull(16)?.toByte()
                ?: return Event.Error(raw, "Invalid CAN data byte at index $index")
        }
        return Event.Frame(CanFrame(id, data, System.nanoTime(), extended, remote, if (remote) dlc else null))
    }

    private companion object { const val MAX_LINE_LENGTH = 32 }
}
