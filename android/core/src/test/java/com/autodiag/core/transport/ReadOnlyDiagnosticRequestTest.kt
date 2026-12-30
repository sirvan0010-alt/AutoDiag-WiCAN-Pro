package com.autodiag.core.transport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReadOnlyDiagnosticRequestTest {
    @Test
    fun acceptsKnownReadOnlyQueriesAndAdapterSetup() {
        listOf("ATZ", "ATE0", "ATDP", "010C", "03", "07", "0600", "0902", "0A").forEach {
            assertEquals(it, ReadOnlyDiagnosticRequest.parse(it.lowercase()).command)
        }
    }

    @Test
    fun rejectsVehicleWriteAndControlServices() {
        listOf("04", "08", "2EF190", "3101FF00", "1101", "010C\r04", "ATSH7E0", "ATCAF0").forEach {
            assertFailsWith<IllegalArgumentException> { ReadOnlyDiagnosticRequest.parse(it) }
        }
    }

    @Test
    fun rejectsControlCharactersAndEmptyRequests() {
        listOf("", "   ", "010C\n", "010C\u0000").forEach {
            assertFailsWith<IllegalArgumentException> { ReadOnlyDiagnosticRequest.parse(it) }
        }
    }

    @Test
    fun normalizesAndSerializesOneReadOnlyRequestWithOneTerminator() {
        val request = ReadOnlyDiagnosticRequest.parse(" 010c ")
        assertEquals("010C\r", String(request.toWireBytes(), Charsets.US_ASCII))
    }
}
