package com.autodiag.core.diagnostic

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals

class UdsReadOnlyGuardTest {
    @Test
    fun writeAndProgrammingServicesAreRejectedBeforeIsoTpSend() = runBlocking {
        var sentFrames = 0
        val session = IsoTpSession(0x7E0, 0x7E8, sendFrame = { _ -> sentFrames++ })
        val client = UdsClient(session)

        for (service in listOf(0x10, 0x11, 0x14, 0x27, 0x28, 0x2E, 0x31, 0x34, 0x36, 0x37, 0x85)) {
            assertFailsWith<IllegalArgumentException> { client.request(service) }
        }
        assertEquals(0, sentFrames)
    }
}
