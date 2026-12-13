package com.carmore.app

import android.app.Activity
import android.content.ContextWrapper
import android.net.wifi.WifiManager
import android.os.Looper
import com.shilapi.xcertplay.network.CarHotspotTethering.Result
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [R34RadioMenuTest.Denied::class])
class R39NetworkEntryTest {
    private val app = RuntimeEnvironment.getApplication()
    private val wifi = app.getSystemService(WifiManager::class.java)!!
    private val direct = WirelessCarPlaySettings(enabled = true, useWifiDirect = true)

    private fun home() = Robolectric.buildActivity(Activity::class.java).create().also {
        SettingsEntryInstaller.install(it.get())
        it.start().resume().visible().windowFocusChanged(true)
    }

    private fun settle() {
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(1, TimeUnit.SECONDS)
        repeat(60) {
            main.idle()
            if (wifi.isWifiEnabled) return
            Thread.sleep(10)
        }
    }

    @Test fun enteringHomeAndReopeningItRestoresDirectWifiWithoutLaunchingProjection() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = home()
        try {
            settle()
            assertTrue("Wi-Fi still disabled on first entry", wifi.isWifiEnabled)
            controller.windowFocusChanged(false).pause().stop()
            shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
            controller.restart().start().resume().windowFocusChanged(true)
            settle()
            assertTrue("Wi-Fi not restored on re-entry", wifi.isWifiEnabled)
            assertNull(shadowOf(controller.get()).nextStartedActivity)
            assertEquals(direct, WirelessCarPlaySettings.read(app))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun wifiAlreadyOnDoesNotMaskAConflictingHotspot() {
        val radio = object : WirelessModeSwitch.Radio {
            var ap = true
            override fun wifi() = true
            override fun hotspot() = ap
            override fun permitted() = true
            override fun directSupported() = true
            override fun stopHotspot(): Boolean { ap = false; return true }
            override fun startHotspot(cancelled: () -> Boolean): Result = error("unexpected hotspot request")
            override fun startWifi(): Boolean = error("already enabled")
        }
        assertEquals(Result.READY, WirelessModeSwitch.switch(radio, true, { false }, {}))
        assertFalse("hotspot still active", radio.ap)
    }

    @Test fun hotspotSavedWithOldDefaultOffStillRequestsPermissionAtHomeWithoutLaunchingSettings() {
        val selected = WirelessCarPlaySettings(enabled = true, autoHotspot = false)
        selected.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_ENABLED)
        val controller = home()
        try {
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            repeat(80) {
                shadowOf(Looper.getMainLooper()).idle()
                if (org.robolectric.shadows.ShadowToast.getTextOfLatestToast()?.contains("修改系统设置") != true)
                    Thread.sleep(10)
            }
            assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast()?.contains("修改系统设置") == true)
            assertTrue(wifi.isWifiEnabled)
            assertEquals(selected, WirelessCarPlaySettings.read(app))
            assertNull(shadowOf(controller.get()).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun disabledWirelessDoesNotChangeNetwork() {
        direct.copy(enabled = false).save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = home()
        try {
            settle()
            assertFalse(wifi.isWifiEnabled)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun enteringCarLifeBeforeHomeSettlesCancelsThePendingSwitch() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = home()
        controller.windowFocusChanged(false).pause().stop()
        try {
            settle()
            assertFalse(wifi.isWifiEnabled)
        } finally { controller.destroy() }
    }

    @Test fun heldProjectionIsNotDisturbedWhenHomeResumes() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val projection = Robolectric.buildActivity(Activity::class.java).setup()
        StartupRouter.returnHome(projection.get(), held = true)
        val controller = home()
        try {
            settle()
            assertFalse(wifi.isWifiEnabled)
        } finally {
            controller.pause().stop().destroy()
            StartupRouter.clearReturn(app)
            projection.pause().stop().destroy()
        }
    }

    @Test fun enteringAppleDirectlyRestoresWifiBeforeWaitingForThePhone() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        WirelessSetup.prepare(app, direct)
        assertTrue(wifi.isWifiEnabled)
    }

    @Test fun onlyAnUnfinishedDirectWifiStartWaitsForTheReadyBroadcastAfterTimeout() {
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_ENABLING)
        assertEquals(SetupIssue.WIFI_STARTING, WirelessSetup.entryIssue(app, true, Result.TIMED_OUT))
        assertEquals(SetupIssue.DIRECT_PERMISSION, WirelessSetup.entryIssue(app, true, Result.PERMISSION_REQUIRED))
        assertEquals(SetupIssue.HOTSPOT_START_FAILED, WirelessSetup.entryIssue(app, false, Result.TIMED_OUT))
        assertEquals(WifiManager.WIFI_STATE_ENABLING, wifi.wifiState)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        assertEquals(SetupIssue.DIRECT_START_FAILED, WirelessSetup.entryIssue(app, true, Result.TIMED_OUT))
    }

    @Test fun cancelledHotspotEntryCannotRunTheOldAutomaticHotspotFallback() {
        val old = direct.copy(useWifiDirect = false, autoHotspot = true)
        direct.save(app)
        // The switch checks the saved selection via applicationContext. Any later
        // Bluetooth or network setup through this context would be stale work.
        val caller = object : ContextWrapper(app) {
            override fun getSystemService(name: String): Any? = error("Unexpected service after cancellation: $name")
        }
        assertEquals(SetupIssue.SWITCH_CANCELLED, WirelessSetup.prepare(caller, old).issue)
        assertEquals(direct, WirelessCarPlaySettings.read(app))
    }

    @Test fun enteringAppleWithSavedHotspotDetectsMissingSystemPermissionBeforePairing() {
        val hotspot = WirelessCarPlaySettings(enabled = true, autoHotspot = false)
        hotspot.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_ENABLED)
        assertEquals(SetupIssue.HOTSPOT_PERMISSION, WirelessSetup.prepare(app, hotspot).issue)
        assertTrue(wifi.isWifiEnabled)
    }

    @Test fun attachedIphoneKeepsPriorityWhenHomeFirstOpens() {
        val usb = app.getSystemService(android.hardware.usb.UsbManager::class.java)!!
        val phone = android.hardware.usb.UsbDevice::class.java.constructors.single { it.parameterCount == 10 }
            .newInstance("/dev/bus/usb/001/007", 0x05ac, 0x12a8, 0, 0, 0, "Apple", "iPhone", "1.0", null)
                as android.hardware.usb.UsbDevice
        shadowOf(usb).addOrUpdateUsbDevice(phone, true)
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = home()
        try {
            settle()
            assertFalse(wifi.isWifiEnabled)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun switchingModesWhileWaitingForAnotherProcessDoesNotApplyTheStaleSelection() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val started = java.util.concurrent.CountDownLatch(1)
        val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            lateinit var pending: java.util.concurrent.Future<Result>
            WirelessModeSwitch.serialized(app, { false }) {
                pending = worker.submit<Result> {
                    WirelessModeSwitch.match(app, true, WirelessModeSwitch.Source.HOME) { started.countDown(); false }
                }
                assertTrue(started.await(3, TimeUnit.SECONDS))
                direct.copy(useWifiDirect = false).save(app)
                Result.READY
            }
            assertEquals(Result.CANCELLED, pending.get(3, TimeUnit.SECONDS))
            assertFalse(wifi.isWifiEnabled)
        } finally { worker.shutdownNow() }
    }
}
