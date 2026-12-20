package com.carmore.app

import com.shilapi.xcertplay.network.CarHotspotTethering.Result
import org.junit.Assert.*
import org.junit.Test

class R34CarPlayTest {
    private class Radio : WirelessModeSwitch.Radio {
        var allow = true
        var direct = true
        var ap = false
        var wireless = false
        var disabling = false
        var accept = true
        var reserved = false
        var requests = mutableListOf<String>()
        override fun carLifeBusy() = reserved
        override fun wifi() = wireless
        override fun hotspot() = ap
        override fun hotspotReleased() = !ap && !disabling
        override fun permitted() = allow
        override fun directSupported() = direct
        override fun stopHotspot(): Boolean {
            requests += "stop"
            if (accept) ap = false
            return true
        }
        override fun startHotspot(cancelled: () -> Boolean): Result {
            if (ap) return Result.READY
            if (!allow) return Result.PERMISSION_REQUIRED
            requests += "start"
            ap = true
            wireless = false
            return Result.READY
        }
        override fun startWifi(): Boolean {
            requests += "wifi"
            if (accept) wireless = true
            return true
        }
    }

    private fun Radio.select(direct: Boolean) = WirelessModeSwitch.switch(this, direct, { false }, {})

    @Test fun selectionSwitchesTheRadioInBothDirectionsAndRepeatsAreSafe() {
        val radio = Radio()
        assertEquals(Result.READY, radio.select(false))
        assertEquals(Result.READY, radio.select(false))
        assertEquals(Result.READY, radio.select(true))
        assertEquals(Result.READY, radio.select(true))
        assertEquals(Result.READY, radio.select(false))
        assertEquals(listOf("start", "stop", "wifi", "start"), radio.requests)
    }

    @Test fun missingPermissionOrMissingDirectServiceDoesNotSwitchOffCurrentNetwork() {
        val radio = Radio().apply { allow = false }
        assertEquals(Result.PERMISSION_REQUIRED, radio.select(false))
        radio.ap = true
        assertEquals(Result.PERMISSION_REQUIRED, radio.select(true))
        radio.allow = true
        radio.direct = false
        assertEquals(Result.UNSUPPORTED, radio.select(true))
        assertTrue(radio.requests.isEmpty())
    }

    @Test fun cancellationAndSlowFirmwareCannotReportSuccessPrematurely() {
        val radio = Radio().apply { ap = true; accept = false }
        assertEquals(Result.TIMED_OUT, radio.select(true))
        assertEquals(listOf("stop"), radio.requests)
        radio.ap = false
        assertEquals(Result.TIMED_OUT, radio.select(true))
        assertEquals(Result.CANCELLED, WirelessModeSwitch.switch(radio, false, { true }, {}))
        assertEquals(listOf("stop", "wifi"), radio.requests)
    }

    @Test fun waitForHotspotShutdownAndAvoidTurningWifiOnTwice() {
        val radio = Radio().apply { ap = true; accept = false }
        val result = WirelessModeSwitch.switch(radio, true, { false }) {
            radio.ap = false
            radio.wireless = true
        }
        assertEquals(Result.READY, result)
        assertEquals(listOf("stop"), radio.requests)
    }

    @Test fun androidEightCanReportOffBeforeTheRadioHasActuallyBeenReleased() {
        val radio = Radio().apply { ap = true; disabling = true }
        var ticks = 0
        val result = WirelessModeSwitch.switch(radio, true, { false }) {
            if (ticks++ < 3) {
                assertEquals(listOf("stop"), radio.requests)
                assertFalse(radio.hotspot())
            } else radio.disabling = false
        }
        assertEquals(Result.READY, result)
        assertEquals(listOf("stop", "wifi"), radio.requests)
    }

