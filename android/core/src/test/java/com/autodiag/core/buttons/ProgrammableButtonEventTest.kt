package com.autodiag.core.buttons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProgrammableButtonEventTest {
    private fun event(
        id: String = "event-1",
        counter: Long = 1L,
        timestamp: Long = 10_000L
    ) = ProgrammableButtonEvent(
        deviceId = "button-1",
        eventId = id,
        monotonicCounter = counter,
        gesture = ButtonGesture.DOUBLE_PRESS,
        occurredAtEpochMs = timestamp,
        profileId = "default",
        profileRevision = 1L
    )

    @Test
    fun validPairedEventIsAccepted() {
        val guard = ButtonEventReplayGuard()
        assertTrue(guard.accept(event(), setOf("button-1"), 10_000L).accepted)
    }

    @Test
    fun unknownDeviceIsRejected() {
        val result = ButtonEventReplayGuard().accept(event(), emptySet(), 10_000L)
        assertFalse(result.accepted)
        assertEquals(ButtonEventRejection.UNKNOWN_DEVICE, result.rejection)
    }

    @Test
    fun duplicateEventIdIsRejected() {
        val guard = ButtonEventReplayGuard()
        assertTrue(guard.accept(event(), setOf("button-1"), 10_000L).accepted)
        val duplicate = guard.accept(event(), setOf("button-1"), 10_000L)
        assertEquals(ButtonEventRejection.DUPLICATE_EVENT, duplicate.rejection)
    }

    @Test
    fun staleCounterIsRejectedEvenWithNewEventId() {
        val guard = ButtonEventReplayGuard()
        assertTrue(guard.accept(event(counter = 4L), setOf("button-1"), 10_000L).accepted)
        val stale = guard.accept(event(id = "event-2", counter = 3L), setOf("button-1"), 10_000L)
        assertEquals(ButtonEventRejection.STALE_COUNTER, stale.rejection)
    }

    @Test
    fun futureTimestampIsRejected() {
        val result = ButtonEventReplayGuard(maxClockSkewMs = 100L)
            .accept(event(timestamp = 10_500L), setOf("button-1"), 10_000L)
        assertEquals(ButtonEventRejection.FUTURE_TIMESTAMP, result.rejection)
    }

    @Test
    fun profileCarriesSemanticActionIdForRegistryValidation() {
        val profile = ProgrammableButtonProfile(
            deviceId = "button-1",
            profileId = "default",
            displayName = "Rear button",
            mappings = mapOf(ButtonGesture.DOUBLE_PRESS to "tesla.trunk.rear.close"),
            revision = 1L
        )
        assertEquals("tesla.trunk.rear.close", profile.mappings[ButtonGesture.DOUBLE_PRESS])
    }
}
