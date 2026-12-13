package com.carmore.app

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.shilapi.xcertplay.airplay.*
import java.net.Socket
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R35AudioTest {
    private val base = AirPlayConfig("test", "02:00:00:00:00:02", "02:00:00:00:00:01",
        "1.0", AirPlayDisplayConfig(800, 480), microphone = true, microphoneOpus = false)

    @Test fun olderSettingsOfferBothWirelessMusicPathsWithoutChangingUsbOrTheIsolationChoice() {
        val saved = WirelessCarPlaySettings.decode("""{"enabled":true,"isolate_media":true}""")
        assertTrue(saved.isolateBluetoothMedia)
        for (direct in listOf(false, true)) {
            val plan = saved.copy(useWifiDirect = direct).audioPlan(true)
            val config = plan.applyTo(base)
            assertTrue(config.preferWirelessCarPlayMusic)
            val info = AirPlayInfoPlist.build(config)
            assertTrue(info.containsKey("mainBufferedInfo"))
            val formats = (info["audioFormats"] as List<*>).filterIsInstance<Map<*, *>>()
            val music = formats.filter { it["audioType"] == "media" }.map { it["type"] }
            assertEquals(listOf(100, 102, 103), music)
            assertFalse(plan.isolate)
            assertTrue(plan.focus)
            assertFalse(plan.holdFocus)
        }
        for (choice in WirelessSound.entries) {
            val wired = saved.copy(sound = choice).audioPlan(false)
            assertEquals(base, wired.applyTo(base))
            assertFalse(wired.focus || wired.isolate || wired.holdFocus)
        }
        assertFalse(WirelessCarPlaySettings().audioPlan(true).isolate)
    }

    @Test fun onlyEnhancedWirelessWithoutCarBluetoothPrefersCarPlayMusic() {
        for (sound in WirelessSound.entries) for (bluetooth in listOf(false, true)) {
            val settings = WirelessCarPlaySettings(enabled = true, sound = sound,
                useCarBluetooth = bluetooth, isolateBluetoothMedia = true)
            val wireless = settings.audioPlan(true)
            assertFalse(wireless.isolate)
            assertEquals(sound == WirelessSound.ENHANCED && !bluetooth,
                wireless.applyTo(base).preferWirelessCarPlayMusic)
            assertEquals(base, settings.audioPlan(false).applyTo(base))
        }
    }

    private fun labels(view: View): Sequence<TextView> = sequence {
        if (view is TextView) yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(labels(view.getChildAt(i)))
    }

    @Test fun bluetoothSelectionNeverCompetesForAudioAndSwitchingBackKeepsIsolationDormant() {
        val app = RuntimeEnvironment.getApplication()
        val initial = WirelessCarPlaySettings(enabled = true, useWifiDirect = true, isolateBluetoothMedia = true)
        initial.save(app)
        val controller = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        try {
            val rows = labels(controller.get().findViewById(android.R.id.content)).toList()
            val sound = rows.single { it.text.startsWith("声音输出") }
            val isolation = rows.single { it.text.startsWith("隔离车机蓝牙媒体") }
            fun choose(mode: WirelessSound) {
                sound.performClick()
                val list = ShadowAlertDialog.getLatestAlertDialog().listView
                assertTrue(list.performItemClick(null, mode.ordinal, mode.ordinal.toLong()))
            }
            choose(WirelessSound.BLUETOOTH)
            val saved = WirelessCarPlaySettings.read(app)
            assertEquals(initial.copy(sound = WirelessSound.BLUETOOTH), saved)
            val bluetooth = saved.audioPlan(true)
            assertFalse(bluetooth.focus || bluetooth.isolate || bluetooth.holdFocus)
            assertFalse(isolation.isEnabled)
            val info = AirPlayInfoPlist.build(bluetooth.applyTo(base))
            assertFalse(info.containsKey("audioFormats") || info.containsKey("mainBufferedInfo"))
            assertTrue(info.containsKey("displays"))
            choose(WirelessSound.STANDARD)
            val restored = WirelessCarPlaySettings.read(app)
            assertEquals(initial.copy(sound = WirelessSound.STANDARD), restored)
            val standard = restored.audioPlan(true)
            assertTrue(standard.focus && standard.holdFocus)
            assertFalse(standard.isolate || isolation.isEnabled)
            assertEquals(base, standard.applyTo(base))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun aBluetoothLinkOrUnknownStateIsNotAPlaybackSignal() {
        val event = android.content.Intent("android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED")
        val state = android.bluetooth.BluetoothProfile.EXTRA_STATE
        assertNull(EngineKeepAliveService.carBluetoothPlaying(event))
        event.putExtra(state, android.bluetooth.BluetoothProfile.STATE_CONNECTED)
        assertNull(EngineKeepAliveService.carBluetoothPlaying(event))
        event.putExtra(state, android.bluetooth.BluetoothA2dp.STATE_PLAYING)
        assertEquals(true, EngineKeepAliveService.carBluetoothPlaying(event))
        event.putExtra(state, android.bluetooth.BluetoothA2dp.STATE_NOT_PLAYING)
        assertEquals(false, EngineKeepAliveService.carBluetoothPlaying(event))
        event.action = android.bluetooth.BluetoothA2dp.ACTION_PLAYING_STATE_CHANGED
        assertNull(EngineKeepAliveService.carBluetoothPlaying(event))
    }

    @Test fun bluetoothRejectsStaleMusicOffersButKeepsCallsSiriAndGuidance() {
        val events = mutableListOf<String>()
        val received = mutableListOf<Int>()
        val target = object : AirPlayMediaHandler {
            override fun onAudio(session: AirPlaySession, type: Int, stream: Map<String, Any?>): Map<String, Any?> {
                received.add(type)
                return mapOf("type" to type)
            }
            override fun onBufferedAudio(session: AirPlaySession, stream: Map<String, Any?>): Map<String, Any?> {
                received.add(103)
                return mapOf("type" to 103)
            }
        }
        AirPlaySession(Socket(), base, AirPlayIdentity.generate(), PairingStore(), null,
            object : AirPlaySessionListener {}, target).use { session ->
            val media = mapOf("audioType" to "Media")
            val bt = CarMoreAudioHandler(target, WirelessSound.BLUETOOTH, events::add)
            assertNull(bt.onAudio(session, 100, media))
            assertNull(bt.onAudio(session, 102, emptyMap()))
            assertNull(bt.onAudio(session, 102, mapOf("audioType" to "default")))
            assertNull(bt.onBufferedAudio(session, media))
            assertTrue(received.isEmpty())
            assertTrue(events.all { "reason=bluetooth_music" in it })
            bt.onAudio(session, 100, emptyMap())
            bt.onAudio(session, 100, mapOf("audioType" to "telephony"))
            bt.onAudio(session, 101, mapOf("audioType" to "navigation"))
            bt.onAudio(session, 102, mapOf("audioType" to "Siri"))
            assertEquals(listOf(100, 100, 101, 102), received)
            for (choice in listOf(null, WirelessSound.ENHANCED, WirelessSound.STANDARD)) {
                val handler = CarMoreAudioHandler(target, choice, events::add)
                assertNotNull(handler.onAudio(session, 100, media))
                assertNotNull(handler.onAudio(session, 102, media))
                assertNotNull(handler.onBufferedAudio(session, media))
            }
        }
    }

    @Test fun onlyUnlabelledWirelessHighQualityAacIsClassifiedAsMusic() {
        val events = mutableListOf<String>()
        val received = mutableListOf<Map<String, Any?>>()
        val target = object : AirPlayMediaHandler {
            override fun onAudio(session: AirPlaySession, type: Int, stream: Map<String, Any?>): Map<String, Any?>? {
                received.add(stream)
                return if (type == 102) mapOf("dataPort" to 91) else null
            }
        }
        val stream = mapOf("audioFormat" to 0x800000, "clientID" to "private")
        AirPlaySession(Socket(), base, AirPlayIdentity.generate(), PairingStore(), null,
            object : AirPlaySessionListener {}, target).use { session ->
            val handler = CarMoreAudioHandler(target, WirelessSound.ENHANCED, events::add)
            assertEquals(91, handler.onAudio(session, 102, stream)?.get("dataPort"))
            assertEquals("media", received.last()["audioType"])
            assertFalse(stream.containsKey("audioType"))
            assertNull(handler.onAudio(session, 100, stream))
            assertSame(stream, received.last())
            val call = stream + ("audioType" to "telephony")
            handler.onAudio(session, 102, call)
            assertSame(call, received.last())
            CarMoreAudioHandler(target, WirelessSound.STANDARD, events::add).onAudio(session, 102, stream)
            assertSame(stream, received.last())
            assertNull(handler.onBufferedAudio(session, stream))
            handler.onTeardown(session, 102)
            assertTrue(events.any { "type=102" in it && "accepted=true" in it })
            assertTrue(events.any { "type=103" in it && "accepted=false" in it })
            assertTrue(events.none { "private" in it || "91" in it })
        }
    }
}
