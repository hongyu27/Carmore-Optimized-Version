package com.carmore.app

import org.junit.Assert.*
import org.junit.Test

class VideoDiagnosticsTest {
    private val sample = "video stats rx=59.9fps shown=57.8fps maxGap=61ms kbps=3200 recoveries=1 " +
        "touch2frame avg=30ms max=40ms n=3 touchSendMax=1ms decode p50=5ms p90=10ms late=0 " +
        "queued=58.5fps windowMs=5100"

    @Test fun exportsOnlyMainVideoRatesAndNumericHealthFields() {
        val events = mutableListOf<String>()
        val diagnostics = PlaybackDiagnostics(events::add)
        diagnostics.video("$sample title=private")
        assertEquals(listOf("video health windowMs=5100 rxFps=59.9 queuedFps=58.5 " +
            "surfaceFps=57.8 gapMs=61 recoveries=1"), events)
        assertTrue(events.single().length <= 200)
    }

    @Test fun recoveryIsRecordedWithoutIncludingRawDetails() {
        val events = mutableListOf<String>()
        val diagnostics = PlaybackDiagnostics(events::add)
        diagnostics.video("recovery: failed with private details")
        assertEquals(listOf("video recovery"), events)
    }

    @Test fun mirrorCountersMalformedRatesAndUnrecognizedTextAreIgnored() {
        val events = mutableListOf<String>()
        val diagnostics = PlaybackDiagnostics(events::add)
        diagnostics.video(sample.replace("stats rx", "stats stream=110 mirror=another rx"))
        diagnostics.video(sample.replace("59.9", "NaN"))
        diagnostics.video(sample.replace("57.8", "secret"))
        diagnostics.video(sample.replace("5100", "-1"))
        diagnostics.video(sample.replace("58.5", "1.0\nmetadata"))
        assertTrue(events.isEmpty())
    }
}
