package com.carmore.app

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 29], manifest = Config.NONE)
class R116StartupTest {
    private val home = Robolectric.buildActivity(Activity::class.java, Intent(Intent.ACTION_MAIN))
        .setup().windowFocusChanged(true).get()
    private val prefs = home.getSharedPreferences("unified_mode", 0)

    // The fixed shell is in the final APK only. Reproduce its mode provider's contract.
    private val provider = object : ContentProvider() {
        val selections = mutableListOf<String?>()
        var deny = false
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            val old = prefs.getString("mode", "")
            val accepted = !deny && (old.isNullOrEmpty() || old == arg)
            if (method == "select") {
                selections.add(arg)
                if (accepted) prefs.edit().putString("mode", arg).putString("last_mode", arg)
                    .putString("stop_status", "running").commit()
            }
            if (method == "clear" && arg == old) prefs.edit().putString("mode", "").commit()
            return Bundle().apply {
                putString("mode", prefs.getString("mode", ""))
                putBoolean("accepted", accepted)
                putString("stop_status", prefs.getString("stop_status", "unknown"))
            }
        }
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun getType(uri: Uri): String? = null
    }

    init {
        provider.attachInfo(home, null)
        ShadowContentResolver.registerProviderInternal(home.packageName + ".mode", provider)
        home.getSharedPreferences("carmore_settings", 0).edit().putString("startup_mode", "android").commit()
    }

    @Test fun androidColdStartLetsShellBindBeforeOpeningAndSelectsOnce() {
        prefs.edit().putString("last_mode", "apple").commit()
        StartupRouter.applyIfNeeded(home)
        assertEquals(listOf("android"), provider.selections)
        assertEquals("android", prefs.getString("mode", ""))
        assertEquals(Intent.ACTION_MAIN, home.intent.action)
        assertNull(shadowOf(home).nextStartedActivity)
        StartupRouter.applyIfNeeded(home)
        assertEquals(Intent.ACTION_MAIN, home.intent.action)
        assertEquals(1, provider.selections.size)
        assertNull(shadowOf(home).nextStartedActivity)
    }

    @Test fun reselectingTheSameModeAfterForceStopReleasesTheGuardOnReturn() {
        prefs.edit().putString("mode", "android").putString("stop_status", "running").commit()
        val entry = HomeWirelessEntry(home)
        entry.install()
        try {
            StartupRouter.applyIfNeeded(home)
            assertEquals(listOf("android"), provider.selections)
            assertTrue(StartupRouter.androidOwnsConnection(home))
            prefs.edit().putString("mode", "").commit()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertFalse(StartupRouter.androidOwnsConnection(home))
            assertTrue(StartupRouter.suppressHomeRadio(home))
        } finally {
            entry.onActivityDestroyed(home)
        }
    }

    @Test fun refusalDoesNotOpenEitherPageOrFallBackToLastMode() {
        prefs.edit().putString("last_mode", "apple").commit()
        provider.deny = true
        StartupRouter.applyIfNeeded(home)
        assertNull(shadowOf(home).nextStartedActivity)
        assertEquals(StartupRouter.RETURN_HOME, home.intent.action)
        assertEquals(1, provider.selections.size)
        assertTrue(HomeWirelessEntry.projectionRunning(home))
    }

    @Test fun pendingCarLifeBlocksHotspotAndChosenPhoneBeforeItsProcessExists() {
        val phone = BluetoothAdapter.getDefaultAdapter().getRemoteDevice("00:11:22:33:44:55")
        shadowOf(phone).setBondState(BluetoothDevice.BOND_BONDED)
        val wireless = WirelessCarPlaySettings(enabled = true, preferredPhone = phone.address, launchOnBluetooth = true)
        wireless.save(home)
        StartupRouter.applyIfNeeded(home)
        assertTrue(HomeWirelessEntry.projectionRunning(home))
        assertTrue(AppleHandoff.blockUsbEntry(home, Intent(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED)))
        assertFalse(AppleHandoff.blockUsbEntry(home, Intent(home, EngineHostActivity::class.java)))
        CarPlayHomeBluetooth(home).onReceive(home,
            Intent(BluetoothDevice.ACTION_ACL_CONNECTED).putExtra(BluetoothDevice.EXTRA_DEVICE, phone))
        assertNull(shadowOf(home).nextStartedActivity)
        assertEquals(wireless, WirelessCarPlaySettings.read(home))
    }

    @Test fun staleHoldFromDeadProcessCannotOverrideFreshLaunch() {
        val now = SystemClock.elapsedRealtime()
        File(home.filesDir, "carplay-home-return").writeText("$now,hold,${System.currentTimeMillis()},-1,987654")
        StartupRouter.applyIfNeeded(home)
        assertEquals(Intent.ACTION_MAIN, home.intent.action)
        assertEquals("android", prefs.getString("mode", ""))
        assertNull(shadowOf(home).nextStartedActivity)
    }

    @Test fun switchToAppleAfterForceStopDoesNotRestartDeadAndroidService() {
        home.getSharedPreferences("carmore_settings", 0).edit().putString("startup_mode", "apple").commit()
        prefs.edit().putString("mode", "android").putString("stop_status", "running").commit()
        StartupRouter.applyIfNeeded(home)
        assertEquals("", prefs.getString("mode", ""))
        assertEquals(EngineHostActivity::class.java.name, shadowOf(home).nextStartedActivity?.component?.className)
        assertNull(shadowOf(home).nextStartedActivity)
    }

    @Test fun manualReturnDisarmsOldShellShortcutWithoutChangingStartupChoice() {
        prefs.edit().putString("last_mode", "apple").commit()
        val entry = HomeWirelessEntry(home)
        entry.install()
        try {
            assertTrue(prefs.getString("last_mode", "").isNullOrEmpty())
            prefs.edit().putString("mode", "android").putString("last_mode", "android").commit()
            prefs.edit().putString("mode", "").commit()
            assertTrue(prefs.getString("last_mode", "").isNullOrEmpty())
            assertEquals("android", home.getSharedPreferences("carmore_settings", 0).getString("startup_mode", ""))
        } finally {
            entry.onActivityDestroyed(home)
        }
    }

    @Test fun explicitReturnAndHistoryDoNotAutostart() {
        home.intent.action = StartupRouter.RETURN_HOME
        StartupRouter.applyIfNeeded(home)
        home.intent = Intent(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        StartupRouter.applyIfNeeded(home)
        assertTrue(provider.selections.isEmpty())
        assertNull(shadowOf(home).nextStartedActivity)
    }

    private val manager get() = shadowOf(home.getSystemService(ActivityManager::class.java)!!)

    private fun runtime(suffix: String, service: String) = ActivityManager.RunningServiceInfo().also {
        it.process = home.packageName + suffix
        it.service = ComponentName(home, service)
        it.uid = home.applicationInfo.uid
        it.pid = 3527
    }

    @Test fun bootReceiverProcessAloneIsNotAnActiveProjection() {
        val receiver = ActivityManager.RunningAppProcessInfo().apply {
            processName = home.packageName + ":carlife"
            uid = home.applicationInfo.uid
            importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }
        manager.setProcesses(listOf(receiver))
        switchToAppleAfterForceStopDoesNotRestartDeadAndroidService()
    }

    @Test fun activeAndroidServiceWinsOverNewApplePreference() {
        home.getSharedPreferences("carmore_settings", 0).edit().putString("startup_mode", "apple").commit()
        prefs.edit().putString("mode", "android").putString("stop_status", "running").commit()
        manager.setServices(listOf(runtime(":carlife", "com.unifiedconnect.app.AndroidRuntimeService")))
        StartupRouter.applyIfNeeded(home)
        assertEquals("android", prefs.getString("mode", ""))
        assertEquals(Intent.ACTION_MAIN, home.intent.action)
        assertNull(shadowOf(home).nextStartedActivity)
    }

    @Test fun runningCarPlayCannotBePreemptedByAndroidAutostart() {
        manager.setServices(listOf(runtime(":diplay", "com.carmore.app.EngineKeepAliveService")))
        StartupRouter.applyIfNeeded(home)
        assertTrue(provider.selections.isEmpty())
        assertNull(shadowOf(home).nextStartedActivity)
    }

    @Test fun aChoiceForNextLaunchDoesNotDisableThisHomeVisit() {
        assertFalse(HomeWirelessEntry.projectionRunning(home))
    }
}
