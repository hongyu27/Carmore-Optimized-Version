package com.carmore.app

import com.shilapi.xcertplay.airplay.AudioStreamId
import com.shilapi.xcertplay.airplay.CarPlayAudioSignal.*
import com.shilapi.xcertplay.airplay.CarPlayMediaButton.PAUSE
import com.shilapi.xcertplay.airplay.CarPlayMediaButton.PLAY
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import org.junit.Assert.*
import org.junit.Test

class R44ProjectionAudioTest {
    private val music = AudioStreamId(102, "media")
    private val guidance = AudioStreamId(101, "default")
    private val main = AudioStreamId(100, "default")
    private val phone = AudioStreamId(100, "telephony")
    private val message = AudioStreamId(100, "voicenote")
    private val song = CarPlayNowPlaying("Song", sourceApp = "Music", playing = true)
    private val paused = song.copy(playing = false)

    private inner class Run(reduction: Int = 60, initial: CarPlayNowPlaying = song) {
        var now = 10_000L
        val levels = mutableListOf<Triple<Float, Boolean, Long>>()
        val keys = mutableListOf<ProjectionAudio.Key>()
        var sharedMuted = false
        val p = ProjectionAudio(reduction, { now }, { gain, mute, ramp -> levels.add(Triple(gain, mute, ramp)) },
            { keys.add(it) }, {}, { sharedMuted = it })
        val buttons get() = keys.map { it.button }
        init {
            p.metadata(initial, !initial.playing)
            p.activity(music, true)
        }
        fun advance(ms: Long): Boolean {
            now += ms
            return p.tick()
        }
        fun ownPause() {
            advance(180)
            val key = keys.single()
            assertTrue(key.begin(song, false, now))
            p.completed(key, true)
            p.metadata(paused, true)
            assertEquals(listOf(PAUSE), buttons)
        }
    }

    @Test fun sixReductionsRestoreWithoutSendingAnyMusicKey() {
        for (percent in 0..100 step 20) with(Run(percent)) {
            p.signal(PROMPT, true)
            p.signal(PROMPT, true)
            assertEquals(Triple((100 - percent) / 100f, false, 160L), levels.single())
            p.signal(PROMPT, false)
            assertTrue(advance(199))
            assertEquals(1, levels.size)
            assertFalse(advance(1))
            assertEquals(Triple(1f, false, 360L), levels.last())
            assertTrue(keys.isEmpty())
        }
    }

    @Test fun onlyRestoreAfterLastOfSeveralGuidanceSourcesStops() = with(Run()) {
        p.activity(guidance, true)
        p.signal(PROMPT, true)
        p.signal(PROMPT, false)
        advance(220)
        assertEquals(0.4f, levels.single().first)
        p.activity(guidance, false)
        assertFalse(advance(180))
        assertEquals(1f, levels.last().first)
    }

    @Test fun callWaitsForSameSongAcknowledgementAndReturnsToDuckedVolume() = with(Run()) {
        p.signal(PROMPT, true)
        p.signal(CALL, true)
        assertEquals(Triple(0f, true, 0L), levels.last())
        assertTrue(sharedMuted)
        ownPause()
        p.activity(music, false)
        p.signal(CALL, false)
        assertEquals(Triple(0.4f, false, 360L), levels.last())
        assertFalse(sharedMuted)
        advance(549)
        assertEquals(1, keys.size)
        advance(1)
        assertEquals(listOf(PAUSE, PLAY), buttons)
        val key = keys.last()
        assertTrue(key.begin(paused, true, now))
        assertFalse(key.begin(paused, true, now))
        p.completed(key, true)
        p.signal(PROMPT, false)
        assertFalse(advance(200))
        assertEquals(1f, levels.last().first)
    }

    @Test fun messageAndCallOverlapAndResumeOnlyOnceAfterBothEnd() = with(Run()) {
        p.activity(message, true)
        ownPause()
        p.signal(CALL_MODE, true)
        p.activity(message, false)
        advance(3_000)
        assertEquals(1, levels.size)
        p.signal(CALL_MODE, false)
        advance(550)
        assertEquals(listOf(PAUSE, PLAY), buttons)
    }