    @Test fun hotspotReleaseInProgressAtEntryMustFinishBeforeWifiCanBeOpened() {
        val radio = Radio().apply { disabling = true }
        var polls = 0
        val result = WirelessModeSwitch.switch(radio, true, { false }) {
            if (radio.disabling) {
                assertTrue("Wi-Fi started before AP shutdown", radio.requests.isEmpty())
                if (++polls == 3) radio.disabling = false
            }
        }
        assertEquals(Result.READY, result)
        assertEquals(3, polls)
        assertEquals(listOf("wifi"), radio.requests)
    }

    @Test fun pendingHotspotStartMustNotBeRepeatedOnEntry() {
        val radio = Radio().apply { wireless = true; disabling = true }
        val result = WirelessModeSwitch.switch(radio, false, { false }) {
            radio.disabling = false
            radio.ap = true
            radio.wireless = false
        }
        assertEquals(Result.READY, result)
        assertTrue(radio.requests.isEmpty())
        assertTrue(radio.ap)
    }

    @Test fun changeOfMindDuringRadioHandoverCancelsBeforeWifiIsEnabled() {
        val radio = Radio().apply { disabling = true }
        var cancelled = false
        val result = WirelessModeSwitch.switch(radio, true, { cancelled }) {
            radio.disabling = false
            cancelled = true
        }
        assertEquals(Result.CANCELLED, result)
        assertTrue(radio.requests.isEmpty())
    }

    @Test fun leavingAfterStopWaitsForAndroidToFinishBeforeAnotherCallerCanEnter() {
        val radio = Radio().apply { ap = true; accept = false }
        var polls = 0
        val result = WirelessModeSwitch.switch(radio, true, { radio.requests.isNotEmpty() }) {
            if (++polls == 3) radio.ap = false
        }
        assertEquals(Result.CANCELLED, result)
        assertFalse("stop still in flight", radio.ap)
        assertEquals(listOf("stop"), radio.requests)
    }

    @Test fun carLifeSelectionDuringSettlingPreventsEitherDirectionOfRadioChange() {
        for (direct in listOf(true, false)) {
            val radio = Radio().apply { disabling = true }
            val result = WirelessModeSwitch.switch(radio, direct, { false }) {
                radio.disabling = false
                radio.ap = direct
                radio.reserved = true
            }
            assertEquals(Result.CANCELLED, result)
            assertTrue(radio.requests.isEmpty())
        }
    }

    @Test fun carLifeClaimAfterAcceptedHotspotStopBlocksTheNextWifiRequest() {
        val radio = Radio().apply { ap = true; accept = false }
        val result = WirelessModeSwitch.switch(radio, true, { false }) {
            radio.ap = false
            radio.reserved = true
        }
        assertEquals(Result.CANCELLED, result)
        assertEquals(listOf("stop"), radio.requests)
    }

    @Test fun qualityChangesPixelsAndScaleOnlyChangesPhysicalDimensions() {
        for (scale in 80..140 step 10) {
            val sizes = CarPlayQuality.entries.map { it.display(1024, 552, false, scale) { _, _ -> true } }
            assertEquals(listOf(1280, 960, 1024, 1280, 1920), sizes.map { it.widthPixels })
            assertEquals(listOf(690, 516, 552, 690, 1034), sizes.map { it.heightPixels })
            assertEquals(1, sizes.map { it.widthPhysicalMm to it.heightPhysicalMm }.distinct().size)
            assertEquals(30, sizes.map { it.fps }.distinct().single())
        }
    }

    @Test fun conservativeFallbackAlsoCoversOddPanelsAndLimitedDecoders() {
        fun width(quality: CarPlayQuality, lowRam: Boolean, limit: Int) =
            quality.display(1025, 553, lowRam, 100) { w, _ -> w <= limit }.widthPixels
        assertEquals(1024, width(CarPlayQuality.AUTO, false, 0))
        assertEquals(1024, width(CarPlayQuality.AUTO, true, 2000))
        assertEquals(1280, width(CarPlayQuality.FULL_HD, false, 1280))
        assertEquals(1024, width(CarPlayQuality.FULL_HD, false, 0))
        assertEquals(1280, width(CarPlayQuality.FULL_HD, true, 2000))
        assertEquals(1920, CarPlayQuality.AUTO.display(1920, 1080, false, 100) { _, _ -> false }.widthPixels)
        assertEquals(1280, CarPlayQuality.NATIVE.display(1920, 1080, true, 100).widthPixels)
    }

