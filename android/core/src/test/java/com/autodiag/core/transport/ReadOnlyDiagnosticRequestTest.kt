package com.autodiag.core.transport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReadOnlyDiagnosticRequestTest {
    @Test
    fun acceptsDocumentedReadOnlyObdAndAdapterQueries() {
        assertEquals("010C", ReadOnlyDiagnosticRequest.parse("01 0c").command)
        assertEquals("020C00", ReadOnlyDiagnosticRequest.parse("02 0C 00").command)
        assertEquals("03", ReadOnlyDiagnosticRequest.parse("03").command)
        assertEquals("0601", ReadOnlyDiagnosticRequest.parse("0601").command)
        assertEquals("0902", ReadOnlyDiagnosticRequest.parse("0902").command)
        assertEquals("ATSP0", ReadOnlyDiagnosticRequest.parse("atsp0").command)
    }

    @Test
    fun rejectsClearControlProgrammingAndArbitraryCommands() {
        listOf("04", "0801", "1001", "1101", "2E1234", "3101", "ATSH7E0", "ATPPFF", "hello")
            .forEach { command ->
                assertFailsWith<IllegalArgumentException> {
                    ReadOnlyDiagnosticRequest.parse(command)
                }
            }
    }
}
