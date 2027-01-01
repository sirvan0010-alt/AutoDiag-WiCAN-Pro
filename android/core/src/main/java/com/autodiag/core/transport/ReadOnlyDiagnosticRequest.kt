package com.autodiag.core.transport

/**
 * Validated read-only ELM327 request. The constructor is private so callers
 * cannot manufacture arbitrary transport bytes. Only supported adapter
 * setup/query commands and read-only OBD services are accepted.
 */
class ReadOnlyDiagnosticRequest private constructor(val command: String) {
    internal fun toWireBytes(): ByteArray =
        (command + "\r").toByteArray(Charsets.US_ASCII)

    companion object {
        private val adapterCommands = setOf(
            "ATZ", "ATE0", "ATL0", "ATH1", "ATSP0", "ATI", "ATDP", "ATDPN", "ATRV"
        )
        private val readOnlyObdCommand =
            Regex("^(?:01[0-9A-F]{2}|06[0-9A-F]{2}|09[0-9A-F]{2}|03|07|0A)$")

        fun parse(input: String): ReadOnlyDiagnosticRequest {
            require(input.isNotBlank()) { "Diagnostic request must not be blank" }
            require(input.none { it.isISOControl() }) { "Control characters are not allowed" }
            val normalized = input.trim().uppercase()
            require(normalized.all { it in 'A'..'Z' || it in '0'..'9' }) {
                "Only ASCII alphanumeric ELM327 commands are supported"
            }
            require(normalized in adapterCommands || readOnlyObdCommand.matches(normalized)) {
                "Request is not in the read-only diagnostic allowlist"
            }
            return ReadOnlyDiagnosticRequest(normalized)
        }
    }
}