    @Test fun iosPauseBeforeCommandIsLeftToIos() = with(Run()) {
        p.signal(CALL, true)
        advance(80)
        p.metadata(paused, true)
        advance(300)
        p.signal(CALL, false)
        assertFalse(advance(800))
        assertTrue(keys.isEmpty())
    }

    @Test fun alreadyPausedMissingPlayerAndMissingTrackNeverGetKeys() {
        for (item in listOf(paused, song.copy(title = ""), song.copy(sourceApp = null))) with(Run(initial = item)) {
            p.signal(CALL, true)
            advance(200)
            p.signal(CALL, false)
            advance(600)
            assertTrue(keys.isEmpty())
        }
        with(Run()) {
            p.activity(music, false)
            p.signal(CALL, true)
            advance(200)
            assertTrue(keys.isEmpty())
        }
    }

    @Test fun noResumeOnStopNoResponseOrFailedKey() {
        for (mode in listOf("stop", "no response", "failed")) with(Run()) {
            p.signal(CALL, true)
            advance(200)
            val key = keys.single()
            assertTrue(key.begin(song, false, now))
            p.completed(key, mode != "failed")
            if (mode != "no response") p.metadata(paused, mode != "stop")
            p.signal(CALL, false)
            advance(600)
            assertFalse(advance(1_000))
            assertEquals(listOf(PAUSE), buttons)
        }
    }

    @Test fun neverResumeAfterSongOrAppChangeManualKeyOrEarlyResume() {
        for (mode in 0..3) with(Run()) {
            p.signal(CALL, true)
            ownPause()
            when (mode) {
                0 -> p.metadata(paused.copy(title = "Changed"), true)
                1 -> p.metadata(paused.copy(sourceApp = "Other"), true)
                2 -> p.signal(USER_MEDIA_KEY, true)
                else -> p.metadata(song, false)
            }
            p.signal(CALL, false)
            assertFalse(advance(550))
            assertEquals(listOf(PAUSE), buttons)
        }
    }

    @Test fun shortCallAndQueueDelayCannotPauseMusicAfterHangup() = with(Run()) {
        p.signal(CALL, true)
        advance(50)
        p.signal(CALL, false)
        assertTrue(keys.isEmpty())
        p.signal(CALL, true)
        advance(200)
        p.signal(CALL, false)
        assertFalse(keys.single().begin(song, false, now))
        assertFalse(advance(600))
    }

    @Test fun pauseThenStopBeforeResumeActuallyRunsIsHonored() = with(Run()) {
        p.signal(CALL, true)
        ownPause()
        p.signal(CALL, false)
        advance(550)
        assertFalse(keys.last().begin(paused, false, now))
        assertFalse(advance(1_501))
    }

    @Test fun queuedResumeIsCancelledBySecondCallAndRecheckedAfterwards() = with(Run()) {
        p.signal(CALL, true)
        ownPause()
        p.signal(CALL, false)
        advance(550)
        val firstPlay = keys.last()
        p.signal(CALL_MODE, true)
        assertFalse(firstPlay.begin(paused, true, now))
        p.completed(firstPlay, false)
        p.signal(CALL_MODE, false)
        advance(550)
        assertEquals(listOf(PAUSE, PLAY, PLAY), buttons)
        assertTrue(keys.last().begin(paused, true, now))
    }

    @Test fun closeCancelsOldResumeAndNewSessionCannotInheritIt() {
        with(Run()) {
            p.signal(CALL, true)
            ownPause()
            p.signal(CALL, false)
            advance(550)
            val play = keys.last()
            p.close()
            assertFalse(play.begin(paused, true, now))
            assertFalse(advance(100))
            assertEquals(Triple(1f, false, 0L), levels.last())
        }
        with(Run(initial = paused)) {
            p.signal(SESSION, true)
            assertFalse(advance(10_000))
            assertTrue(keys.isEmpty())
        }
    }

