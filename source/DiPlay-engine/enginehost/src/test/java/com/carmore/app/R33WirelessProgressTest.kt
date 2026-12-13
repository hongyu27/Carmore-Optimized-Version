package com.carmore.app

import android.net.wifi.WifiManager
import com.shilapi.xcertplay.airplay.WirelessNetworkEvent
import org.junit.Assert.*
import org.junit.Test

class R33WirelessProgressTest {
    @Test fun probeOldSessionAndDuplicateCallbacksCannotStopTheCurrentProjection() {
        val tracker = WirelessSessions<Any>()
        val a = Any()
        val b = Any()
        val probe = Any()
        assertFalse(tracker.lost(probe, null))
        assertFalse(tracker.activate(probe, null))
        assertFalse(tracker.ownsFrame(a, a)) // decoder reported before activation
        assertTrue(tracker.activate(a, a))
        assertTrue(tracker.ownsFrame(a, a)) // replay of the latched first frame
        assertFalse(tracker.activate(a, a))
        assertFalse(tracker.lost(probe, a))
        assertTrue(tracker.ownsFrame(a, a))
        assertFalse(tracker.lost(a, b)) // new listener callback still queued
        assertTrue(tracker.activate(b, b))
        assertFalse(tracker.activate(a, b))
        assertFalse(tracker.ownsFrame(a, b))
        assertTrue(tracker.ownsFrame(b, b))
        assertFalse(tracker.lost(a, null))
        assertFalse(tracker.ownsFrame(b, null))
        assertTrue(tracker.lost(b, null))
    }

    @Test fun directWifiWaitsForEnablingAndAcceptsTheLastPoll() {
        for (delay in listOf(0L, 200L, 3_000L)) {
            var waited = 0L
            val issue = WirelessSetup.awaitDirectWifi({
                if (waited < delay) WifiManager.WIFI_STATE_ENABLING else WifiManager.WIFI_STATE_ENABLED
            }, { waited += it })
            assertNull(issue)
            assertEquals(delay, waited)
        }
    }

    @Test fun directWifiDoesNotWaitForUnavailableDisabledOrUnknownRadio() {
        for ((state, expected) in listOf(
            null to SetupIssue.WIFI_UNAVAILABLE,
            WifiManager.WIFI_STATE_DISABLED to SetupIssue.WIFI_OFF,
            WifiManager.WIFI_STATE_DISABLING to SetupIssue.WIFI_STOPPING,
            WifiManager.WIFI_STATE_UNKNOWN to SetupIssue.WIFI_UNKNOWN,
        )) {
            assertEquals(expected, WirelessSetup.awaitDirectWifi({ state }) { fail("Unexpected delay") })
        }
    }

    @Test fun directWifiTimesOutOrStopsWaitingWhenSwitchIsReversed() {
        var waited = 0L
        assertEquals(SetupIssue.WIFI_STARTING, WirelessSetup.awaitDirectWifi(
            { WifiManager.WIFI_STATE_ENABLING }, { waited += it }))
        assertEquals(3_000L, waited)
        waited = 0L
        assertEquals(SetupIssue.WIFI_STOPPING, WirelessSetup.awaitDirectWifi({
            if (waited == 0L) WifiManager.WIFI_STATE_ENABLING else WifiManager.WIFI_STATE_DISABLING
        }, { waited += it }))
        assertEquals(100L, waited)
    }

    @Test(expected = InterruptedException::class)
    fun directWifiPropagatesStartupCancellation() {
        WirelessSetup.awaitDirectWifi({ WifiManager.WIFI_STATE_ENABLING }) { throw InterruptedException() }
    }

    @Test fun noResponseGivesAnActionWithoutPretendingToKnowWhy() {
        val progress = WirelessProgress()
        progress.advance(WirelessStage.WIFI_SENT)
        progress.observe(WirelessNetworkEvent.LISTENING_DUAL)
        assertFalse(progress.reachedControl)
        assertFalse(progress.status(false)!!.contains("自动加入"))
        progress.revealJoinTip()
        assertTrue(progress.status(false)!!.contains("自动加入"))
        assertFalse(progress.status(true)!!.contains("热点"))
        progress.advance(WirelessStage.START_SENT)
        assertTrue(progress.timeout(WirelessStage.START_SENT, false).contains("自动加入"))
        assertFalse(progress.timeout(WirelessStage.START_SENT, false).contains("密码"))
    }

    @Test fun discoveryAndReplyNeverFakeTheStartOfProjectionOrRestartTimers() {
        val progress = WirelessProgress()
        progress.observe(WirelessNetworkEvent.CONTROL_FOUND)
        progress.advance(WirelessStage.WIFI_SENT)
        assertFalse(progress.reachedControl)
        assertTrue(progress.status(false)!!.contains("发现"))
        progress.advance(WirelessStage.START_SENT)
        assertTrue(progress.observe(WirelessNetworkEvent.CONTROL_REACHED))
        assertFalse(progress.observe(WirelessNetworkEvent.CONTROL_REACHED))
        assertTrue(progress.reachedControl)
        progress.observe(WirelessNetworkEvent.CONTROL_ACCEPTED)
        progress.observe(WirelessNetworkEvent.CONTROL_NO_REPLY)
        assertEquals(WirelessStage.START_SENT, progress.stage)
        assertTrue(progress.status(false)!!.contains("已回应"))
        assertFalse(progress.timeout(WirelessStage.START_SENT, false).contains("热点"))
        assertFalse(progress.rendered)
        progress.advance(WirelessStage.TCP)
        progress.revealJoinTip()
        assertEquals(WirelessStage.TCP.text, progress.status(false))
        progress.firstFrame()
        assertFalse(progress.observe(WirelessNetworkEvent.CONTROL_REFUSED))
    }

    @Test fun manualHotspotRetriesOnceOnlyIfBluetoothEndedDuringSwitch() {
        val progress = WirelessProgress()
        progress.advance(WirelessStage.WIFI_SENT)
        assertTrue(progress.stopManualRetry(WirelessStage.WIFI_SENT, 0))
        progress.observe(WirelessNetworkEvent.WIFI_WAIT_CONTINUES)
        assertFalse(progress.stopManualRetry(WirelessStage.WIFI_SENT, 0))
        assertTrue(progress.stopManualRetry(WirelessStage.START_SENT, 1))
        assertFalse(progress.stopManualRetry(WirelessStage.VIDEO, 1))
    }

    @Test fun rejectionIsDistinctFromAHotspotFailure() {
        val progress = WirelessProgress()
        progress.advance(WirelessStage.START_SENT)
        progress.observe(WirelessNetworkEvent.CONTROL_REFUSED)
        assertTrue(progress.timeout(WirelessStage.START_SENT, false).contains("未接受"))
        assertTrue(progress.timeout(WirelessStage.START_SENT, true).contains("未接受"))
        assertEquals(WirelessStage.VIDEO.timeoutText, progress.timeout(WirelessStage.VIDEO, false))
    }
}
