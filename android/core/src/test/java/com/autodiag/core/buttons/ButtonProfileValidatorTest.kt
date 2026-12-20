package com.autodiag.core.buttons

import com.autodiag.core.actions.InitialActionCatalogue
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ButtonProfileValidatorTest {
    private fun profile(actionId: String) = ProgrammableButtonProfile(
        deviceId = "button-1",
        profileId = "default",
        displayName = "Test button",
        mappings = mapOf(ButtonGesture.DOUBLE_PRESS to actionId),
        revision = 1L
    )

    @Test
    fun registeredLocalActionIsAccepted() {
        val result = ButtonProfileValidator.validate(
            profile("local.report.create"),
            InitialActionCatalogue.registry
        )
        assertTrue(result.valid)
    }

    @Test
    fun unknownActionIsRejected() {
        val result = ButtonProfileValidator.validate(
            profile("arbitrary.raw.can"),
            InitialActionCatalogue.registry
        )
        assertFalse(result.valid)
        assertTrue(result.unknownActionIds.contains("arbitrary.raw.can"))
    }

    @Test
    fun unverifiedCanActionIsRejectedFromButtonMapping() {
        val result = ButtonProfileValidator.validate(
            profile("can.tesla.rear_trunk.close"),
            InitialActionCatalogue.registry
        )
        assertFalse(result.valid)
        assertTrue(result.unavailableActionIds.contains("can.tesla.rear_trunk.close"))
    }
}
