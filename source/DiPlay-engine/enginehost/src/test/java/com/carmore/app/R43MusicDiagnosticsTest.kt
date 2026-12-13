package com.carmore.app

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R43MusicDiagnosticsTest {
    private val app = RuntimeEnvironment.getApplication()
    private val log = File(app.filesDir, "carplay-session.log")

    private fun events(): List<String> {
        val writer = CarPlayDiagnostics.javaClass.getDeclaredField("writer")
            .apply { isAccessible = true }.get(CarPlayDiagnostics) as ExecutorService
        writer.submit {}.get(5, TimeUnit.SECONDS)
        return if (log.exists()) log.readLines() else emptyList()
    }

    @Test fun onlyAnIdentifiedDeviceCanBeReportedAsTheCurrentPhone() {
        val adapter = app.getSystemService(BluetoothManager::class.java)!!.adapter
        val phone = adapter.getRemoteDevice("02:00:00:00:00:01")
        val other = adapter.getRemoteDevice("02:00:00:00:00:02")
        val intent = Intent("android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED")
        fun peer() = EngineKeepAliveService.broadcastPeer(intent) { if (it == phone) "current" else "other" }
        assertEquals("unknown", peer())
        intent.putExtra(BluetoothDevice.EXTRA_DEVICE, other)
        assertEquals("other", peer())
        intent.putExtra(BluetoothDevice.EXTRA_DEVICE, phone)
        assertEquals("current", peer())
        assertEquals("unknown", EngineKeepAliveService.broadcastPeer(intent) { throw SecurityException() })
    }

    @Test fun samplesAndroidMediaVolumeOnPhoneChangesAndBluetoothStartOnly() {
        CarPlayDiagnostics.setEnabled(app, true)
        val audio = app.getSystemService(AudioManager::class.java)!!
        val stream = AudioManager.STREAM_MUSIC
        fun snapshot() = "android_music_volume=${audio.getStreamVolume(stream)} " +
            "android_music_max=${audio.getStreamMaxVolume(stream)} android_muted=${audio.isStreamMute(stream)} " +
            "android_fixed=${audio.isVolumeFixed} android_mode=${audio.mode}"
        val before = snapshot()
        val start = events().size
        CarPlayDiagnostics.sampleBluetoothSignal(app, true, "current")
        CarPlayDiagnostics.sampleMusicLink(app, true)
        CarPlayDiagnostics.sampleMusicLink(app, false)
        CarPlayDiagnostics.sampleBluetoothSignal(app, false, "other")
        val lines = events().drop(start)
        assertEquals(4, lines.size)
        CarPlayDiagnostics.sampleStreamVolume(app)
        assertTrue(events().last().endsWith("music stream_volume $before"))
        assertTrue(lines[0].endsWith("music source=car_a2dp_signal playing=true peer=current $before"))
        assertTrue(lines[1].contains("music phone_playing=true car_a2dp_sink="))
        assertTrue(lines[2].contains("music phone_playing=false car_a2dp_sink="))
        assertTrue(lines[1].endsWith(before) && lines[2].endsWith(before))
        assertTrue(lines[3].endsWith("music source=car_a2dp_signal playing=false peer=other"))
        assertEquals(before, snapshot())
    }

    @Test fun disabledSamplingSkipsServicesAndUnavailableAudioStaysUnknown() {
        val calls = AtomicInteger()
        val denied = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? {
                calls.incrementAndGet()
                throw SecurityException("private")
            }
        }
        CarPlayDiagnostics.setEnabled(app, false)
        val start = events().size
        CarPlayDiagnostics.sampleBluetoothSignal(denied, true, "current")
        CarPlayDiagnostics.sampleMusicLink(denied, true)
        assertEquals(start, events().size)
        assertEquals(0, calls.get())

        CarPlayDiagnostics.setEnabled(app, true)
        CarPlayDiagnostics.sampleBluetoothSignal(denied, true, "private")
        val line = events().drop(start).single()
        assertTrue(line.contains("peer=unknown android_music_volume=unknown android_music_max=unknown"))
        assertTrue(line.endsWith("android_muted=unknown android_fixed=unknown android_mode=unknown"))
        assertFalse(line.contains("private"))
    }
}
