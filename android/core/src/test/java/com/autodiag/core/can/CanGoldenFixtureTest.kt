package com.autodiag.core.can

import com.autodiag.core.can.mining.CanFrameView
import com.autodiag.core.can.mining.CanMiningCounterFilter
import com.autodiag.core.can.mining.CanMiningFrameClassifier

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Golden tests use checked-in fixtures as the expected protocol contract.
 * These fixtures are synthetic, passive test data; they are never sent to a vehicle.
 */
class CanGoldenFixtureTest {
    private fun fixture(path: String): String =
        assertNotNull(javaClass.getResourceAsStream(path), "Missing fixture: $path")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun slcanGoldenCorpusMatchesExpectedFramesAndRejectsInvalidRows() {
        val rows = fixture("/can-fixtures/slcan-golden-v1.tsv")
            .lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('|') }
            .toList()

        assertTrue(rows.isNotEmpty())
        rows.forEach { row ->
            assertEquals(6, row.size, "Malformed fixture row: $row")
            val name = row[0]
            val encoded = row[1]
            val expectedKind = row[2]
            val expectedId = row[3]
            val expectedDlc = row[4]
            val expectedPayload = row[5]
            val input = encoded.replace("\\r", "\r")
            val decoded = SlcanCodec.decode(input)
            if (expectedKind == "INVALID") {
                assertNull(decoded, "Fixture '$name' must be rejected")
            } else {
                val frame = assertNotNull(decoded, "Fixture '$name' must decode")
                assertEquals(expectedId.toLong(16), frame.id, name)
                assertEquals(expectedKind == "REMOTE" || expectedKind == "EXTENDED_REMOTE", frame.isRemote, name)
                assertEquals(expectedKind == "EXTENDED" || expectedKind == "EXTENDED_REMOTE", frame.isExtended, name)
                assertEquals(expectedDlc.toInt(), frame.dataLength, name)
                assertEquals(expectedPayload, frame.hex().replace(" ", ""), name)
                assertEquals(frame, SlcanCodec.decode(SlcanCodec.encode(frame)), "Round trip: $name")
            }
        }
    }

    @Test
    fun legacyCaptureV1FixtureRemainsReadable() {
        val session = CanCaptureJson.decode(fixture("/can-fixtures/capture-v1-legacy-remote.json"))
        assertEquals(1, session.records.size)
        val frame = session.records.single().frame
        assertTrue(frame.isRemote)
        assertFalse(frame.isExtended)
        assertEquals(0x7E8L, frame.id)
        // The old artifact did not store remote DLC, so zero is the only honest fallback.
        assertEquals(0, frame.dataLength)
        assertEquals(0, frame.remoteDlc)
    }

    @Test
    fun fixtureRecordsHaveStableCsvProjection() {
        val frame = assertNotNull(SlcanCodec.decode("t7E840410C1AF8"))
        val session = CanCaptureSession(
            startedAtNanos = 100L,
            records = listOf(CanCaptureRecord(120L, frame))
        )
        val csv = CanCaptureCsv.encode(session)
        assertEquals(
            "timestamp_nanos,id_hex,extended,remote,data_hex,remote_dlc\n120,0x7E8,false,false,410C1AF8,\n",
            csv
        )
    }

    @Test
    fun miningGoldenCorpusMatchesBaselineEventAndNegativeControlExpectations() {
        val rows = fixture("/can-fixtures/can-mining-golden-v1.tsv")
            .lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('|') }
            .toList()
        assertTrue(rows.isNotEmpty())

        val scenarios = rows.groupBy { row ->
            assertEquals(5, row.size, "Malformed mining fixture row: $row")
            row[0]
        }
        scenarios.forEach { (scenario, scenarioRows) ->
            val captureRecords = scenarioRows.map { row ->
                val phase = row[1]
                val timestamp = row[2].toLong()
                val id = row[3].toLong(16)
                val payload = row[4].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                assertTrue(phase == "BASELINE" || phase == "EVENT" || phase == "POST", "Unknown phase: $phase")
                CanCaptureRecord(timestamp, CanFrame(id, payload, timestampNanos = timestamp))
            }
            val report = CanMiningDiff.analyze(
                CanCaptureSession(0L, captureRecords),
                CanMiningWindow(0L, 50L),
                CanMiningWindow(100L, 150L)
            )
            when (scenario) {
                "event_only_identifier" -> {
                    assertEquals(2, report.baselineFrameCount)
                    assertEquals(1, report.eventFrameCount)
                    assertEquals(listOf(0x200L), report.candidates.map { it.canId })
                    assertTrue(report.candidates.single().reasons.any { it.contains("only in event") })
                }
                "changed_payload_byte" -> {
                    val candidate = report.candidates.single()
                    assertEquals(0x123L, candidate.canId)
                    assertEquals(listOf(0), candidate.changedBytePositions)
                    assertEquals(listOf("0110"), candidate.eventOnlyPayloads)
                }
                "negative_control_identical_payload" -> {
                    assertEquals(1, report.eventFrameCount)
                    assertTrue(report.candidates.isEmpty())
                }
                "post_window_exclusion" -> {
                    assertEquals(1, report.eventFrameCount)
                    assertFalse(report.candidates.any { it.canId == 0x999L })
                }
                "counter_checksum_noise" -> {
                    val candidate = report.candidates.single()
                    assertEquals(0x321L, candidate.canId)
                    assertEquals(listOf(0, 7), candidate.changedBytePositions)
                    assertEquals(listOf(0), candidate.likelyCounterBytePositions)
                    val eventViews = scenarioRows.filter { it[1] == "EVENT" }.map { row ->
                        val payload = row[4].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                        CanFrameView(row[2].toLong(), row[3].toLong(16), false, false, payload.size, payload)
                    }
                    val observations = CanMiningCounterFilter.analyze(eventViews).associateBy { it.byteIndex }
                    assertEquals(CanMiningCounterFilter.BytePattern.COUNTER_NIBBLE_LO, observations.getValue(0).pattern)
                    // A changing checksum-like byte is deliberately left as VARYING:
                    // without a verified checksum definition, the miner must not label or discard it.
                    assertEquals(CanMiningCounterFilter.BytePattern.VARYING, observations.getValue(7).pattern)
                }
                "sparse_dropped_traffic" -> {
                    assertEquals(3, report.eventFrameCount)
                    assertTrue(report.candidates.isEmpty())
                    val eventViews = scenarioRows.filter { it[1] == "EVENT" }.map { row ->
                        val payload = row[4].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                        CanFrameView(row[2].toLong(), row[3].toLong(16), false, false, payload.size, payload)
                    }
                    val stats = CanMiningFrameClassifier.classify(eventViews).values.single()
                    assertEquals(2, stats.longGapCount)
                    assertEquals(CanMiningFrameClassifier.FrameClass.MIXED, stats.frameClass)
                }
                "repeatable_candidate" -> {
                    val second = CanMiningDiff.analyze(
                        CanCaptureSession(0L, captureRecords),
                        CanMiningWindow(0L, 50L),
                        CanMiningWindow(100L, 150L)
                    )
                    assertEquals(report, second)
                    assertEquals(listOf(0x555L), report.candidates.map { it.canId })
                }
                else -> error("Unknown golden mining scenario: $scenario")
            }
        }
        assertEquals(
            setOf("event_only_identifier", "changed_payload_byte", "negative_control_identical_payload", "post_window_exclusion", "counter_checksum_noise", "sparse_dropped_traffic", "repeatable_candidate"),
            scenarios.keys
        )
    }

}
