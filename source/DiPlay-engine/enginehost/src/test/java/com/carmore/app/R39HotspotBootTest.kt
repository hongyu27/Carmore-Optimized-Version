package com.carmore.app

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Looper
import android.provider.Settings
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWifiManager
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [R39HotspotBootTest.Ap::class, R39HotspotBootTest.Allowed::class])
class R39HotspotBootTest {
    @Implements(Settings.System::class)
    class Allowed {
        companion object {
            @JvmStatic @Implementation fun canWrite(context: Context) = true
        }
    }

    @Implements(WifiManager::class)
    class Ap : ShadowWifiManager() {
        @Volatile var state = 11
        @Implementation fun getWifiApState() = state
    }

    private val app = RuntimeEnvironment.getApplication()

    @Test fun carRestartsWithOnlyWifiOnAndSavedHotspotIsRestoredOnce() {
        val wifi = app.getSystemService(WifiManager::class.java)!!
        val hardware = shadowOf(wifi) as Ap
        hardware.setWifiState(WifiManager.WIFI_STATE_ENABLED)
        val service = app.getSystemService(ConnectivityManager::class.java)!!
        val binder = Class.forName("android.net.IConnectivityManager")
        val starts = AtomicInteger()
        // Only replace Android's tethering endpoint. Exercise the home lifecycle,
        // persisted legacy selection, permissions, platform request and readback.
        val platform = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { _, method, args ->
            if (method.name == "startTethering" && args[0] == 0) {
                starts.incrementAndGet()
                hardware.setWifiState(WifiManager.WIFI_STATE_DISABLED)
                hardware.state = 13
            }
            null
        }
        ReflectionHelpers.setField(service, "mService", platform)
        val selection = WirelessCarPlaySettings(enabled = true, useWifiDirect = false, autoHotspot = false)
        selection.save(app)
        assertTrue(wifi.isWifiEnabled)
        val controller = Robolectric.buildActivity(Activity::class.java).create()
        SettingsEntryInstaller.install(controller.get())
        controller.start().resume().visible().windowFocusChanged(true)
        try {
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            repeat(150) { if (hardware.state != 13) Thread.sleep(10) }
            assertEquals(13, hardware.state)
            assertFalse(wifi.isWifiEnabled)
            assertEquals(selection, WirelessCarPlaySettings.read(app))
            WirelessSetup.prepare(app, selection)
            assertEquals(1, starts.get())
            assertNull(shadowOf(controller.get()).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun oldHoldFromAnEarlierBootDoesNotBlockEntryEvenWhenUptimeIsSimilar() {
        val projection = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 20)
            StartupRouter.returnHome(projection.get(), true)
            assertTrue(StartupRouter.blockAutomaticEntry(app))
            Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 21)
            assertFalse(StartupRouter.blockAutomaticEntry(app))
        } finally {
            StartupRouter.clearReturn(app)
            projection.pause().stop().destroy()
        }
    }
}