    @Test fun trailingOrSilentDefaultAudioDoesNotBecomeAVoiceNote() = with(Run()) {
        p.activity(main, true)
        advance(110)
        p.signal(PROMPT, true)
        p.signal(PROMPT, false)
        for (i in 1..6) {
            advance(150)
            p.activity(main, true)
        }
        assertEquals(Triple(0.4f, false, 160L), levels.single())
        assertFalse(advance(600))
        assertEquals(1f, levels.last().first)
        p.activity(main, true)
        advance(420)
        assertFalse(levels.last().second)
        assertFalse(advance(100))
        assertTrue(keys.isEmpty())
    }

    @Test fun sharedVoiceRequiresLivePcmAndDoesNotSilenceItselfOrSendKeys() = with(Run()) {
        p.activity(main, true)
        advance(300)
        assertFalse(levels.last().second)
        p.activity(main, true)
        assertEquals(Triple(0f, true, 0L), levels.last())
        p.activity(guidance, true)
        p.signal(PROMPT, true)
        assertFalse(sharedMuted)
        p.activity(main, false)
        advance(200)
        assertEquals(0.4f, levels.last().first)
        assertTrue(keys.isEmpty())
    }

    @Test fun wechatOnMusicStreamRemainsAudibleWhileGuidanceIsSuppressed() = with(Run()) {
        p.metadata(song.copy(sourceApp = "微信"), false)
        assertEquals(Triple(1f, true, 0L), levels.single())
        p.signal(PROMPT, true)
        advance(1_000)
        p.metadata(song, false)
        assertEquals(0.4f, levels.last().first)
        assertTrue(keys.isEmpty())
    }

    @Test fun knownCallEndingCanReleaseStaleStateButNeverAnActivePhoneStream() = with(Run()) {
        p.signal(CALL, true)
        p.signal(CALL_MODE, true)
        advance(90_000)
        assertEquals(0f, levels.single().first)
        p.signal(CALL_MODE, false)
        p.activity(phone, true)
        advance(1_600)
        assertEquals(1, levels.size)
        p.activity(phone, false)
        assertFalse(advance(200))
        assertEquals(1f, levels.last().first)
    }

    @Test fun assistantCannotMaskCallOrLeaveMusicStuck() = with(Run()) {
        p.signal(SPEECH, true)
        p.signal(CALL, true)
        ownPause()
        p.signal(CALL, false)
        advance(600)
        assertEquals(1, keys.size)
        p.signal(SPEECH, false)
        advance(550)
        assertEquals(listOf(PAUSE, PLAY), buttons)
    }

    @Test fun staleChatAppMetadataCannotMuteNavigationOnAnotherSongOrForever() {
        val chat = song.copy(sourceApp = "WeChat")
        with(Run()) {
            p.metadata(chat, false)
            p.signal(PROMPT, true)
            p.metadata(chat.copy(title = "New song"), false)
            assertEquals(Triple(0.4f, false, 360L), levels.last())
        }
        with(Run(initial = chat)) {
            p.metadata(chat.copy(elapsedMillis = 50_000), false)
            assertFalse(advance(65_001))
            assertEquals(Triple(1f, false, 360L), levels.last())
        }
    }

    @Test fun simultaneousAlternatePromptMustNotEraseSharedPhoneOrMessage() = with(Run()) {
        p.signal(CALL, true)
        p.activity(main, true)
        p.signal(PROMPT, true)
        p.activity(guidance, true)
        assertFalse(sharedMuted)
        p.signal(PROMPT, false)
        advance(180)
        p.activity(main, true)
        advance(300)
        assertFalse(sharedMuted)
        assertTrue(levels.last().second)
    }

    @Test fun alertAndLostUnduckDoNotLeaveStaleMix() = with(Run()) {
        p.activity(AudioStreamId(100, "alert"), true)
        assertTrue(levels.isEmpty())
        p.signal(PROMPT, true)
        assertFalse(advance(30_001))
        assertEquals(1f, levels.last().first)
        assertTrue(keys.isEmpty())
    }
}
