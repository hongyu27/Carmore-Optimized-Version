package com.carmore.app

import org.junit.Assert.*
import org.junit.Test

class R40MusicTriggerTest {
    private val trigger = CarMusicTrigger()
    private val requests = mutableListOf<Any>()
    private var cancellations = 0
    private fun foreground() = trigger.listen { if (it == null) cancellations++ else requests.add(it) }
    private fun phone(start: Boolean, now: Long) = trigger.update(true, start, now)
    private fun stream(start: Boolean, now: Long) = trigger.update(false, start, now)

    @Test fun newStartCanSendOnceAndOnlyWhileStillPlaying() {
        foreground()
        assertTrue(requests.isEmpty())
        phone(true, 100)
        phone(true, 300)
        val first = requests.single()
        assertTrue(trigger.isCurrent(first))
        trigger.finish(first, true, 400)
        assertFalse(trigger.isCurrent(first))
        phone(true, 450)
        phone(false, 520)
        phone(true, 690)
        assertEquals(1, requests.size)
        phone(false, 2_000)
        phone(true, 5_000)
        assertEquals(2, requests.size)
        assertTrue(trigger.isCurrent(requests.last()))
    }

    @Test fun earlyPlayingAndTheTwoShortHandoffsFromR39DoNotCountAsRequests() {
        for (gap in listOf(7L, 14L)) {
            trigger.listen(null)
            phone(true, 10)
            phone(false, 4_000)
            foreground()
            phone(true, 4_000 + gap)
            phone(true, 4_900)
            assertTrue(requests.isEmpty())
        }
    }

    @Test fun quickRetryAfterTheRecordedShortPauseCanPlayEvenWhenBindingWasSlow() {
        foreground()
        for (start in listOf(100L, 4_000L)) {
            phone(true, start)
            val first = requests.last()
            val count = requests.size
            trigger.finish(first, true, start + if (start == 100L) 30L else 1_290L)
            phone(false, start + 1_320L)
            phone(true, start + 1_520L)
            assertEquals(count + 1, requests.size)
            assertTrue(trigger.isCurrent(requests.last()))
            assertFalse(trigger.isCurrent(first))
            phone(false, start + 2_000L)
        }
    }

    @Test fun handoffChatterAfterASentRequestStillDoesNotTriggerASecondPlay() {
        foreground()
        phone(true, 0)
        trigger.finish(requests.single(), true, 20)
        phone(false, 1_320)
        phone(true, 1_327)
        phone(false, 1_350)
        phone(true, 1_364)
        assertEquals(1, requests.size)
    }

    @Test fun aStopBeforeBluetoothIsReadyInvalidatesTheRequest() {
        foreground()
        phone(true, 100)
        val stale = requests.single()
        phone(false, 500)
        assertFalse(trigger.isCurrent(stale))
        assertEquals(1, cancellations)
        phone(true, 1_500)
        val next = requests.last()
        trigger.finish(stale, true, 1_600)
        assertFalse(trigger.isCurrent(stale))
        assertTrue(trigger.isCurrent(next))
    }

    @Test fun carPlayStreamCancelsAndStreamEndingNeverStartsBluetooth() {
        foreground()
        phone(true, 100)
        stream(true, 120)
        assertFalse(trigger.isCurrent(requests.single()))
        phone(false, 900)
        phone(true, 1_700)
        stream(false, 2_000)
        assertEquals(1, requests.size)
        assertEquals(1, cancellations)
    }

    @Test fun reattachingCannotReplayAnOldOrBackgroundTransition() {
        phone(true, 10)
        foreground()
        assertTrue(requests.isEmpty())
        phone(false, 100)
        phone(true, 2_000)
        val first = requests.single()
        trigger.listen(null)
        assertFalse(trigger.isCurrent(first))
        phone(false, 3_000)
        phone(true, 5_000)
        foreground()
        assertEquals(1, requests.size)
        trigger.reset()
        assertFalse(trigger.isCurrent(first))
        phone(true, 6_000)
        assertEquals(1, requests.size)
    }

    @Test fun failureDoesNotRetryUntilAnotherPlay() {
        foreground()
        phone(true, 10)
        trigger.finish(requests.single(), false, 100)
        phone(true, 1_000)
        assertEquals(1, requests.size)
        phone(false, 1_330)
        phone(true, 2_050)
        assertEquals(2, requests.size)
    }
}
