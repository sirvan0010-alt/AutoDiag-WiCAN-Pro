package com.autodiag.core.can

import kotlin.test.Test
import kotlin.test.assertContains

class CanCaptureCsvTest {
    @Test fun remoteFrameDlcIsIncludedInCsvEvidence() {
        val session = CanCaptureSession(
            10L,
            listOf(CanCaptureRecord(1L, CanFrame(id = 0x7E8, isRemote = true, remoteDlc = 8)))
        )
        val csv = CanCaptureCsv.encode(session)
        assertContains(csv, "timestamp_nanos,id_hex,extended,remote,data_hex,remote_dlc")
        assertContains(csv, "1,0x7E8,false,true,,8")
    }
}
