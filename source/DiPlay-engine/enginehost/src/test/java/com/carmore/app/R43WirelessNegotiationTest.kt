package com.carmore.app

import com.shilapi.xcertplay.airplay.AirPlayConfig
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig
import com.shilapi.xcertplay.airplay.AirPlayInfoPlist
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R43WirelessNegotiationTest {
    private val base = AirPlayConfig("test", "test", "", "1", AirPlayDisplayConfig(1024, 600),
        microphone = true, microphoneOpus = false)

    @Test fun onlyThePreferredWirelessPathProbesOpus() {
        for (wireless in listOf(false,true)) for (sound in WirelessSound.entries)
            for (bluetooth in listOf(false,true)) for (direct in listOf(false,true)) {
                val plan = WirelessCarPlaySettings(enabled = true, useWifiDirect = direct, sound = sound,
                    useCarBluetooth = bluetooth, isolateBluetoothMedia = true).audioPlan(wireless)
                var count = 0
                val withOpus = plan.prepareVoice { count++; true }
                val expected = wireless && sound == WirelessSound.ENHANCED && !bluetooth
                assertEquals(if (expected) 1 else 0, count)
                assertEquals(expected, withOpus.applyTo(base).microphoneOpus)
                assertFalse(withOpus.isolate)
                if (!expected) assertEquals(plan.applyTo(base), withOpus.applyTo(base))
            }
    }

    @Test fun api27SoftwareEncoderChangesOnlyTheWirelessInputOffers() {
        val plan = WirelessCarPlaySettings(enabled = true).audioPlan(true)
        val config = plan.prepareVoice().applyTo(base)
        assertTrue(config.microphoneOpus)
        assertEquals(plan.applyTo(base), config.copy(microphoneOpus = false))
        fun rows(c: AirPlayConfig) = (AirPlayInfoPlist.build(c)["audioFormats"] as List<*>).filterIsInstance<Map<*, *>>()
        val old = rows(plan.applyTo(base))
        val current = rows(config)
        assertEquals(old.size, current.size)
        assertEquals(listOf("default", "telephony", "speechRecognition"), current.filter {
            (((it["audioInputFormats"] as? Number)?.toInt() ?: 0) and 0x70000000) == 0x70000000
        }.map { it["audioType"] })
        for ((a,b) in old.zip(current)) assertEquals(a.filterKeys { it != "audioInputFormats" },
            b.filterKeys { it != "audioInputFormats" })
    }

    @Test fun failedProbeDoesNotAbortProjectionOrStartBluetooth() {
        val plan = WirelessCarPlaySettings(enabled = true).audioPlan(true)
        assertEquals(plan, plan.prepareVoice { throw IllegalStateException("no encoder") })
        assertEquals(plan, plan.prepareVoice { false })
        assertFalse(plan.prepareVoice { true }.applyTo(base.copy(microphone = false)).microphoneOpus)
    }
}
