package com.autodiag.core.control

/**
 * Opaque evidence-bound request for a future, separately reviewed vehicle
 * control provider. It contains no CAN identifier, frame or payload.
 * Construction is restricted to this module; no provider ships in this release.
 */
class VerifiedCanCommand internal constructor(
    val commandId: String,
    val vehicleScope: String,
    val definitionRevision: String,
    val verificationEvidenceId: String,
    val operatorAuthorizationId: String,
    val expiresAtEpochMs: Long
) {
    init {
        require(commandId.isNotBlank())
        require(vehicleScope.isNotBlank())
        require(definitionRevision.isNotBlank())
        require(verificationEvidenceId.isNotBlank())
        require(operatorAuthorizationId.isNotBlank())
        require(expiresAtEpochMs > 0L)
    }
}

data class VerifiedCanCommandReceipt(
    val commandId: String,
    val providerId: String,
    val executedAtEpochMs: Long,
    val evidenceId: String
)

/**
 * Sole future extension point for CAN vehicle-control commands. It accepts
 * opaque verified metadata, never arbitrary frames or bytes. No implementation
 * is present or enabled in the current application.
 */
interface VerifiedCanCommandProvider {
    suspend fun execute(command: VerifiedCanCommand): Result<VerifiedCanCommandReceipt>
}
