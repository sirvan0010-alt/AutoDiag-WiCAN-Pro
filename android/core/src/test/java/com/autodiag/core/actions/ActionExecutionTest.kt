package com.autodiag.core.actions

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ActionExecutionTest {
    @Test
    fun simulatorExecutesOnlyRegisteredAvailableSemanticActions() = runBlocking {
        val router = ActionExecutionRouter(InitialActionCatalogue.registry, listOf(SimulatorActionExecutor()))
        val result = router.execute(
            ActionExecutionRequest(
                requestId = "sim-1",
                actionId = "local.report.create",
                provider = ActionProvider.LOCAL_ANDROID
            ),
            nowMs = 1_000L
        )
        assertEquals(ActionExecutionStatus.SIMULATED, result.status)
        assertEquals("SIMULATOR_ONLY_NO_HARDWARE_IO", result.reason)
    }

    @Test
    fun routerRejectsProviderMismatchWithoutFallback() = runBlocking {
        val router = ActionExecutionRouter(InitialActionCatalogue.registry, listOf(SimulatorActionExecutor()))
        val result = router.execute(
            ActionExecutionRequest(
                requestId = "sim-2",
                actionId = "tesla.trunk.rear.close",
                provider = ActionProvider.VERIFIED_WICAN_CAN
            ),
            nowMs = 1_000L
        )
        assertEquals(ActionExecutionStatus.REJECTED, result.status)
        assertEquals("PROVIDER_MISMATCH", result.reason)
    }

    @Test
    fun routerKeepsVehicleActuationUnavailable() = runBlocking {
        val router = ActionExecutionRouter(InitialActionCatalogue.registry, listOf(SimulatorActionExecutor()))
        val result = router.execute(
            ActionExecutionRequest(
                requestId = "sim-3",
                actionId = "tesla.trunk.rear.close",
                provider = ActionProvider.TESLA_FLEET_API,
                operatorConfirmed = true
            ),
            nowMs = 1_000L
        )
        assertEquals(ActionExecutionStatus.UNAVAILABLE, result.status)
    }

    @Test
    fun physicalActionRequiresFreshParkedOpenAndHealthyEvidence() = runBlocking {
        val original = InitialActionCatalogue.registry.get("tesla.trunk.rear.close")!!
        val enabledForTest = original.copy(availability = ActionAvailability.AVAILABLE)
        val registry = ActionRegistry(listOf(enabledForTest))
        val executor = object : ActionProviderExecutor {
            override val provider = ActionProvider.TESLA_FLEET_API
            override suspend fun execute(request: ActionExecutionRequest) = ActionExecutionResult(
                requestId = request.requestId,
                actionId = request.actionId,
                provider = provider,
                status = ActionExecutionStatus.SUCCEEDED,
                reason = "TEST_ONLY"
            )
        }
        val router = ActionExecutionRouter(registry, listOf(executor))
        val required = enabledForTest.requiredPreconditions

        val missing = router.execute(
            ActionExecutionRequest(
                requestId = "physical-1",
                actionId = enabledForTest.id,
                provider = enabledForTest.provider,
                operatorConfirmed = true
            ),
            nowMs = 20_000L
        )
        assertEquals("VEHICLE_STATE_TIMESTAMP_MISSING", missing.reason)

        val stale = router.execute(
            ActionExecutionRequest(
                requestId = "physical-2",
                actionId = enabledForTest.id,
                provider = enabledForTest.provider,
                operatorConfirmed = true,
                stateObservedAtMs = 1_000L,
                stateMaxAgeMs = 500L,
                preconditions = required,
                transportHealthy = true
            ),
            nowMs = 20_000L
        )
        assertEquals("VEHICLE_STATE_STALE", stale.reason)

        val wrongState = router.execute(
            ActionExecutionRequest(
                requestId = "physical-3",
                actionId = enabledForTest.id,
                provider = enabledForTest.provider,
                operatorConfirmed = true,
                stateObservedAtMs = 19_900L,
                stateMaxAgeMs = 500L,
                preconditions = mapOf("vehicle.gear" to ActionValue.EnumValue("DRIVE")),
                transportHealthy = true
            ),
            nowMs = 20_000L
        )
        assertEquals("VEHICLE_PRECONDITIONS_NOT_SATISFIED", wrongState.reason)

        val unhealthy = router.execute(
            ActionExecutionRequest(
                requestId = "physical-4",
                actionId = enabledForTest.id,
                provider = enabledForTest.provider,
                operatorConfirmed = true,
                stateObservedAtMs = 19_900L,
                stateMaxAgeMs = 500L,
                preconditions = required,
                transportHealthy = false
            ),
            nowMs = 20_000L
        )
        assertEquals("TRANSPORT_UNHEALTHY", unhealthy.reason)

        val healthy = router.execute(
            ActionExecutionRequest(
                requestId = "physical-5",
                actionId = enabledForTest.id,
                provider = enabledForTest.provider,
                operatorConfirmed = true,
                stateObservedAtMs = 19_900L,
                stateMaxAgeMs = 500L,
                preconditions = required,
                transportHealthy = true
            ),
            nowMs = 20_000L
        )
        assertEquals(ActionExecutionStatus.SUCCEEDED, healthy.status)
    }

    @Test
    fun executorContractHasNoRawFrameOrPayloadMethod() {
        val methods = ActionProviderExecutor::class.java.methods.map { it.name }
        assertTrue(methods.contains("execute"))
        assertFalse(methods.any {
            it.contains("frame", ignoreCase = true) || it.contains("payload", ignoreCase = true)
        })
    }
}
