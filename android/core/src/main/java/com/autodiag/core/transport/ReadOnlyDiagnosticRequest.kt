package com.autodiag.core.transport

/**
 * Validated read-only ELM327 request. No arbitrary ASCII, UDS write service,
 * OBD clear/control service, raw CAN frame or payload can be represented.
 */
class ReadOnlyDiagnosticRequest private constructor(val command: String) {
    internal fun toWireBytes(): ByteArray = (command + "\r").toByteArray(Charsets.US_ASCII)

    override fun equals(other: Any?): Boolean = other is ReadOnlyDiagnosticRequest && command == other.command
    override fun hashCode(): Int = command.hashCode()
    override fun toString(): String = command

    companion object {
        private val safeAdapterCommands = setOf(
            "ATZ", "ATD", "ATE0", "ATL0", "ATH1", "ATSP0",
            "ATI", "ATDP", "ATDPN", "ATRV"
        )

        fun parse(input: String): ReadOnlyDiagnosticRequest {
            val command = input.trim().uppercase().replace(Regex("\\s+"), "")
            require(command.isNotEmpty()) { "DIAGNOSTIC_REQUEST_EMPTY" }
            require(command.length <= 8 && command.all { it in '0'..'9' || it in 'A'..'F' } ||
                command in safeAdapterCommands) {
                "DIAGNOSTIC_REQUEST_NOT_ALLOWLISTED"
            }
            if (command.startsWith("AT")) {
                require(command in safeAdapterCommands) { "ELM_ADAPTER_COMMAND_NOT_ALLOWLISTED" }
                return ReadOnlyDiagnosticRequest(command)
            }

            val allowed = when {
                command.matches(Regex("01[0-9A-F]{2}")) -> true
                command.matches(Regex("02[0-9A-F]{4}")) -> true
                command in setOf("03", "07", "0A") -> true
                command.matches(Regex("(05|06|09)[0-9A-F]{2}")) -> true
                else -> false
            }
            require(allowed) { "OBD_SERVICE_NOT_READ_ONLY_OR_INVALID_FORMAT" }
            return ReadOnlyDiagnosticRequest(command)
        }
    }
}
