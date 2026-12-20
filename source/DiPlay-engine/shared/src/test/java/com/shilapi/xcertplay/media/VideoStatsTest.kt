package com.shilapi.xcertplay.media

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, qualifiers = "fr-rFR")
class VideoStatsTest {
    @Test fun ratesFollowTheActualWindowAndIdleWindowsStaySilent() {
        var now = 0L
        val stats = VideoStats { now }
        repeat(300) { stats.onReceived(500) }
        repeat(299) { stats.onSubmitted() }
        repeat(297) { stats.onRendered() }
        now = 4_999_999_999L
        assertNull(stats.logIfDue())
        now++
        val line = requireNotNull(stats.logIfDue())
        assertTrue(line, line.startsWith("video stats rx=60.0fps shown=59.4fps "))
        assertTrue(line, line.endsWith(" queued=59.8fps windowMs=5000"))
        now += 5_000_000_000L
        assertNull(stats.logIfDue())
        repeat(180) { stats.onReceived(500) }
        now += 6_000_000_000L
        val delayed = requireNotNull(stats.logIfDue())
        assertTrue(delayed, delayed.startsWith("video stats rx=30.0fps shown=0.0fps "))
        assertTrue(delayed, delayed.endsWith(" queued=0.0fps windowMs=6000"))
    }

    @Test fun outputAtTheWindowBoundaryIsNotCreditedToAFutureBurst() {
        var now = 0L
        val stats = VideoStats { now }
        stats.onReceived(10)
        now += 5_000_000_000L
        assertNotNull(stats.logIfDue())
        stats.onRendered()
        now += 5_000_000_000L
        val tail = requireNotNull(stats.logIfDue())
        assertTrue(tail, tail.startsWith("video stats rx=0.0fps shown=0.2fps "))
        stats.onReceived(10)
        now += 5_000_000_000L
        val next = requireNotNull(stats.logIfDue())
        assertTrue(next, next.startsWith("video stats rx=0.2fps shown=0.0fps "))
    }
}
