package com.autodiag.core

// CI regression fixture: each ECU fixture carries a complete 17-byte VIN.

import com.autodiag.core.capability.VinResponseParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VinAuditTest {
    private fun ecuResponse(address: String, vin: String): String {
        val payload = vin.toByteArray(Charsets.US_ASCII)
            .joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        return "$address 49 02 01 $payload"
    }

    @Test
    fun parsesVinPerEcuAndFindsMismatch() {
        val body = listOf(
            ecuResponse("7E8", "WVWZZZ1JZXW000001"),
            ecuResponse("7EA", "WVWZZZ1JZXW000002")
        ).joinToString("\n")

        val records = VinResponseParser.parse(body)

        assertEquals(2, records.size)
        assertEquals("7E8", records[0].ecuAddress)
        assertEquals("7EA", records[1].ecuAddress)
        assertEquals("WVWZZZ1JZXW000001", records[0].vin)
        assertEquals("WVWZZZ1JZXW000002", records[1].vin)
        assertTrue(records[0].vin != records[1].vin)
    }

    @Test
    fun parsesPlainAsciiVinWithoutCanHeader() {
        val vin = "WVWZZZ1JZXW000001"
        val records = VinResponseParser.parse("$vin")
        assertEquals(1, records.size)
        assertEquals(vin, records.single().vin)
        assertEquals(null, records.single().ecuAddress)
    }
}