    @Test fun musicTimelineSeparatesSilentPhoneStatusFromStreamAndSessionReset() {
        val events = mutableListOf<String>()
        val d = PlaybackDiagnostics(events::add)
        d.changed(true, true, 0)
        d.changed(true, true, 350)
        d.changed(true, false, 800)
        assertEquals("music source=iphone playing=false duration_ms=800 carplay_stream_seen=false", events.last())
        d.changed(false, true, 900)
        d.changed(true, true, 1000)
        d.changed(false, false, 1300)
        d.changed(true, false, 1500, sessionEnded = true)
        assertTrue(events.last().endsWith("duration_ms=500 carplay_stream_seen=true reason=session_closed"))
        d.changed(true, true, 2000)
        d.changed(true, false, 3600)
        assertTrue(events.last().endsWith("duration_ms=1600 carplay_stream_seen=false"))
    }

    @Test fun changingOnlyEffectiveConnectionSettingsInvalidatesBackgroundResume() {
        val direct = WirelessCarPlaySettings(enabled = true, useWifiDirect = true)
        val creds = com.shilapi.xcertplay.network.CarHotspotSavedCredentials("car", "password",
            com.shilapi.xcertplay.orchestration.ManualHotspotSecurity.WPA2)
        val hotspot = direct.copy(useWifiDirect = false, manualHotspot = creds)
        assertTrue(direct.canResumeWith(direct.copy(launchOnBluetooth = true, autoHotspot = true, manualHotspot = creds)))
        assertTrue(hotspot.canResumeWith(hotspot.copy(manualHotspot = creds.copy())))
        assertFalse(hotspot.copy(autoHotspot = true).canResumeWith(hotspot))
        assertFalse(direct.canResumeWith(hotspot))
        assertFalse(hotspot.canResumeWith(direct))
        assertFalse(hotspot.canResumeWith(hotspot.copy(manualHotspot = creds.copy(ssid = "other"))))
        assertFalse(direct.canResumeWith(direct.copy(enabled = false)))
        assertFalse(direct.canResumeWith(direct.copy(preferredPhone = "00:11:22:33:44:55")))
        assertTrue(direct.canResumeWith(direct.copy(isolateBluetoothMedia = true)))
        assertTrue(hotspot.copy(isolateBluetoothMedia = true).canResumeWith(hotspot))
        assertFalse(direct.canResumeWith(direct.copy(sound = WirelessSound.STANDARD)))
        val bt = direct.copy(sound = WirelessSound.BLUETOOTH)
        assertFalse(direct.canResumeWith(bt))
        assertTrue(bt.canResumeWith(bt.copy(isolateBluetoothMedia = true)))
    }

    @Test fun diagnosticsKeepPlaybackAndStreamIndependentAndNeverCopyRawText() {
        val events = mutableListOf<String>()
        val d = PlaybackDiagnostics(events::add)
        d.changed(true, true, 100)
        d.changed(false, true, 140)
        d.changed(true, false, 320)
        d.changed(false, false, 400)
        d.audio("Audio: focus requested channel=MEDIA gain=1 granted=1 activeTracks=0 private")
        d.audio("Audio: ready audioType=media codec=private")
        d.audio("Audio: renderer failed api=27 private")
        d.audio("unrecognized private")
        d.video("output format requested=1280x690 coded=1280x704 crop=0,0,1279,689 private")
        assertEquals(8, events.size)
        assertEquals("music source=iphone playing=false duration_ms=220 carplay_stream_seen=true", events[2])
        assertEquals("music source=stream playing=false duration_ms=260", events[3])
        assertTrue(events.none { it.contains("private") })
    }
}
