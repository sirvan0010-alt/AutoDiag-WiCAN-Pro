package com.autodiag.core.buttons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ButtonProfileCodecTest {
    @Test
    fun profileRoundTripsAndHashVerifies() {
        val profile = ProgrammableButtonProfile(
            deviceId = "button-001",
            profileId = "daily",
            displayName = "Daily",
            mappings = mapOf(
                ButtonGesture.DOUBLE_PRESS to "local.report.create",
                ButtonGesture.SINGLE_PRESS to "local.capture.start"
            ),
            revision = 4
        )
        val json = ButtonProfileCodec.encode(profile)
        val decoded = ButtonProfileCodec.decode(json)
        val envelope = ButtonProfileCodec.envelope(profile)
        assertEquals(profile, decoded)
        assertTrue(ButtonProfileCodec.verifyReadBack(envelope.sha256, json))
    }

    @Test
    fun changedReadBackIsRejected() {
        val profile = ProgrammableButtonProfile(
            deviceId = "button-001",
            profileId = "daily",
            displayName = "Daily",
            mappings = mapOf(ButtonGesture.SINGLE_PRESS to "local.capture.start"),
            revision = 1
        )
        val envelope = ButtonProfileCodec.envelope(profile)
        val changed = ButtonProfileCodec.encode(profile.copy(displayName = "Changed"))
        assertFalse(ButtonProfileCodec.verifyReadBack(envelope.sha256, changed))
    }
}
