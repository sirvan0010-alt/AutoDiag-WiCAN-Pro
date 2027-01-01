package com.autodiag.core.control

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VehicleActionDispatcherTest {
    private class FakeProvider(
        override val kind: VehicleActionProviderKind = VehicleActionProviderKind.TESLA_FLEET_API,
        override val supportedActionIds: Set<String> = setOf("climate.start"),
        private val outcome: Result<VehicleActionReceipt> = Result.success(
            VehicleActionReceipt("climate.start", "fleet-test", 10_000L, "state-readback-1")
        ),
        private val delayMs: Long = 0L
    ) : VehicleActionProvider {
        override val providerId = "fleet-test"
        var calls = 0

        override suspend fun execute(request: VehicleActionRequest): Result<VehicleActionReceipt> {
            calls++
            if (delayMs > 0L) delay(delayMs)
            return outcome
        }
    }

    private fun definition(
        timeoutMs: Long = 1_000L,
        minimumIntervalMs: Long = 2_000L,
        providerKind: VehicleActionProviderKind = VehicleActionProviderKind.TESLA_FLEET_API
    ) = VehicleActionDefinition(
        actionId = "climate.start",
        vehicleScope = "tesla-model-y-2023-build-x",
        definitionRevision = "fleet-action-v1",
        verificationEvidenceId = "capability-evidence-1",
        providerKind = providerKind,
        timeoutMs = timeoutMs,
        minimumIntervalMs = minimumIntervalMs
    )

    private fun request(
        key: String = "request-1",
        optIn: Boolean = true,
        expiresAt: Long = 20_000L,
        scope: String = "tesla-model-y-2023-build-x",
        revision: String = "fleet-action-v1"
    ) = VehicleActionRequest(
        actionId = "climate.start",
        vehicleScope = scope,
        definitionRevision = revision,
        evidenceId = "capability-evidence-1",
        idempotencyKey = key,
        authorization = VehicleActionAuthorization(optIn, "confirm-1", 1_000L, expiresAt)
    )

    private fun dispatcher(
        provider: FakeProvider,
        now: Long = 10_000L,
        preconditions: VehicleActionPreconditionSnapshot = VehicleActionPreconditionSnapshot(
            true, now, "vehicle state fresh"
        ),
        timeoutMs: Long = 1_000L
    ) = VehicleActionDispatcher(
        definitions = listOf(definition(timeoutMs = timeoutMs)),
        providers = listOf(provider),
        nowEpochMs = { now },
        readPreconditions = { preconditions }
    )

    @Test
    fun executesOnlyAllowlistedAuthorizedActionAndReturnsReceipt() = runBlocking {
        val provider = FakeProvider()
        val result = dispatcher(provider).execute(request())
        assertTrue(result.isSuccess)
        assertEquals(1, provider.calls)
        assertEquals("climate.start", result.getOrThrow().actionId)
    }

    @Test
    fun rejectsMissingOptInExpiredAuthorizationAndScopeMismatch() = runBlocking {
        val provider = FakeProvider()
        val dispatcher = dispatcher(provider)
        assertTrue(dispatcher.execute(request(key = "no-opt-in", optIn = false)).isFailure)
        assertTrue(dispatcher.execute(request(key = "expired", expiresAt = 9_999L)).isFailure)
        assertTrue(dispatcher.execute(request(key = "wrong-scope", scope = "other-vehicle")).isFailure)
        assertEquals(0, provider.calls)
    }

    @Test
    fun rejectsEvidenceThatDoesNotMatchReviewedActionDefinition() = runBlocking {
        val provider = FakeProvider()
        val dispatcher = dispatcher(provider)
        val invalid = request().copy(evidenceId = "unrelated-evidence")
        assertTrue(dispatcher.execute(invalid).isFailure)
        assertEquals(0, provider.calls)
    }

    @Test
    fun rejectsStaleOrFailedPreconditionsBeforeProviderCall() = runBlocking {
        val provider = FakeProvider()
        val stale = VehicleActionPreconditionSnapshot(true, 7_999L, "stale")
        val dispatcher = dispatcher(provider, preconditions = stale)
        assertTrue(dispatcher.execute(request()).isFailure)
        assertEquals(0, provider.calls)
    }

    @Test
    fun idempotencyAndRateLimitPreventSecondDispatch() = runBlocking {
        val provider = FakeProvider()
        val dispatcher = dispatcher(provider)
        assertTrue(dispatcher.execute(request()).isSuccess)
        assertTrue(dispatcher.execute(request()).isFailure)
        assertTrue(dispatcher.execute(request(key = "request-2")).isFailure)
        assertEquals(1, provider.calls)
    }

    @Test
    fun providerFailureConsumesRequestAndIsNeverRetried() = runBlocking {
        val provider = FakeProvider(outcome = Result.failure(IllegalStateException("unknown result")))
        val dispatcher = dispatcher(provider)
        assertTrue(dispatcher.execute(request()).isFailure)
        assertTrue(dispatcher.execute(request(key = "request-2")).isFailure)
        assertEquals(1, provider.calls)
    }

    @Test
    fun timeoutConsumesRequestAndDoesNotRetry() = runBlocking {
        val provider = FakeProvider(delayMs = 100L)
        val dispatcher = dispatcher(provider, timeoutMs = 10L)
        assertTrue(dispatcher.execute(request()).isFailure)
        assertTrue(dispatcher.execute(request(key = "request-2")).isFailure)
        assertEquals(1, provider.calls)
    }

    @Test
    fun mismatchedProviderReceiptIsNotReportedAsSuccess() = runBlocking {
        val provider = FakeProvider(
            outcome = Result.success(
                VehicleActionReceipt("different.action", "unexpected-provider", 10_000L, "")
            )
        )
        val dispatcher = dispatcher(provider)
        assertTrue(dispatcher.execute(request()).isFailure)
        assertEquals(1, provider.calls)
    }

    @Test
    fun unavailableProviderFailsClosed() = runBlocking {
        val dispatcher = VehicleActionDispatcher(
            definitions = listOf(definition()),
            providers = emptyList(),
            nowEpochMs = { 10_000L },
            readPreconditions = {
                VehicleActionPreconditionSnapshot(true, 10_000L, "fresh")
            }
        )
        assertTrue(dispatcher.execute(request()).isFailure)
    }

    @Test
    fun duplicateActionDefinitionsAreRejected() {
        val provider = FakeProvider()
        val definition = definition()
        val dispatcherCreation = runCatching {
            VehicleActionDispatcher(
                definitions = listOf(definition, definition),
                providers = listOf(provider),
                nowEpochMs = { 10_000L },
                readPreconditions = {
                    VehicleActionPreconditionSnapshot(true, 10_000L, "fresh")
                }
            )
        }
        assertFalse(dispatcherCreation.isSuccess)
    }
}
