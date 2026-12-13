package com.carmore.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R39PlaybackTest {
    private val events = mutableListOf<String>()
    private var hints = 0
    private val diagnostics = PlaybackDiagnostics(events::add).apply {
        onRepeatedShortPause = { hints++ }
    }

    private fun play(start: Long, duration: Long = 1_300) {
        diagnostics.changed(true, true, start)
        diagnostics.changed(true, false, start + duration)
    }

    @Test fun twoShortStopsWithoutMusicReportOnceEvenAfterMoreAttempts() {
        diagnostics.changed(true, true, 0)
        diagnostics.changed(true, true, 700)
        diagnostics.changed(true, false, 1_274)
        diagnostics.changed(true, false, 1_280)
        assertEquals(0, hints)
        play(8_000, 1_331)
        assertEquals(1, hints)
        play(16_000)
        play(24_000)
        assertEquals(1, hints)
        assertEquals(listOf("music repeated_short_pause count=2 carplay_stream_seen=false"),
            events.filter { it.startsWith("music repeated_short_pause") })
    }

    @Test fun normalPlaybackAndVeryBriefTapsBreakTheSequence() {
        play(0)
        play(3_000, 30_000)
        play(34_000)
        play(36_000, 799)
        play(38_000)
        play(40_000, 2_001)
        play(44_000, 800)
        assertEquals(0, hints)
        play(46_000, 2_000)
        assertEquals(1, hints)
    }

    @Test fun aMediaStreamBetweenOrDuringAttemptsClearsThePendingStop() {
        play(0)
        diagnostics.changed(false, true, 1_400)
        diagnostics.changed(false, false, 1_600)
        play(2_000)
        diagnostics.changed(true, true, 4_000)
        diagnostics.changed(false, true, 4_100)
        diagnostics.changed(false, false, 4_900)
        diagnostics.changed(true, false, 5_300)
        play(6_000)
        assertEquals(0, hints)
        play(8_000)
        assertEquals(1, hints)
    }

    @Test fun stopsAtLeastFortyFiveSecondsApartDoNotCountAsConsecutive() {
        play(0)
        play(45_000)
        assertEquals(0, hints)
        play(89_999)
        assertEquals(1, hints)
    }

    @Test fun closingAConnectionNeverCountsAsPauseOrCarriesAnAttemptAcrossConnections() {
        play(0)
        diagnostics.changed(true, true, 2_000)
        diagnostics.changed(true, false, 3_300, sessionEnded = true)
        play(4_000)
        assertEquals(0, hints)
        play(6_000)
        assertEquals(1, hints)
        diagnostics.changed(true, false, 8_000, sessionEnded = true)
        play(9_000)
        play(11_000)
        assertEquals(2, hints)
    }

    @Test fun unconfiguredDiagnosticsRemainPassive() {
        val passive = PlaybackDiagnostics { events.add(it) }
        for (start in listOf(0L, 4_000L)) {
            passive.changed(true, true, start)
            passive.changed(true, false, start + 1_300)
        }
        assertEquals(4, events.size)
        assertTrue(events.all { it.startsWith("music source=iphone ") })
    }
}
