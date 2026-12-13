package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.Switch
import org.robolectric.shadows.ShadowAlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R33BluetoothTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true)
    private val home = activity.get()
    private val receiver = CarPlayHomeBluetooth(home)
    private val phone = BluetoothAdapter.getDefaultAdapter().getRemoteDevice("00:11:22:33:44:55")
    private val launches = shadowOf(home)

    init {
        shadowOf(phone).setBondState(BluetoothDevice.BOND_BONDED)
        WirelessCarPlaySettings(enabled = true, preferredPhone = phone.address, launchOnBluetooth = true).save(home)
    }

    private fun send(action: String, state: Int = BluetoothProfile.STATE_CONNECTED) {
        val event = Intent(action).putExtra(BluetoothDevice.EXTRA_DEVICE, phone)
        if (action == BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED) {
            event.putExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, state)
        } else {
            event.putExtra(BluetoothProfile.EXTRA_STATE, state)
        }
        receiver.onReceive(home, event)
    }

    @Test fun adapterConnectAloneStartsOnceEvenIfAclArrivesLate() {
        send(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_CONNECTING)
        assertNull(launches.nextStartedActivity)
        send(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
        assertEquals(EngineHostActivity::class.java.name, launches.nextStartedActivity?.component?.className)
        send(BluetoothDevice.ACTION_ACL_CONNECTED)
        assertNull(launches.nextStartedActivity)
    }

    @Test fun carHandsFreeCanArriveWithoutAclButCannotLaunchInBackground() {
        val action = "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED"
        activity.windowFocusChanged(false)
        send(action)
        assertNull(launches.nextStartedActivity)
        activity.windowFocusChanged(true)
        send(action, BluetoothProfile.STATE_DISCONNECTING)
        assertNull(launches.nextStartedActivity)
        send(action)
        assertEquals(EngineHostActivity::class.java.name, launches.nextStartedActivity?.component?.className)
        send("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED")
        assertNull(launches.nextStartedActivity)
    }

    @Test fun explicitBluetoothSoundIgnoresDormantIsolationSetting() {
        WirelessCarPlaySettings.read(home).copy(isolateBluetoothMedia = true, sound = WirelessSound.BLUETOOTH).save(home)
        send("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED")
        assertEquals(EngineHostActivity::class.java.name, launches.nextStartedActivity?.component?.className)
    }

    @Test fun oldIsolationFlagAllowsOneNormalLaunchFromMediaConnection() {
        WirelessCarPlaySettings.read(home).copy(isolateBluetoothMedia = true).save(home)
        send("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED")
        assertEquals(EngineHostActivity::class.java.name, launches.nextStartedActivity?.component?.className)
        send(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
        assertNull(launches.nextStartedActivity)
    }

    @Test fun choosingAnAutoLaunchPhoneRequiresConfirmationAndPersistsBothChoices() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        shadowOf(adapter).setEnabled(true)
        shadowOf(phone).setName("iPhone")
        shadowOf(adapter).setBondedDevices(mutableSetOf(phone))
        val initial = WirelessCarPlaySettings(enabled = true, useWifiDirect = true)
        initial.save(home)
        val settings = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        val matches = arrayListOf<View>()
        settings.get().findViewById<View>(android.R.id.content).findViewsWithText(
            matches, "首页蓝牙自动连接", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        val launch = matches.filterIsInstance<Switch>().single()
        fun select() {
            launch.performClick()
            val list = ShadowAlertDialog.getLatestAlertDialog().listView
            assertEquals(1, list.count)
            list.performItemClick(null, 0, 0)
        }
        select()
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(initial, WirelessCarPlaySettings.read(home))
        select()
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(initial.copy(preferredPhone = phone.address, launchOnBluetooth = true),
            WirelessCarPlaySettings.read(home))
        settings.pause().stop().destroy()
    }

    @Test fun explicitLinkLossAllowsQuickRealReconnect() {
        send(BluetoothDevice.ACTION_ACL_CONNECTED)
        assertEquals(EngineHostActivity::class.java.name, launches.nextStartedActivity?.component?.className)
        send(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        send(BluetoothDevice.ACTION_ACL_CONNECTED)
        assertEquals(EngineHostActivity::class.java.name, launches.nextStartedActivity?.component?.className)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27, 29], manifest = Config.NONE)
class R37HomeTest {
    private fun home(action: String = Intent.ACTION_MAIN): Activity =
        Robolectric.buildActivity(Activity::class.java, Intent(action)).setup().windowFocusChanged(true).get()
    private fun choose(activity: Activity, value: String) {
        activity.getSharedPreferences("carmore_settings", 0).edit().putString("startup_mode", value).apply()
    }

    @Test fun startupHasOneOwnerAndNeverOverridesExplicitShellNavigation() {
        for ((mode, target) in listOf("home" to null, "apple" to EngineHostActivity::class.java.name,
            "android" to "com.baidu.carlifevehicle.CarlifeActivity", "unknown" to null)) {
            val a = home()
            choose(a, mode)
            StartupRouter.applyIfNeeded(a)
            assertEquals(target, shadowOf(a).nextStartedActivity?.component?.className)
            assertEquals(StartupRouter.RETURN_HOME, a.intent.action)
            // The shell restores MAIN after handling the initial intent.
            a.intent.action = Intent.ACTION_MAIN
            StartupRouter.applyIfNeeded(a)
            assertNull(shadowOf(a).nextStartedActivity)
            val back = home(StartupRouter.RETURN_HOME)
            StartupRouter.applyIfNeeded(back)
            assertNull(shadowOf(back).nextStartedActivity)
        }
        val restart = home("com.unifiedconnect.RESTART_MODE")
        choose(restart, "apple")
        StartupRouter.applyIfNeeded(restart)
        assertEquals("com.unifiedconnect.RESTART_MODE", restart.intent.action)
        assertNull(shadowOf(restart).nextStartedActivity)
        val history = home()
        history.intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        StartupRouter.applyIfNeeded(history)
        assertNull(shadowOf(history).nextStartedActivity)
    }

    @Test fun backgroundReturnsToHomeAndSuppressesStartupAndBluetoothUntilResume() {
        val engine = home()
        choose(engine, "apple")
        StartupRouter.returnHome(engine, true)
        val exit = shadowOf(engine).nextStartedActivity
        assertEquals(StartupRouter.RETURN_HOME, exit.action)
        assertEquals("com.unifiedconnect.app.UnifiedMainActivity", exit.component?.className)
        org.junit.Assert.assertTrue(engine.isFinishing)
        val a = home()
        StartupRouter.applyIfNeeded(a)
        assertNull(shadowOf(a).nextStartedActivity)
        val phone = BluetoothAdapter.getDefaultAdapter().getRemoteDevice("00:11:22:33:44:55")
        shadowOf(phone).setBondState(BluetoothDevice.BOND_BONDED)
        WirelessCarPlaySettings(enabled = true, preferredPhone = phone.address, launchOnBluetooth = true).save(a)
        val receiver = CarPlayHomeBluetooth(a)
        val event = Intent(BluetoothDevice.ACTION_ACL_CONNECTED).putExtra(BluetoothDevice.EXTRA_DEVICE, phone)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(40))
        receiver.onReceive(a, event)
        assertNull(shadowOf(a).nextStartedActivity)
        StartupRouter.clearReturn(a)
        receiver.onReceive(a, event)
        assertEquals(EngineHostActivity::class.java.name, shadowOf(a).nextStartedActivity?.component?.className)
    }

    @Test fun disconnectBlocksImmediateReopenButDoesNotChangeStartupPreference() {
        val engine = home()
        choose(engine, "apple")
        StartupRouter.returnHome(engine, false)
        shadowOf(engine).nextStartedActivity
        val back = home()
        StartupRouter.applyIfNeeded(back)
        assertNull(shadowOf(back).nextStartedActivity)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(11))
        val fresh = home()
        StartupRouter.applyIfNeeded(fresh)
        assertEquals(EngineHostActivity::class.java.name, shadowOf(fresh).nextStartedActivity?.component?.className)
    }
}
