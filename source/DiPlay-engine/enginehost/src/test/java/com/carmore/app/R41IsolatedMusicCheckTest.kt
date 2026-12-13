package com.carmore.app

import org.junit.Assert.*
import org.junit.Test

class R41IsolatedMusicCheckTest {
    private val results = mutableListOf<String>()
    private val timers = mutableListOf<(Boolean) -> Unit>()
    private var hints = 0
    private val check = IsolatedMusicCheck({ timers.add(it) }, { results.add(it) }).apply {
        onHint = {
            hints++
            true
        }
    }
    private val stats = "audio stats audioType=media channel=MEDIA rx=8 writtenFrames=400 " +
        "playState=3 playbackHeadFrames=200 playbackAdvanceFrames=100 ended=false"

    @Test fun phoneProgressAloneCanNeverProveCarPlayback() {
        check.phone(true)
        check.phone(true)
        check.audio("Audio: ready audioType=media ")
        check.audio(stats.replace("media", "speechrecognition"))
        check.audio(stats.replace("media", "telephony"))
        timers.single()(true)
        assertEquals(1, hints)
        assertTrue(results.last().contains("output=unconfirmed"))
        check.phone(false)
        check.phone(true)
        timers.last()(true)
        assertEquals(1, hints)
    }

    @Test fun noPhoneSpeakerInferenceForUnknownConnectedOrReconnectedBluetooth() {
        check.phone(true)
        timers.single()(false)
        assertTrue(results.last().contains("media_disconnect_confirmed=false"))
        assertEquals(0, hints)
    }

    @Test fun countFramesOnlyForMusicAndDoNotTreatSilentTracksAsOutput() {
        check.phone(true)
        check.audio(stats.replace("playbackAdvanceFrames=100", "playbackAdvanceFrames=0"))
        timers.single()(true)
        assertFalse(results.any { "output=advancing" in it })
        assertTrue(results.last().contains("output=received"))
        assertEquals(0, hints)
        check.phone(false)
        check.phone(true)
        check.audio(stats)
        timers.last()(true)
        assertTrue(results.last().contains("output=advancing"))
        assertEquals(0, hints)
    }

    @Test fun hiddenProjectionDoesNotUseUpTheForegroundHint() {
        val foreground = check.onHint
        for (callback in listOf(null, { false }, foreground, foreground)) {
            check.onHint = callback
            check.phone(true)
            timers.last()(true)
            check.phone(false)
        }
        assertEquals(1, hints)
    }

    @Test fun pauseStaleTimersAndSessionEndCannotTriggerHints() {
        check.phone(true)
        check.phone(false)
        check.phone(true)
        timers.first()(true)
        check.reset()
        timers.last()(true)
        assertEquals(0, hints)
    }

    @Test fun ambiguousDefaultStreamOrPlaybackAlreadyInProgressShouldNotTriggerHints() {
        check.phone(true)
        check.audio(stats.replace("audioType=media", "audioType=default"))
        timers.single()(true)
        assertEquals(0, hints)
        assertTrue(results.last().contains("output=unknown_stream"))
        check.phone(false)
        check.phone(true)
        check.audio(stats.replace("playbackAdvanceFrames=100", "playbackAdvanceFrames=-1"))
        timers.last()(true)
        assertEquals(0, hints)
        assertTrue(results.last().contains("output=advancing"))
    }
}
