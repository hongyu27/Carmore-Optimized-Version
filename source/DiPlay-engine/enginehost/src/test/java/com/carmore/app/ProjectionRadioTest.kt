package com.carmore.app

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.net.wifi.WifiManager
import com.shilapi.xcertplay.network.CarHotspotTethering.Result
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
class ProjectionRadioTest {
    private val app = RuntimeEnvironment.getApplication()
    private val wifi = app.getSystemService(WifiManager::class.java)!!
    private val activity = shadowOf(app.getSystemService(ActivityManager::class.java)!!)
    private val direct = WirelessCarPlaySettings(enabled = true, useWifiDirect = true)
    private val runtime = ActivityManager.RunningServiceInfo().apply {
        uid = app.applicationInfo.uid
        pid = 312
        process = app.packageName + ":carlife"
        service = ComponentName(app.packageName, "com.unifiedconnect.app.AndroidRuntimeService")
    }

    private fun switch(source: WirelessModeSwitch.Source, useDirect: Boolean = true) =
        WirelessModeSwitch.match(app, useDirect, source) { false }

    @Test fun carLifeServiceWithoutHomePrefsStillProtectsTheNetwork() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        activity.setServices(listOf(runtime))
        assertTrue(StartupRouter.androidOwnsConnection(app))
        for (source in WirelessModeSwitch.Source.values()) {
            assertEquals(source.name, Result.CANCELLED, switch(source))
            assertFalse(wifi.isWifiEnabled)
        }
        activity.setServices(emptyList())
        assertEquals(Result.READY, switch(WirelessModeSwitch.Source.PROJECTION))
        assertTrue(wifi.isWifiEnabled)
    }

    @Test fun pendingAndroidEntryDefersSettingsUntilAUserTriesAgain() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val token = requireNotNull(StartupRouter.beginAndroid(controller.get()))
            assertEquals(Result.CANCELLED, switch(WirelessModeSwitch.Source.SETTINGS))
            assertEquals(SetupIssue.SWITCH_CANCELLED, WirelessSetup.prepare(app, direct).issue)
            assertEquals(SetupIssue.SWITCH_CANCELLED, WirelessSetup.prepare(app, direct, entering = false).issue)
            assertFalse(wifi.isWifiEnabled)
            assertEquals(direct, WirelessCarPlaySettings.read(app))
            StartupRouter.endPending(app, token)
            assertEquals(Result.READY, switch(WirelessModeSwitch.Source.SETTINGS))
            assertTrue(wifi.isWifiEnabled)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun aRestartingServiceOrAnotherProcessDoesNotBlockManualSelection() {
        direct.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        runtime.restarting = 1
        activity.setServices(listOf(runtime))
        assertEquals(Result.READY, switch(WirelessModeSwitch.Source.SETTINGS))
        assertTrue(wifi.isWifiEnabled)
        runtime.restarting = 0
        runtime.process = app.packageName + ":other"
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        assertEquals(Result.READY, switch(WirelessModeSwitch.Source.PROJECTION))
        assertTrue(wifi.isWifiEnabled)
    }

    @Test fun noHotspotStartAfterCarLifeTakesOver() {
        direct.copy(useWifiDirect = false).save(app)
        activity.setServices(listOf(runtime))
        assertEquals(Result.CANCELLED, switch(WirelessModeSwitch.Source.PROJECTION, useDirect = false))
        assertEquals(Result.CANCELLED, switch(WirelessModeSwitch.Source.SETTINGS, useDirect = false))
        activity.setServices(emptyList())
        assertEquals(Result.PERMISSION_REQUIRED, switch(WirelessModeSwitch.Source.SETTINGS, useDirect = false))
    }
}
