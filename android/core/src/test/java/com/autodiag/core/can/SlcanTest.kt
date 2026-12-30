package com.autodiag.core.can

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SlcanTest {
    @Test fun fragmentedStandardFrame() {
        val parser = SlcanParser()
        assertTrue(parser.accept("t1233A1B2C\r".substring(0, 5).encodeToByteArray()).isEmpty())
        val event = parser.accept("3A1B2C\r".encodeToByteArray()).single() as SlcanParser.Event.Frame
        assertEquals(0x123L, event.frame.id)
        assertEquals("A1 B2 C", event.frame.hex())
    }

    @Test fun remoteDlcAndExtendedIdArePreserved() {
        val parser = SlcanParser()
        val events = parser.accept("T18DAF1103A1B2C3\rR18DAF1108\r".encodeToByteArray())
        val extended = (events[0] as SlcanParser.Event.Frame).frame
        assertEquals("A1 B2 C3", extended.hex())
        val remote = (events[1] as SlcanParser.Event.Frame).frame
        assertTrue(remote.isExtended && remote.isRemote)
        assertEquals(8, remote.dataLength)
    }

    @Test fun resetClearsPartialInputAtReconnectBoundary() {
        val parser = SlcanParser()
        assertTrue(parser.accept("t1231AA".encodeToByteArray()).isEmpty())
        parser.reset()
        assertTrue(parser.accept("BB\\r".encodeToByteArray()).isEmpty())
        assertTrue(parser.accept("t1231AA\\r".encodeToByteArray()).single() is SlcanParser.Event.Frame)
    }

    @Test fun malformedPayloadAndOutOfRangeIdAreReported() {
        val parser = SlcanParser()
        assertTrue(parser.accept("t1231GG\r".encodeToByteArray()).single() is SlcanParser.Event.Error)
        assertTrue(parser.accept("t8000\r".encodeToByteArray()).single() is SlcanParser.Event.Error)
    }
}
