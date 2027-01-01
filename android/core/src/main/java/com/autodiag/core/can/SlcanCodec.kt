package com.autodiag.core.can

/** Strict Lawicel SLCAN codec for classic CAN data and remote frames. */
object SlcanCodec {
    fun decode(line: String, timestampNanos: Long? = null): CanFrame? {
        val value = line.removeSuffix("\r\n").removeSuffix("\r").removeSuffix("\n")
        if (value.length < 2 || value.any { it.isWhitespace() }) return null
        val type = value[0]
        val extended = type == 'T' || type == 'R'
        val remote = type == 'r' || type == 'R'
        if (type !in charArrayOf('t', 'T', 'r', 'R')) return null
        val idDigits = if (extended) 8 else 3
        val headerLength = 1 + idDigits + 1
        if (value.length < headerLength) return null
        val id = value.substring(1, 1 + idDigits).toLongOrNull(16) ?: return null
        val maxId = if (extended) 0x1FFFFFFF else 0x7FF
        if (id !in 0..maxId) return null
        val dlc = value[1 + idDigits].digitToIntOrNull(16) ?: return null
        if (dlc !in 0..8) return null
        if (remote) {
            if (value.length != headerLength) return null
            return CanFrame(id, timestampNanos = timestampNanos, isExtended = extended, isRemote = true, remoteDlc = dlc)
        }
        if (value.length != headerLength + dlc * 2) return null
        val data = ByteArray(dlc)
        for (i in 0 until dlc) {
            val byte = value.substring(headerLength + i * 2, headerLength + i * 2 + 2).toIntOrNull(16) ?: return null
            data[i] = byte.toByte()
        }
        return CanFrame(id, data, timestampNanos, extended, false)
    }

    fun encode(frame: CanFrame): String {
        val type = when {
            frame.isExtended && frame.isRemote -> 'R'
            frame.isExtended -> 'T'
            frame.isRemote -> 'r'
            else -> 't'
        }
        val width = if (frame.isExtended) 8 else 3
        val id = frame.id.toString(16).uppercase().padStart(width, '0')
        val payload = if (frame.isRemote) "" else frame.hex().replace(" ", "")
        return "$type$id${frame.dataLength.toString(16).uppercase()}$payload\r"
    }

    /** Bounded incremental decoder. Malformed input is surfaced as an Error event. */
    class StreamDecoder(private val maxLineLength: Int = 32) {
        private val pending = StringBuilder()
        private var dropping = false

        init { require(maxLineLength >= 10) }

        fun accept(chunk: ByteArray, timestampNanos: Long? = null): List<CanFrame> =
            accept(chunk.toString(Charsets.US_ASCII), timestampNanos)

        fun accept(chunk: String, timestampNanos: Long? = null): List<CanFrame> =
            acceptEvents(chunk, timestampNanos).mapNotNull { (it as? SlcanParser.Event.Frame)?.frame }

        fun acceptEvents(chunk: String, timestampNanos: Long? = null): List<SlcanParser.Event> {
            val events = mutableListOf<SlcanParser.Event>()
            for (char in chunk) {
                when (char) {
                    '\r' -> {
                        if (dropping) events += SlcanParser.Event.Error("", "SLCAN frame exceeds maximum length")
                        else if (pending.isNotEmpty()) {
                            val raw = pending.toString()
                            val frame = decode(raw, timestampNanos)
                            events += if (frame == null) SlcanParser.Event.Error(raw, "Malformed or unsupported SLCAN frame")
                                else SlcanParser.Event.Frame(frame)
                        }
                        pending.setLength(0)
                        dropping = false
                    }
                    '\n' -> Unit
                    else -> if (!dropping) {
                        if (pending.length >= maxLineLength) {
                            pending.setLength(0)
                            dropping = true
                        } else pending.append(char)
                    }
                }
            }
            return events
        }

        fun reset() {
            pending.setLength(0)
            dropping = false
        }
    }
}
