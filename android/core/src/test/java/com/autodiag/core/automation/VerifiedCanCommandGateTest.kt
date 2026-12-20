package com.autodiag.core.automation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VerifiedCanCommandGateTest {
    private val vehicle = CanVehicleIdentity(
        make = "Tesla",
        model = "Model Y",
        modelYear = 2023,
        vinPrefix = "7SA",
        softwareVersion = "2026.XX"
    )

    private val approvedDefinition = VerifiedCanCommandDefinition(
        actionId = "vehicle.example.verified-action",
        verification = CanCommandVerification.APPROVED_FOR_TX,
        vehicleScope = CanVehicleScope("Tesla", "Model Y", 2023, "7SA", "2026.XX"),
        bus = CanBusChannel.HIGH_SPEED_CAN,
        bitrate = 500_000,
        sourceUri = "https://example.invalid/evidence",
        sourceRevision = "test-fixture-commit",
        readBackSignalId = "vehicle.example.state",
        safetyReviewId = "test-safety-review"
    )

    private fun intent(
        requestId: String = "request-1",
        preconditionsFresh: Boolean = true,
        preconditionsSatisfied: Boolean = true,
        operatorConfirmed: Boolean = true,
        txModeExplicitlyEnabled: Boolean = true,
        transportHealthy: Boolean = true,
        vehicle: CanVehicleIdentity = this.vehicle
    ) = CanCommandIntent(
        actionId = approvedDefinition.actionId,
        requestId = requestId,
        vehicle = vehicle,
        preconditionsFresh = preconditionsFresh,
        preconditionsSatisfied = preconditionsSatisfied,
        operatorConfirmed = operatorConfirmed,
        txModeExplicitlyEnabled = txModeExplicitlyEnabled,
        transportHealthy = transportHealthy
    )

    @Test
    fun unknownActionIsDenied() {
        val gate = VerifiedCanCommandGate(emptyList())
        val result = gate.authorize(intent(), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("COMMAND_NOT_REGISTERED", result.reason)
    }

    @Test
    fun decodedButNotApprovedCommandIsDenied() {
        val definition = approvedDefinition.copy(verification = CanCommandVerification.DECODED)
        val gate = VerifiedCanCommandGate(listOf(definition))
        val result = gate.authorize(intent(), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("COMMAND_NOT_APPROVED_FOR_TX", result.reason)
    }

    @Test
    fun vehicleSoftwareMismatchIsDenied() {
        val gate = VerifiedCanCommandGate(listOf(approvedDefinition))
        val otherVehicle = vehicle.copy(softwareVersion = "different-build")
        val result = gate.authorize(intent(vehicle = otherVehicle), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("VEHICLE_SCOPE_MISMATCH", result.reason)
    }

    @Test
    fun stalePreconditionsAreDenied() {
        val gate = VerifiedCanCommandGate(listOf(approvedDefinition))
        val result = gate.authorize(intent(preconditionsFresh = false), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("PRECONDITIONS_STALE", result.reason)
    }

    @Test
    fun missingOperatorConfirmationIsDenied() {
        val gate = VerifiedCanCommandGate(listOf(approvedDefinition))
        val result = gate.authorize(intent(operatorConfirmed = false), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("OPERATOR_CONFIRMATION_REQUIRED", result.reason)
    }

    @Test
    fun txModeMustBeExplicitlyEnabled() {
        val gate = VerifiedCanCommandGate(listOf(approvedDefinition))
        val result = gate.authorize(intent(txModeExplicitlyEnabled = false), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("TX_MODE_NOT_EXPLICITLY_ENABLED", result.reason)
    }

    @Test
    fun unhealthyTransportIsDenied() {
        val gate = VerifiedCanCommandGate(listOf(approvedDefinition))
        val result = gate.authorize(intent(transportHealthy = false), nowMs = 10_000L)
        assertFalse(result.allowed)
        assertEquals("TRANSPORT_UNHEALTHY", result.reason)
    }

    @Test
    fun approvedPolicyDecisionConsumesRequestIdAndRateLimitSlot() {
        val gate = VerifiedCanCommandGate(listOf(approvedDefinition), minimumIntervalMs = 1_000L)
        val allowed = gate.authorize(intent(), nowMs = 10_000L)
        assertTrue(allowed.allowed)
        assertEquals("POLICY_APPROVED_NOT_EXECUTED", allowed.reason)

        val duplicate = gate.authorize(intent(), nowMs = 12_000L)
        assertFalse(duplicate.allowed)
        assertEquals("DUPLICATE_REQUEST", duplicate.reason)

        val rateLimited = gate.authorize(intent(requestId = "request-2"), nowMs = 10_500L)
        assertFalse(rateLimited.allowed)
        assertEquals("ACTION_RATE_LIMITED", rateLimited.reason)
    }

    @Test
    fun missingReadBackOrEvidenceBlocksDefinitionAtConstruction() {
        val invalid = approvedDefinition.copy(readBackSignalId = "")
        val error = runCatching { VerifiedCanCommandGate(listOf(invalid)) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
