package com.autodiag.core.automation

import com.autodiag.core.buttons.ButtonGesture
import com.autodiag.core.buttons.ProgrammableButtonEvent
import com.autodiag.core.buttons.ProgrammableButtonProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutomationButtonTriggerRouterTest {
    @Test
    fun matchesOnlyCurrentProfileRevisionAndDebounces() {
        val profile = profile()
        val router = AutomationButtonTriggerRouter(
            listOf(
                AutomationButtonTriggerBinding(
                    deviceId = profile.deviceId,
                    profileId = profile.profileId,
                    profileRevision = profile.revision,
                    gesture = ButtonGesture.DOUBLE_PRESS,
                    actionId = "local.report.create",
                    workflowId = "report-workflow",
                    minimumIntervalMs = 500
                )
            )
        )
        val event = event(profile, "event-1", 1_800_000_000_000)
        val accepted = router.route(event, profile, 1_800_000_000_000, 10_000)
        assertTrue(accepted.accepted)
        assertEquals("report-workflow", accepted.workflowId)

        val duplicate = router.route(event, profile, 1_800_000_000_001, 10_600)
        assertFalse(duplicate.accepted)
        assertEquals("DUPLICATE_EVENT", duplicate.reason)

        val debounced = router.route(
            event(profile, "event-2", 1_800_000_000_100),
            profile,
            1_800_000_000_100,
            10_200
        )
        assertFalse(debounced.accepted)
        assertEquals("TRIGGER_DEBOUNCED", debounced.reason)
    }

    @Test
    fun staleAndWrongRevisionEventsAreRejected() {
        val profile = profile()
        val router = AutomationButtonTriggerRouter(
            listOf(
                AutomationButtonTriggerBinding(
                    profile.deviceId,
                    profile.profileId,
                    profile.revision,
                    ButtonGesture.DOUBLE_PRESS,
                    "local.report.create",
                    "report-workflow"
                )
            )
        )
        val stale = router.route(
            event(profile, "old", 1_800_000_000_000),
            profile,
            1_800_000_010_000,
            100
        )
        assertEquals("EVENT_STALE", stale.reason)

        val wrongRevision = router.route(
            event(profile, "wrong-rev", 1_800_000_000_001, revision = profile.revision - 1),
            profile,
            1_800_000_000_001,
            200
        )
        assertEquals("EVENT_PROFILE_REVISION_MISMATCH", wrongRevision.reason)
    }

    private fun profile() = ProgrammableButtonProfile(
        deviceId = "button-1",
        profileId = "daily",
        displayName = "Daily",
        mappings = mapOf(ButtonGesture.DOUBLE_PRESS to "local.report.create"),
        revision = 3
    )

    private fun event(
        profile: ProgrammableButtonProfile,
        id: String,
        timestamp: Long,
        revision: Long = profile.revision
    ) = ProgrammableButtonEvent(
        deviceId = profile.deviceId,
        eventId = id,
        monotonicCounter = 1,
        gesture = ButtonGesture.DOUBLE_PRESS,
        occurredAtEpochMs = timestamp,
        profileId = profile.profileId,
        profileRevision = revision
    )
}
