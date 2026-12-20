package com.shilapi.xcertplay.media

import org.junit.Assert.*
import org.junit.Test

class DirectMusicRefillTest {
    private fun refill(type: Int = 102, kind: String = "media", capacity: Int = 96_000) =
        DirectMusicRefill.create(kind, type, 57_600, capacity, 192_000, 2048)

    @Test fun acceptsOnlyRealTimeMusicAndNeverExceedsPhysicalHeadroom() {
        for (type in listOf(100, 102)) {
            assertEquals(76_800, refill(type)!!.targetBytes)
            assertEquals(60_000 - 2048, refill(type, capacity = 60_000)!!.targetBytes)
            for (capacity in listOf(0, 1024, 57_600, 59_648)) assertNull(refill(type, capacity = capacity))
            for (label in listOf("speechrecognition", "telephony", "default", "compatibility", "alert")) {
                assertNull(refill(type, label))
            }
        }
        assertNull(refill(101))
        assertNull(refill(103))
    }

    @Test fun oneShortBurstCanNeverWaitForThe500msTailOnceTheOriginalTargetIsMet() {
        val refill = refill()!!
        assertFalse(refill.ready(57_600, 0L))
        assertFalse(refill.ready(60_000, 99_999_999L))
        assertTrue(refill.ready(60_000, 100_000_000L))
        refill.reset()
        assertFalse(refill.ready(57_600, 900_000_000L))
        assertTrue(refill.ready(76_800, 900_000_001L))
    }

    @Test fun directTrackCanBridgeAn825msGapAndStillReleaseAShortLastBurst() {
        val refill = refill(capacity = 211_200)!!
        assertEquals(172_800, refill.targetBytes)
        assertFalse(refill.ready(96_000, 0L))
        assertFalse(refill.ready(150_000, 390_000_000L))
        assertTrue(refill.ready(172_800, 391_000_000L))
        refill.reset()
        assertFalse(refill.ready(96_000, 800_000_000L))
        assertTrue(refill.ready(96_000, 1_300_000_000L))
    }

    @Test fun repeatedFullRefillsSurviveTheObservedGapWithoutGrowing() {
        for (rate in listOf(44_100, 48_000)) {
            val plan = MediaAudioBuffer.plan(true, rate, 2, 4096, DirectMusicRefill.RECOVERY_MS)
            val perSecond = rate * 4
            val refill = DirectMusicRefill.create("media", 102, perSecond * 3 / 10,
                plan.trackBufferBytes, perSecond, 2048)!!
            assertEquals(perSecond / 2, refill.firstBytes)
            repeat(50) {
                refill.reset()
                val buffer = AudioBufferProgress(4)
                assertFalse(refill.ready(refill.firstBytes, 0))
                buffer.written(refill.targetBytes)
                assertTrue(refill.ready(refill.targetBytes, 400_000_000))
                val remaining = buffer.queuedBytes(rate * 825 / 1000)
                assertEquals(75L, remaining * 1000 / perSecond)
                assertTrue(refill.targetBytes + 2048 < plan.trackBufferBytes)
            }
        }
    }

    @Test fun sequenceCountersSurviveWrapIgnoreShortPacketsAndResetPerWindow() {
        val window = DirectMusicWindow()
        fun received(seq: Int) = window.packet(ByteArray(12).also {
            it[2] = (seq ushr 8).toByte()
            it[3] = seq.toByte()
        })
        fun report() = window.report(102, 48000, 211_200, 172_800, 192_000, false)
        received(65534)
        window.packet(ByteArray(8))
        received(65535)
        received(0)
        window.sample(96_000)
        window.sample(19_200)
        window.sample(64_000)
        assertTrue("minMs=100 seqSkip=0 late=0" in report())
        received(3)
        received(1)
        received(3)
        received(4)
        assertTrue("minMs=-1 seqSkip=2 late=2" in report())
        assertTrue("minMs=-1 seqSkip=0 late=0" in report())
    }
}
