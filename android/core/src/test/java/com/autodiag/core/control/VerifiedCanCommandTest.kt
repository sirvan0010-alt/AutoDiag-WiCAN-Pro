package com.autodiag.core.control

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class VerifiedCanCommandTest {
    @Test
    fun requiresVehicleScopeEvidenceAndExplicitAuthorization() {
        val command = VerifiedCanCommand(
            commandId = "door.unlock",
            vehicleScope = "tesla-model-y-2023",
            definitionRevision = "signals-v1",
            verificationEvidenceId = "evidence-123",
            operatorAuthorizationId = "confirmation-456",
            expiresAtEpochMs = 10_000L
        )
        assertEquals("door.unlock", command.commandId)
        assertEquals("confirmation-456", command.operatorAuthorizationId)
    }

    @Test
    fun rejectsIncompleteCommandProvenance() {
        assertFailsWith<IllegalArgumentException> {
            VerifiedCanCommand("door.unlock", "", "v1", "evidence", "confirmation", 10_000L)
        }
        assertFailsWith<IllegalArgumentException> {
            VerifiedCanCommand("door.unlock", "vehicle", "v1", "evidence", "", 10_000L)
        }
    }

    @Test
    fun rejectsNonPositiveCommandExpiry() {
        assertFailsWith<IllegalArgumentException> {
            VerifiedCanCommand("door.unlock", "vehicle", "v1", "evidence", "confirmation", 0L)
        }
        assertFailsWith<IllegalArgumentException> {
            VerifiedCanCommand("door.unlock", "vehicle", "v1", "evidence", "confirmation", -1L)
        }
    }
}
