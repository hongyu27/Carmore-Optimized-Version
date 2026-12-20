package com.carmore.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.network.CarHotspotTethering
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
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
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [R34RadioMenuTest.Denied::class])
class R34RadioMenuTest {
    @Implements(Settings.System::class)
    class Denied {
        companion object {
            @JvmStatic @Implementation fun canWrite(context: Context) = false
        }
    }

    private val app = RuntimeEnvironment.getApplication()
    private val original = WirelessCarPlaySettings(enabled = true, manualHotspot = CarHotspotSavedCredentials(
        "test", "testpass123", ManualHotspotSecurity.WPA2))

    private fun labels(view: View): Sequence<TextView> = sequence {
        if (view is TextView) yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(labels(view.getChildAt(i)))
    }

    private fun choose(activity: Activity, index: Int) {
        val mode = labels(activity.findViewById(android.R.id.content)).single { "点击切换" in it.text }
        assertTrue(mode.isEnabled)
        mode.performClick()
        val list = ShadowAlertDialog.getLatestAlertDialog().listView
        assertTrue(list.performItemClick(null, index, index.toLong()))
    }

    private fun waitUntil(done: () -> Boolean) {
        val until = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(20)
        }
        assertTrue(done())
    }

    @Test fun openingSettingsDoesNothingAndTappingDirectSwitchesOnWifiEvenWhenAlreadySelected() {
        val wifi = app.getSystemService(WifiManager::class.java)!!
        val settings = original.copy(useWifiDirect = true)
        settings.save(app)
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            assertFalse(wifi.isWifiEnabled)
            choose(activity, 1)
            waitUntil { labels(activity.findViewById(android.R.id.content)).any { "Wi-Fi 已开启" in it.text } }
            assertTrue(wifi.isWifiEnabled)
            assertEquals(settings, WirelessCarPlaySettings.read(app))
            assertNull(shadowOf(activity).nextStartedActivityForResult)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun permissionRefusalOffersManualControlWithoutReopeningPermissionOrChangingSavedCredentials() {
        original.copy(useWifiDirect = true).save(app)
        val controller = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            choose(activity, 0)
            val shadow = shadowOf(activity)
            var intent: Intent? = null
            waitUntil {
                intent = shadow.nextStartedActivityForResult?.intent
                intent != null
            }
            assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, intent?.action)
            shadow.receiveResult(intent!!, Activity.RESULT_CANCELED, null)
            waitUntil { labels(activity.findViewById(android.R.id.content)).any { "未能打开热点" in it.text && it.isClickable } }
            assertNull(shadow.nextStartedActivityForResult)
            assertEquals(original, WirelessCarPlaySettings.read(app))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun carLifeReservationKeepsSelectionWithoutSendingDriverToSystemWifiSettings() =
        carLifeReservation(whileWaiting = false)

    @Test fun reservationDuringLockWaitDoesNotLeaveTheSettingsRowDisabled() =
        carLifeReservation(whileWaiting = true)

    private fun carLifeReservation(whileWaiting: Boolean) {
        original.save(app)
        val wifi = app.getSystemService(WifiManager::class.java)!!
        shadowOf(wifi).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        val controller = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        val activity = controller.get()
        lateinit var token: String
        try {
            WirelessModeSwitch.serialized(app, { false }) {
                if (!whileWaiting) token = requireNotNull(StartupRouter.beginAndroid(activity))
                choose(activity, 1)
                if (whileWaiting) token = requireNotNull(StartupRouter.beginAndroid(activity))
                CarHotspotTethering.Result.READY
            }
            val rows = labels(activity.findViewById(android.R.id.content))
            waitUntil { rows.any { "已取消本次网络切换" in it.text && !it.isClickable } }
            assertFalse(wifi.isWifiEnabled)
            assertEquals(original.copy(useWifiDirect = true), WirelessCarPlaySettings.read(app))
            assertNull(shadowOf(activity).nextStartedActivityForResult)
            StartupRouter.endPending(app, token)
            choose(activity, 1)
            waitUntil { rows.any { "Wi-Fi 已开启" in it.text } }
            assertTrue(wifi.isWifiEnabled)
        } finally {
            StartupRouter.endPending(app, token)
            controller.pause().stop().destroy()
        }
    }
}
