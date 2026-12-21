package com.autodiag.core.buttons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PersistentButtonEventReplayGuardTest {
    @Test
    fun persistentStoreRejectsDuplicateAndNonIncreasingCounters() {
        val store = FakeStore()
        val guard = PersistentButtonEventReplayGuard(store)
        val paired = setOf("button-1")
        val first = event("event-1", 1)
        assertTrue(guard.accept(first, paired, first.occurredAtEpochMs).accepted)
        assertFalse(guard.accept(first, paired, first.occurredAtEpochMs).accepted)
        assertFalse(guard.accept(event("event-2", 1), paired, first.occurredAtEpochMs + 1).accepted)
        assertTrue(guard.accept(event("event-3", 2), paired, first.occurredAtEpochMs + 2).accepted)
    }

    private fun event(id: String, counter: Long) = ProgrammableButtonEvent(
        deviceId = "button-1",
        eventId = id,
        monotonicCounter = counter,
        gesture = ButtonGesture.SINGLE_PRESS,
        occurredAtEpochMs = 1_800_000_000_000 + counter,
        profileId = "daily",
        profileRevision = 1L
    )

    private class FakeStore : ButtonReplayStateStore {
        private val counters = mutableMapOf<String, Long>()
        private val ids = mutableSetOf<String>()

        override fun lastCounter(deviceId: String): Long? = counters[deviceId]

        override fun acceptIfNew(deviceId: String, monotonicCounter: Long, eventId: String): Boolean {
            if (eventId in ids) return false
            val previous = counters[deviceId]
            if (previous != null && monotonicCounter <= previous) return false
            counters[deviceId] = monotonicCounter
            ids += eventId
            return true
        }
    }
}
