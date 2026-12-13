package com.carmore.app

import android.Manifest
import com.shilapi.xcertplay.airplay.AirPlayConfig
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig
import com.shilapi.xcertplay.airplay.AirPlayInfoPlist
import com.shilapi.xcertplay.airplay.AudioStreamId
import com.shilapi.xcertplay.airplay.MicrophoneConfig
import com.shilapi.xcertplay.media.AndroidMediaSink
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R41MicrophoneTest {
    @Test fun dormantIsolationSettingKeepsCallSpeechAndAppInputOffers() {
        val base = AirPlayConfig("test", "02:00:00:00:00:02", "02:00:00:00:00:01",
            "1", AirPlayDisplayConfig(800, 480), microphone = true, microphoneOpus = false)
        for (sound in listOf(WirelessSound.STANDARD, WirelessSound.ENHANCED)) {
            val settings = WirelessCarPlaySettings(enabled = true, sound = sound)
            val legacy = settings.copy(isolateBluetoothMedia = true).audioPlan(true)
            assertFalse(legacy.isolate)
            val config = legacy.applyTo(base)
            assertEquals(settings.audioPlan(true).applyTo(base), config)
            val formats = AirPlayInfoPlist.build(config)["audioFormats"] as List<*>
            val inputs = formats.filterIsInstance<Map<*, *>>().filter {
                it["type"] == 100 && (it["audioInputFormats"] as? Int ?: 0) != 0
            }
            assertEquals(setOf("telephony", "speechRecognition", "default", "compatibility"),
                inputs.map { it["audioType"] }.toSet())
        }
    }

    @Test fun recorderStartupAndShutdownReachDiagnosticsWithoutRealAudio() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.MODIFY_AUDIO_SETTINGS)
        val events = CopyOnWriteArrayList<String>()
        val diagnostics = PlaybackDiagnostics(events::add)
        val sink = AndroidMediaSink(context = app, onAudioDiagnostic = diagnostics::microphone)
        val reading = CountDownLatch(1)
        ShadowAudioRecord.setSourceProvider {
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInByteArray(buffer: ByteArray, offset: Int, size: Int, blocking: Boolean): Int {
                    reading.countDown()
                    Thread.sleep(5)
                    return 0
                }
            }
        }
        try {
            val id = AudioStreamId(100, "speechrecognition")
            sink.onMicrophoneStarted(id, MicrophoneConfig(id.audioType, 16000, 1, 100, 20,
                InetAddress.getLoopbackAddress(), 9, ByteArray(32)))
            assertTrue(events.toString(), reading.await(5, TimeUnit.SECONDS))
            sink.onMicrophoneStopped(id)
            assertTrue(events.toString(), events.any { it.startsWith("mic kind=speechrecognition event=start ") })
            assertTrue(events.toString(), events.any {
                "event=stats" in it && "captured=false signal=false sent=false" in it && it.endsWith("ended=true")
            })
        } finally {
            sink.close()
            ShadowAudioRecord.clearSource()
        }
    }

    @Test fun onlyFixedStagesAndBooleansLeaveTheCaptureCallback() {
        val events = mutableListOf<String>()
        val diagnostics = PlaybackDiagnostics(events::add)
        diagnostics.microphone("Microphone: stats type=telephony source=PRIVATE routedDeviceType=15 " +
            "captureBytes=9600 readErrors=0 udpSent=4 sendErrors=0 peakDbfs=-12 otherRecordings=PRIVATE ended=false")
        diagnostics.microphone("Microphone: failure type=other stage=RECORDING error=PRIVATE")
        diagnostics.microphone("Microphone: start type=PRIVATE routedDeviceType=PRIVATE")
        diagnostics.microphone("Microphone: stats type=telephony private")
        diagnostics.microphone("Microphone: recording restarted type=telephony reason=PRIVATE routedDeviceType=7")
        assertEquals(listOf(
            "mic kind=telephony event=stats route=builtin captured=true signal=true sent=true errors=false ended=false",
            "mic kind=other event=failure stage=RECORDING",
            "mic kind=telephony event=restart route=sco",
        ), events)
    }
}
