package com.autodiag.core.can

// CI regression fixture: frame timestamps are distinct from capture-record timestamps.

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class CanCaptureJsonTest {
    @Test fun encodeAndDecodePreserveCaptureEvidence() {
        val frame = CanFrame(id = 0x123, data = byteArrayOf(0x2A, 0x55), timestampNanos = 10_000L)
        val session = CanCaptureSession(9_000L, listOf(CanCaptureRecord(1_000L, frame)), droppedRecords = 2)
        val json = CanCaptureJson.encode(session)
        val decoded = CanCaptureJson.decode(json)
        assertContains(json, "autodiag-can-capture-v1")
        assertContains(json, "\"canId\":291")
        assertContains(json, "\"data\":\"2A55\"")
        assertContains(json, "\"frameTimestampNanos\":10000")
        assertEquals(session.startedAtNanos, decoded.startedAtNanos)
        assertEquals(session.droppedRecords, decoded.droppedRecords)
        assertEquals(session.records, decoded.records)
    }

    @Test fun remoteFrameDlcSurvivesJsonRoundTrip() {
        val frame = CanFrame(id = 0x7E8, isRemote = true, remoteDlc = 8)
        val session = CanCaptureSession(100L, listOf(CanCaptureRecord(20L, frame)))
        val restored = CanCaptureJson.decode(CanCaptureJson.encode(session))
        assertEquals(frame, restored.records.single().frame)
        assertContains(CanCaptureJson.encode(session), "\"frameTimestampNanos\":null")
        assertEquals(8, restored.records.single().frame.dataLength)
    }
}
