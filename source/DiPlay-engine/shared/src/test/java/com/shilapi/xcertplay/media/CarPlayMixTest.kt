package com.shilapi.xcertplay.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat as AndroidAudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Looper
import com.shilapi.xcertplay.airplay.AudioCodecKind
import com.shilapi.xcertplay.airplay.AudioFormat
import com.shilapi.xcertplay.airplay.AudioStreamId
import com.shilapi.xcertplay.media.AudioFocusAutoYieldTest.VolumeTrackingAudioTrack
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [VolumeTrackingAudioTrack::class])
class CarPlayMixTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val manager get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    private val tracks = mutableListOf<AudioTrack>()
    private val coordinators = mutableListOf<AudioFocusCoordinator>()
    private fun controller(focus: Boolean = true) = AudioFocusCoordinator(context, focus).also {
        coordinators.add(it)
        it.setCarPlayMix(1f, false, 0)
    }
    private fun track(): AudioTrack = AudioTrack.Builder().setAudioAttributes(attributes)
        .setAudioFormat(AndroidAudioFormat.Builder().setSampleRate(44100)
            .setEncoding(AndroidAudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AndroidAudioFormat.CHANNEL_OUT_STEREO).build())
        .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(4096).build().also(tracks::add)
    private fun gains(track: AudioTrack) = VolumeTrackingAudioTrack.volumes[track].orEmpty()
    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun AndroidMediaSink.renderer(format: AudioFormat): Any =
        AndroidMediaSink::class.java.getDeclaredMethod("audioRenderer", AudioStreamId::class.java,
            AudioFormat::class.java).apply { isAccessible = true }
            .invoke(this, AudioStreamId(format.payloadType, format.audioType), format)

    private fun AndroidMediaSink.startWithoutWorker(format: AudioFormat): Any {
        val renderer = renderer(format)
        renderer.javaClass.getDeclaredField("started").apply { isAccessible = true }.setBoolean(renderer, true)
        onAudioStarted(AudioStreamId(format.payloadType, format.audioType), format, 0)
        return renderer
    }

    private fun AndroidMediaSink.afterMix(type: Int, label: String): ByteArray {
        val renderer = renderer(AudioFormat(AudioCodecKind.LPCM, 48_000, 1, type, label))
        val mute = renderer.javaClass.getDeclaredMethod("attenuateNavigation", ByteArray::class.java,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply { isAccessible = true }
        return byteArrayOf(1, 2, 3, 4).also { mute.invoke(renderer, it, 1, 2) }
    }

    @Before fun setup() {
        VolumeTrackingAudioTrack.volumes.clear()
        shadowOf(manager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    @After fun cleanup() {
        coordinators.forEach(AudioFocusCoordinator::close)
        tracks.forEach(AudioTrack::release)
        VolumeTrackingAudioTrack.volumes.clear()
    }

    @Test fun systemAndPromptCanEachKeepMusicQuietWithoutMutingSpeech() {
        val controller = controller()
        val music = track()
        val speech = track()
        val phone = track()
        val siri = track()
        controller.acquire(music, AudioChannel.MEDIA, attributes)
        controller.acquire(speech, AudioChannel.MEDIA, attributes, music = false)
        controller.acquire(phone, AudioChannel.PHONE, attributes)
        controller.acquire(siri, AudioChannel.ASSISTANT, attributes)
        controller.setCarPlayMix(0.4f, false, 0)
        controller.onExternalFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        controller.onExternalFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        controller.onExternalFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        controller.setCarPlayMix(1f, false, 350)
        advance(400)
        assertEquals(listOf(0.4f, 0.2f, 0.4f, 0f), gains(music))
        controller.onExternalFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(1f, gains(music).last(), 0f)
        listOf(speech, phone, siri).forEach { assertTrue(gains(it).isEmpty()) }
    }

    @Test fun usbRampsInBothDirectionsWithoutFocusAndANewTrackInheritsTheMix() {
        val controller = controller(focus = false)
        val first = track()
        val next = track()
        val request = shadowOf(manager).lastAudioFocusRequest
        controller.acquire(first, AudioChannel.MEDIA, attributes)
        controller.setCarPlayMix(0.4f, false, 160)
        advance(80)
        val midway = gains(first).last()
        assertTrue(midway > 0.4f && midway < 1f)
        controller.release(first)
        controller.acquire(next, AudioChannel.MEDIA, attributes)
        assertEquals(midway, gains(next).last(), 0f)
        controller.setCarPlayMix(0.4f, false, 160)
        advance(80)
        assertEquals(0.4f, gains(next).last(), 0f)
        controller.setCarPlayMix(1f, false, 350)
        advance(350)
        assertEquals(1f, gains(next).last(), 0f)
        assertEquals(midway, gains(first).last(), 0f)
        assertSame(request, shadowOf(manager).lastAudioFocusRequest)
    }

    @Test fun callCancelsRecoveryAndCloseDropsAllPendingSteps() {
        val controller = controller()
        val music = track()
        val nav = track()
        controller.acquire(music, AudioChannel.MEDIA, attributes)
        controller.registerGuidance(nav)
        controller.setCarPlayMix(0.2f, false, 0)
        controller.setCarPlayMix(1f, false, 350)
        advance(160)
        controller.setCarPlayMix(0f, true, 0)
        val secondNav = track()
        controller.registerGuidance(secondNav)
        controller.release(nav)
        controller.onExternalFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        advance(500)
        assertEquals(0f, gains(music).last(), 0f)
        controller.setCarPlayMix(1f, false, 350)
        assertEquals(listOf(0f), gains(nav))
        assertEquals(listOf(0f, 1f), gains(secondNav))
        advance(32)
        val beforeClose = gains(music).toList()
        controller.close()
        controller.setCarPlayMix(1f, false, 0)
        advance(500)
        assertEquals(beforeClose, gains(music))
    }

    @Test fun mutingOnlyErasesGuidancePcmAndNeverSharedAudioOrAlerts() {
        val sink = AndroidMediaSink()
        val guidance = listOf(101 to "default", 101 to "compatibility", 100 to "navigation", 101 to "guidance")
        val otherAudio = listOf(100 to "default", 100 to "compatibility", 101 to "alert", 100 to "telephony",
            100 to "speechrecognition", 100 to "media", 102 to "media", 103 to "media")
        try {
            sink.setCarPlayMix(0f, true, 0)
            for ((type, label) in guidance + otherAudio) {
                val expected = if ((type to label) in guidance) byteArrayOf(1, 0, 0, 4) else byteArrayOf(1, 2, 3, 4)
                assertArrayEquals("type=$type label=$label", expected, sink.afterMix(type, label))
            }
        } finally {
            sink.close()
        }
    }

    @Test fun onlyConfirmedSharedGuidanceIsMutedUntilTheVeryNextUnmutedWrite() {
        val sink = AndroidMediaSink()
        val original = byteArrayOf(1, 2, 3, 4)
        val muted = byteArrayOf(1, 0, 0, 4)
        try {
            sink.setSharedGuidanceMuted(true)
            assertArrayEquals(original, sink.afterMix(100, "default"))
            sink.setCarPlayMix(0f, true, 0)
            sink.setSharedGuidanceMuted(true)
            for (label in listOf("default", "compatibility")) assertArrayEquals(muted, sink.afterMix(100, label))
            for (label in listOf("alert", "telephony", "speechrecognition", "voicemessage", "media")) {
                assertArrayEquals(original, sink.afterMix(100, label))
            }
            sink.setSharedGuidanceMuted(false)
            assertArrayEquals(original, sink.afterMix(100, "default"))
            assertArrayEquals(muted, sink.afterMix(101, "default"))
            sink.setSharedGuidanceMuted(true)
            sink.setCarPlayMix(1f, false, 0)
            assertArrayEquals(original, sink.afterMix(100, "compatibility"))
        } finally {
            sink.close()
        }
    }

    @Test fun defaultTracksWaitForTheFirstAudibleSampleAndReportTheirOwnEnd() {
        val sink = AndroidMediaSink()
        val events = mutableListOf<Pair<AudioStreamId, Boolean>>()
        sink.onCarPlayAudioActivity = { id, active -> events.add(id to active) }
        try {
            val phone = AudioStreamId(100, "telephony")
            sink.startWithoutWorker(AudioFormat(AudioCodecKind.LPCM, 48_000, 1, phone.type, phone.audioType))
            assertEquals(listOf(phone to true), events)
            for (type in listOf(100, 101)) for (label in listOf("default", "compatibility")) {
                events.clear()
                val id = AudioStreamId(type, label)
                val renderer = sink.startWithoutWorker(AudioFormat(AudioCodecKind.LPCM, 48_000, 1, type, label))
                val activity = renderer.javaClass.getDeclaredField("activity").apply { isAccessible = true }
                    .get(renderer) as CarPlayAudioPulse
                activity.onPacket()
                activity.onPcm(ByteArray(8), 0, 8)
                assertTrue(events.isEmpty())
                repeat(2) { activity.onPcm(byteArrayOf(0, -64), 0, 2) }
                assertEquals(listOf(id to true), events)
                advance(150)
                activity.onPcm(byteArrayOf(0, 64), 0, 2)
                sink.onAudioStopped(id)
                advance(150)
                activity.onPcm(byteArrayOf(0, 64), 0, 2)
                assertEquals(listOf(id to true, id to true, id to false), events)
            }
            sink.onAudioStopped(phone)
            assertEquals(phone to false, events.last())
        } finally {
            sink.close()
        }
    }

    @Test fun liveAndBufferedMusicOnlySignalEdgesAndClosingClearsTheObserver() {
        val sink = AndroidMediaSink()
        val events = mutableListOf<Pair<AudioStreamId, Boolean>>()
        sink.onCarPlayAudioActivity = { id, active -> events.add(id to active) }
        try {
            for (type in listOf(100, 102, 103)) {
                val id = AudioStreamId(type, "media")
                val format = AudioFormat(AudioCodecKind.AAC_LC, 48_000, 2, type)
                sink.startWithoutWorker(format)
                advance(200)
                sink.onAudioRtp(id, format, ByteArray(20), 1024)
                sink.onAudioStopped(id)
                sink.onAudioStopped(id)
                assertEquals(listOf(id to true, id to false), events)
                events.clear()
            }
        } finally {
            sink.close()
        }
        assertNull(sink.onCarPlayAudioActivity)
    }

    @Test fun lateMusicPacketsCannotReplaceANewTrackOrReopenAStoppedOne() {
        val sink = AndroidMediaSink()
        val renderers = AndroidMediaSink::class.java.getDeclaredField("audioRenderers")
            .apply { isAccessible = true }.get(sink) as Map<*, *>
        fun queued(renderer: Any) = (renderer.javaClass.getDeclaredField("queue")
            .apply { isAccessible = true }.get(renderer) as Collection<*>).size
        try {
            for (type in listOf(100, 102, 103)) {
                val id = AudioStreamId(type, "media")
                val old = AudioFormat(AudioCodecKind.AAC_LC, 44_100, 2, type)
                val next = AudioFormat(AudioCodecKind.AAC_LC, 48_000, 2, type)
                val first = sink.startWithoutWorker(old)
                sink.onAudioRtp(id, old, ByteArray(20), 0)
                assertEquals(1, queued(first))
                sink.onAudioStopped(id)
                sink.onAudioRtp(id, old, ByteArray(20), 1024)
                assertFalse("late packet reopened type $type", renderers.containsKey(id))
                val current = sink.startWithoutWorker(next)
                sink.onAudioRtp(id, old, ByteArray(20), 2048)
                assertSame(current, renderers[id])
                assertEquals(0, queued(current))
                sink.onAudioRtp(id, next, ByteArray(20), 0)
                assertEquals(1, queued(current))
                sink.onAudioStopped(id)
            }
        } finally {
            sink.close()
        }
    }

    @Test fun promptSilenceExpiresWhileVoicePacketsKeepACallAlive() {
        var prompts = 0
        var calls = 0
        val nav = CarPlayAudioPulse("default") { prompts++ }
        val phone = CarPlayAudioPulse("telephony") { calls++ }
        repeat(10) {
            advance(50)
            nav.onPacket()
            nav.onPcm(byteArrayOf(0, 0, -1, -1), 0, 4)
            phone.onPacket()
        }
        assertEquals(0, prompts)
        assertEquals(3, calls)
        repeat(2) { nav.onPcm(byteArrayOf(0, -128), 0, 2) }
        assertEquals(1, prompts)
        advance(150)
        nav.onPcm(byteArrayOf(0, 127), 0, 2)
        assertEquals(2, prompts)
    }
}
