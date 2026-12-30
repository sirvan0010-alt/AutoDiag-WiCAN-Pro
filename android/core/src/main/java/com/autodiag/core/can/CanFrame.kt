package com.autodiag.core.can

/** Immutable classic CAN 2.0 frame used by the diagnostic and analysis pipeline. */
data class CanFrame(
    val id: Long,
    val data: ByteArray = byteArrayOf(),
    val timestampNanos: Long? = null,
    val isExtended: Boolean = false,
    val isRemote: Boolean = false,
    /** Requested payload length for a remote frame; remote frames carry no data bytes. */
    val remoteDlc: Int? = null
) {
    init {
        val maxId = if (isExtended) 0x1FFFFFFF else 0x7FF
        require(id in 0..maxId) { "CAN identifier out of range" }
        require(data.size <= 8) { "Classic CAN payload must be <= 8 bytes" }
        if (isRemote) {
            require(data.isEmpty()) { "Remote CAN frames must not contain payload bytes" }
            require(remoteDlc != null && remoteDlc in 0..8) { "Remote CAN frame requires DLC in range 0..8" }
        } else {
            require(remoteDlc == null) { "remoteDlc is only valid for remote CAN frames" }
        }
    }

    val dataLength: Int get() = if (isRemote) requireNotNull(remoteDlc) else data.size

    fun hex(): String = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    override fun equals(other: Any?): Boolean = other is CanFrame &&
        id == other.id && data.contentEquals(other.data) &&
        timestampNanos == other.timestampNanos && isExtended == other.isExtended &&
        isRemote == other.isRemote && remoteDlc == other.remoteDlc

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + (timestampNanos?.hashCode() ?: 0)
        result = 31 * result + isExtended.hashCode()
        result = 31 * result + isRemote.hashCode()
        result = 31 * result + (remoteDlc ?: 0)
        return result
    }
}
