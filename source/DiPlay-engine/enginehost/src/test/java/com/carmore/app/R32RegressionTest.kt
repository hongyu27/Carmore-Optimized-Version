package com.carmore.app

import android.app.Activity
import android.view.View
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27, 29], manifest = Config.NONE)
class R32RegressionTest {
    @Test fun displayScaleChangesMillimetersWithoutLosingPixels() {
        val displays = listOf(90, 100, 110, 120).map { CarPlayDisplayScale.display(1280, 720, false, it) }
        assertTrue(displays.all { it.widthPixels == 1280 && it.heightPixels == 720 })
        assertEquals(listOf(222, 200, 182, 167), displays.map { it.widthPhysicalMm })
        assertEquals(listOf(125, 113, 102, 94), displays.map { it.heightPhysicalMm })
    }

    @Test fun lowRamCapAndOddPanelSizesStayIndependentOfScale() {
        for (scale in listOf(80, 90, 100, 120, 140)) {
            val display = CarPlayDisplayScale.display(1920, 1080, true, scale)
            assertEquals(1280, display.widthPixels)
            assertEquals(720, display.heightPixels)
            val odd = CarPlayDisplayScale.display(1025, 601, false, scale)
            assertEquals(1024, odd.widthPixels)
            assertEquals(600, odd.heightPixels)
        }
    }

    @Test fun startupGuideUsesOneMaterialAlertAndDismisses() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        assertEquals(android.R.style.Theme_Material_Light_Dialog_Alert, SettingsTheme.dialogTheme(activity.get()))
        StartupRouter.applyFirstRunGuide(activity.get())
        val alert = ShadowAlertDialog.getLatestAlertDialog()
        assertTrue(alert.isShowing)
        assertEquals("知道了", alert.getButton(android.app.AlertDialog.BUTTON_POSITIVE).text.toString())
        alert.dismiss()
        assertFalse(alert.isShowing)
        activity.pause().stop().destroy()
    }

    @Test fun projectionRestoresFullscreenAfterTheSystemRevealsItsBars() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        val window = activity.get().window
        val full = ProjectionFullscreen(window)
        full.install()
        val decor = window.decorView
        assertTrue(decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
        assertEquals(0, decor.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        decor.systemUiVisibility = 0
        activity.windowFocusChanged(true)
        full.restore()
        assertTrue(decor.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        full.dispose()
        activity.pause().stop().destroy()
    }

    @Test fun olderEventsAndDuplicatesCannotExtendWirelessWait() {
        val progress = WirelessProgress()
        assertTrue(progress.advance(WirelessStage.AUTHENTICATING))
        assertTrue(progress.advance(WirelessStage.WIFI_SENT))
        assertFalse(progress.advance(WirelessStage.WIFI_SENT))
        assertFalse(progress.advance(WirelessStage.AUTHENTICATED))
        assertTrue(progress.advance(WirelessStage.TCP))
        progress.firstFrame()
        assertFalse(progress.advance(WirelessStage.VIDEO))
        assertTrue(progress.rendered)
        assertTrue(WirelessStage.entries.all { it.timeoutMs in 1..45_000L })
        assertFalse(WirelessProgress().rendered)
    }

    @Test fun readableWrongPasswordBlocksButHiddenPasswordAllowsManualFallback() {
        val manual = CarHotspotSavedCredentials("Car", "manual123", ManualHotspotSecurity.WPA2)
        assertEquals(SetupIssue.HOTSPOT_MISMATCH, WirelessSetup.resolve(manual, manual.copy(passphrase="other123")).issue)
        assertEquals(SetupIssue.HOTSPOT_MISMATCH, WirelessSetup.resolve(manual, manual.copy(ssid="Other")).issue)
        assertEquals(manual, WirelessSetup.resolve(manual, null).credentials)
        assertEquals(manual, WirelessSetup.resolve(null, manual).credentials)
        assertNull(WirelessSetup.resolve(manual.copy(ssid="Car_5G"), manual).issue)
        assertEquals(SetupIssue.HOTSPOT_UNREADABLE, WirelessSetup.resolve(null, null).issue)
    }

    @Test fun bluetoothAutoLaunchIsOptInAndRequiresTheSelectedPhone() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(WirelessCarPlaySettings.decode("1:manual").launchOnBluetooth)
        val settings = WirelessCarPlaySettings(enabled = true, preferredPhone = "00:11:22:33:44:55",
            launchOnBluetooth = true)
        settings.save(app)
        assertEquals(settings, WirelessCarPlaySettings.read(app))
        val activity = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true)
        val receiver = CarPlayHomeBluetooth(activity.get())
        val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        val phone = adapter.getRemoteDevice("00:11:22:33:44:55")
        val other = adapter.getRemoteDevice("00:11:22:33:44:66")
        org.robolectric.Shadows.shadowOf(phone).setBondState(android.bluetooth.BluetoothDevice.BOND_BONDED)
        org.robolectric.Shadows.shadowOf(other).setBondState(android.bluetooth.BluetoothDevice.BOND_BONDED)
        fun connect(target: android.bluetooth.BluetoothDevice) {
            val event = android.content.Intent(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
                .putExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, target)
            receiver.onReceive(activity.get(), event)
        }
        val launched = org.robolectric.Shadows.shadowOf(activity.get())
        connect(other)
        assertNull(launched.nextStartedActivity)
        settings.copy(enabled = false).save(app)
        connect(phone)
        assertNull(launched.nextStartedActivity)
        settings.save(app)
        connect(phone)
        assertEquals(EngineHostActivity::class.java.name, launched.nextStartedActivity?.component?.className)
        connect(phone)
        assertNull(launched.nextStartedActivity)
        activity.pause().stop().destroy()
    }

    @Test @Config(sdk = [33], manifest = Config.NONE)
    fun passiveBluetoothNeverStartsOrPromptsAfterPermissionWithdrawal() {
        val app = RuntimeEnvironment.getApplication()
        val phone = android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice("00:11:22:33:44:55")
        org.robolectric.Shadows.shadowOf(phone).setBondState(android.bluetooth.BluetoothDevice.BOND_BONDED)
        WirelessCarPlaySettings(enabled = true, preferredPhone = phone.address, launchOnBluetooth = true).save(app)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true)
        org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)
        CarPlayHomeBluetooth(activity.get()).onReceive(activity.get(),
            android.content.Intent(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
                .putExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, phone))
        assertNull(org.robolectric.Shadows.shadowOf(activity.get()).nextStartedActivity)
        activity.pause().stop().destroy()
    }

    @Test fun reconnectWithoutBluetoothDoesNotStartTethering() {
        val app = RuntimeEnvironment.getApplication()
        val setup = WirelessSetup.prepare(app, WirelessCarPlaySettings(enabled = true, autoHotspot = true),
            entering = false)
        assertTrue(setup.issue == SetupIssue.BLUETOOTH_OFF || setup.issue == SetupIssue.NO_PHONE ||
            setup.issue == SetupIssue.BLUETOOTH_UNAVAILABLE)
    }
}
