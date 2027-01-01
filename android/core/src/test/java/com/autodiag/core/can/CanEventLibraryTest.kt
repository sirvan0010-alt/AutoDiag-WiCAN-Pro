package com.autodiag.core.can

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanEventLibraryTest {
    private fun captureJson(): String = CanCaptureJson.encode(
        CanCaptureSession(
            startedAtNanos = 100L,
            records = listOf(
                CanCaptureRecord(0L, CanFrame(0x123, byteArrayOf(0x01, 0x02))),
                CanCaptureRecord(10L, CanFrame(0x123, byteArrayOf(0x03, 0x04))),
            ),
        ),
    )

    private fun entry(id: String = "event-1") = CanEventLibraryEntry(
        id = id,
        rawCaptureJson = captureJson(),
        provenance = CanEventProvenance(
            vehiclePlatform = "Tesla Model Y 2023",
            vehicleVin = "TESTVIN1234567890",
            ecuIdentity = "ECU-unknown",
            ecuSoftwareVersion = "unverified",
            adapterFirmware = "WiCAN firmware test",
            transport = "TCP",
            bitrate = 500_000,
            channel = "CAN1",
            captureConfiguration = mapOf("mode" to "listen-only", "timestampSource" to "monotonic"),
            algorithmVersion = "can-mining-1",
        ),
        verificationHistory = listOf(
            CanEventVerificationRecord(1_000L, CanEventVerificationStatus.CANDIDATE, "tester", "Initial candidate"),
            CanEventVerificationRecord(2_000L, CanEventVerificationStatus.REVIEWED, "reviewer", "Evidence reviewed", listOf("capture:0-1")),
        ),
    )

    @Test
    fun exportImportPreservesCaptureHashProvenanceAndHistory() {
        val source = CanEventLibrary()
        source.add(entry())
        val archive = source.export("event-1", includeVin = true)
        val target = CanEventLibrary()
        val restored = target.import(archive)
        assertEquals(entry().rawCaptureSha256, restored.rawCaptureSha256)
        assertEquals(entry().rawCaptureJson, restored.rawCaptureJson)
        assertEquals(entry().provenance, restored.provenance)
        assertEquals(entry().verificationHistory, restored.verificationHistory)
        assertEquals(CanEventVerificationStatus.REVIEWED, restored.currentStatus)
        assertEquals(restored, target.get("event-1"))
    }

    @Test
    fun shareableExportOmitsVinByDefault() {
        val library = CanEventLibrary()
        library.add(entry())
        val archive = library.export("event-1")
        assertFalse(archive.contains("TESTVIN1234567890"))
        val restored = CanEventLibrary().import(archive)
        assertNull(restored.provenance.vehicleVin)
    }

    @Test
    fun importRejectsCaptureHashMismatch() {
        val library = CanEventLibrary()
        library.add(entry())
        val archive = library.export("event-1", includeVin = true)
            .replace("\"rawCaptureSha256\":\"", "\"rawCaptureSha256\":\"0")
        assertFailsWith<IllegalArgumentException> { CanEventLibrary().import(archive) }
    }

    @Test
    fun importRejectsUnsupportedSchemaVersion() {
        val library = CanEventLibrary()
        library.add(entry())
        val archive = library.export("event-1").replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        assertFailsWith<IllegalArgumentException> { CanEventLibrary().import(archive) }
    }

    @Test
    fun duplicateEventIdsAreRejected() {
        val library = CanEventLibrary()
        library.add(entry())
        assertFailsWith<IllegalArgumentException> { library.add(entry()) }
    }

    @Test
    fun verificationHistoryMustBeChronological() {
        assertFailsWith<IllegalArgumentException> {
            entry().copy(
                verificationHistory = listOf(
                    CanEventVerificationRecord(2_000L, CanEventVerificationStatus.CANDIDATE, "tester", "Initial"),
                    CanEventVerificationRecord(1_000L, CanEventVerificationStatus.REVIEWED, "reviewer", "Review"),
                ),
            )
        }
    }

    @Test
    fun libraryReturnsStableSnapshotOfEntries() {
        val library = CanEventLibrary()
        library.add(entry())
        val snapshot = library.all()
        assertEquals(1, snapshot.size)
        assertNotNull(library.get("event-1"))
        assertTrue(snapshot.single().rawCaptureSha256.matches(Regex("[0-9a-f]{64}")))
    }
}
