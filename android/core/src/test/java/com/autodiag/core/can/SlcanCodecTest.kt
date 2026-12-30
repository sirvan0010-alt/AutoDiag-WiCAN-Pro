package com.autodiag.core.can

import org.junit.Assert.*
import org.junit.Test

class SlcanCodecTest {
    @Test fun decodesStandardFrame() {
        val frame = SlcanCodec.decode("t7E840410C1AF8", 100L)!!
        assertEquals(0x7E8L, frame.id)
        assertEquals("41 0C 1A F8", frame.hex())
        assertEquals(100L, frame.timestampNanos)
    }

    @Test fun decodesAndRoundTripsRemoteDlc() {
        val frame = SlcanCodec.decode("r7E88")!!
        assertTrue(frame.isRemote)
        assertEquals(8, frame.dataLength)
        assertEquals("r7E88\r", SlcanCodec.encode(frame))
        assertEquals(frame, SlcanCodec.decode(SlcanCodec.encode(frame)))
    }

    @Test fun roundTripsExtendedDataFrame() {
        val frame = CanFrame(0x18DAF110, byteArrayOf(0x01, 0xAB.toByte()), isExtended = true)
        assertEquals(frame, SlcanCodec.decode(SlcanCodec.encode(frame)))
    }

    @Test fun rejectsInvalidIdsDlcAndPayload() {
        assertNull(SlcanCodec.decode("x1232AABB"))
        assertNull(SlcanCodec.decode("t1239AABB"))
        assertNull(SlcanCodec.decode("t1232AA"))
        assertNull(SlcanCodec.decode("t8000"))
        assertNull(SlcanCodec.decode("T2000000000"))
    }

    @Test fun handlesChunkBoundariesAndCrLf() {
        val decoder = SlcanCodec.StreamDecoder()
        assertTrue(decoder.accept("t1232AA").isEmpty())
        val frames = decoder.accept("BB\r\nt7E802010C\r")
        assertEquals(2, frames.size)
        assertEquals("AA BB", frames[0].hex())
        assertEquals("01 0C", frames[1].hex())
    }

    @Test fun timestampsAreNonDecreasingAndFrameOrderIsStable() {
        val decoder = SlcanCodec.StreamDecoder()
        val firstChunk = decoder.accept("t1230\\rt1240\\r", 100L)
        val secondChunk = decoder.accept("t1250\\r", 200L)
        val frames = firstChunk + secondChunk
        assertEquals(listOf(0x123L, 0x124L, 0x125L), frames.map { it.id })
        assertEquals(listOf(100L, 100L, 200L), frames.map { it.timestampNanos })
        assertTrue(frames.zipWithNext().all { (a, b) -> requireNotNull(a.timestampNanos) <= requireNotNull(b.timestampNanos) })
    }

    @Test fun resetDropsPartialFrameAtReconnectBoundary() {
        val decoder = SlcanCodec.StreamDecoder()
        assertTrue(decoder.accept("t1231AA").isEmpty())
        decoder.reset()
        assertTrue(decoder.accept("BB\\r").isEmpty())
        assertEquals(0x123L, decoder.accept("t1231AA\\r").single().id)
    }

    @Test fun reportsMalformedAndRecoversAfterFragmentedBufferOverflow() {
        val decoder = SlcanCodec.StreamDecoder(maxLineLength = 10)
        assertTrue(decoder.acceptEvents("t1239\r").single() is SlcanParser.Event.Error)
        assertTrue(decoder.acceptEvents("x".repeat(8)).isEmpty())
        assertTrue(decoder.acceptEvents("x".repeat(40)).isEmpty())
        val events = decoder.acceptEvents("\r" + "t1231AA\r")
        assertEquals(2, events.size)
        val overflow = events[0] as SlcanParser.Event.Error
        assertTrue(overflow.reason.contains("maximum length"))
        assertEquals(0x123L, (events[1] as SlcanParser.Event.Frame).frame.id)
        // The decoder must be reusable after discarding an oversized line.
        assertEquals(0x124L, decoder.accept("t1241BB\r").single().id)
    }
}
