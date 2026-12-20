package com.shilapi.xcertplay.media

import android.media.AudioTrack
import com.shilapi.xcertplay.airplay.AudioCodecKind
import com.shilapi.xcertplay.airplay.AudioFormat
import com.shilapi.xcertplay.airplay.AudioStreamId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [DirectMusicTrackTest.Track::class])
class DirectMusicTrackTest {
    @Test fun smallRomTracksKeepTheirOriginalFirstStartAndUseOnlyAvailableHeadroom() {
        for (direct in listOf(false, true)) for (payload in listOf(100, 102, 103)) {
            runTrack(direct, payload, 96_000, if (direct && payload != 103) 76_800 else 57_600)
        }
    }

    @Test fun onlyDirectRealtimeMusicUsesTheLargerReserveWhenGranted() {
        for (direct in listOf(false, true)) for (payload in listOf(100, 102, 103)) {
            val realTimeDirect = direct && payload != 103
            runTrack(direct, payload, 211_200, if (realTimeDirect) 172_800 else 57_600,
                firstTarget = if (realTimeDirect) 96_000 else 57_600)
        }
    }

    @Test fun aReducedCapacityLeavesSpaceForTheLastBlockingWrite() {
        runTrack(true, 102, 61_440, 61_440 - 2048)
        runTrack(true, 102, 57_600, 57_600 - 2048)
    }

    @Test fun firstStartAndRefillCannotBlockOnATinyTrack() {
        // A partial first write leaves less than a 2 KiB chunk free on the paused track.
        for (direct in listOf(false, true)) {
            runTrack(direct, 102, 3072, 2048, firstFragment = 1200)
            runTrack(direct, 102, 1024, 2048)
        }
    }

    private fun runTrack(direct: Boolean, payload: Int, capacity: Int, target: Int, firstFragment: Int = 0,
        firstTarget: Int = 57_600) {
        Track.capacity = capacity
        Track.head = 0
        Track.underruns = 0
        Track.queued = 0
        Track.playing = false
        val events = mutableListOf<String>()
        val sink = AndroidMediaSink(directMusicRecovery = direct, onAudioDiagnostic = events::add)
        val create = AndroidMediaSink::class.java.getDeclaredMethod("audioRenderer",
            AudioStreamId::class.java, AudioFormat::class.java).apply { isAccessible = true }
        val renderer = create.invoke(sink, AudioStreamId(payload, "media"),
            AudioFormat(AudioCodecKind.AAC_LC, 48_000, 2, payload, "media"))
        val type = renderer.javaClass
        fun call(name: String) = type.getDeclaredMethod(name).apply { isAccessible = true }.invoke(renderer)
        fun write(bytes: Int) {
            type.getDeclaredMethod("writePcm", ByteArray::class.java,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply { isAccessible = true }
                .invoke(renderer, ByteArray(bytes), 0, bytes)
        }
        try {
            call("createTrack")
            val start = minOf(firstTarget, capacity - 2048).coerceAtLeast(2048)
            if (firstFragment > 0) write(firstFragment)
            if (firstTarget > 57_600) {
                write(57_600)
                assertFalse("must wait for a second burst", Track.playing)
                write(start - 57_600)
            } else write(start)
            assertTrue("first start $events", Track.playing)
            Track.head = (firstFragment + start) / 4
            Track.queued = 0
            call("maintainPlaybackBuffer")
            assertTrue("empty track without underrun", Track.playing)
            Track.underruns++
            call("maintainPlaybackBuffer")
            assertFalse("should refill", Track.playing)
            write(start)
            assertEquals(target == start, Track.playing)
            if (target > start) {
                assertTrue(events.any { it.contains("directTargetMs=${target * 1000 / 192_000}") })
                write(target - start)
                assertTrue("did not restart", Track.playing)
            } else assertTrue(events.none { "directTargetMs=" in it })
        } finally {
            call("release")
            sink.close()
        }
        assertFalse("release kept playing", Track.playing)
        assertEquals("release left old PCM", 0, Track.queued)
    }

    @Implements(AudioTrack::class)
    class Track {
        @Implementation fun getBufferSizeInFrames() = capacity / 4
        @Implementation fun getPlaybackHeadPosition() = head
        @Implementation fun getUnderrunCount() = underruns
        @Implementation fun flush() { if (!playing) queued = 0 }
        @Implementation fun pause() { playing = false }
        @Implementation fun play() { playing = true }
        @Implementation fun write(bytes: ByteArray, offset: Int, size: Int, mode: Int): Int {
            if (!playing) queued += size
            check(queued <= capacity) { "blocking write on a full track" }
            return size
        }

        companion object {
            var capacity = 0
            var queued = 0
            var head = 0
            var underruns = 0
            var playing = false
            @JvmStatic @Implementation
            fun getMinBufferSize(rate: Int, mask: Int, encoding: Int): Int = 4096
        }
    }
}
