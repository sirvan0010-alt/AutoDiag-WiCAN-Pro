package com.autodiag.core.actions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class ActionExecutionTest {
    @Test
    fun simulatorExecutesOnlyRegisteredAvailableSemanticActions() = runBlocking {
        val router = ActionExecutionRouter(InitialActionCatalogue.registry, listOf(SimulatorActionExecutor()))
        val result = router.execute(ActionExecutionRequest(
            requestId = "sim-1",
            actionId = "local.report.create",
            provider = ActionProvider.LOCAL_ANDROID
        ))
        assertEquals(ActionExecutionStatus.SIMULATED, result.status)
        assertEquals("SIMULATOR_ONLY_NO_HARDWARE_IO", result.reason)
    }

    @Test
    fun routerRejectsProviderMismatchWithoutFallback() = runBlocking {
        val router = ActionExecutionRouter(InitialActionCatalogue.registry, listOf(SimulatorActionExecutor()))
        val result = router.execute(ActionExecutionRequest(
            requestId = "sim-2",
            actionId = "tesla.trunk.rear.close",
            provider = ActionProvider.VERIFIED_WICAN_CAN
        ))
        assertEquals(ActionExecutionStatus.REJECTED, result.status)
        assertEquals("PROVIDER_MISMATCH", result.reason)
    }

    @Test
    fun routerKeepsVehicleActuationUnavailable() = runBlocking {
        val router = ActionExecutionRouter(InitialActionCatalogue.registry, listOf(SimulatorActionExecutor()))
        val result = router.execute(ActionExecutionRequest(
            requestId = "sim-3",
            actionId = "tesla.trunk.rear.close",
            provider = ActionProvider.TESLA_FLEET_API,
            operatorConfirmed = true
        ))
        assertEquals(ActionExecutionStatus.UNAVAILABLE, result.status)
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
