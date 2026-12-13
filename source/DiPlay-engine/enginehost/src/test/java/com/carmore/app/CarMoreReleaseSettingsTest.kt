package com.carmore.app

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import com.shilapi.xcertplay.EnginePersistence
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 29], manifest = Config.NONE)
class CarMoreReleaseSettingsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun olderWirelessSettingsKeepTheirChoiceAndUseConservativeDefaults() {
        assertEquals(WirelessCarPlaySettings(enabled = true, useWifiDirect = true),
            WirelessCarPlaySettings.decode("1:p2p"))
        assertEquals(WirelessCarPlaySettings(enabled = true),
            WirelessCarPlaySettings.decode("1:manual"))
        assertEquals(WirelessCarPlaySettings(), WirelessCarPlaySettings.decode("incomplete"))
    }

    @Test fun manuallySavedHotspotAndPreferredPhoneSurviveReadingTheSnapshot() {
        val configured = WirelessCarPlaySettings(
            enabled = true,
            autoHotspot = true,
            manualHotspot = CarHotspotSavedCredentials("车机热点", "testpass123", ManualHotspotSecurity.WPA2),
            preferredPhone = "10:20:30:40:50:60",
            isolateBluetoothMedia = true,
        )
        configured.save(context)
        assertEquals(configured, WirelessCarPlaySettings.read(context))
    }

    @Test fun switchingWirelessOnInSettingsPersistsTheChoiceImmediately() {
        val activity = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        val control = descendants(activity.get().findViewById(android.R.id.content))
            .filterIsInstance<Switch>().single { it.contentDescription == "启用无线 CarPlay" }
        assertFalse(control.isChecked)
        control.performClick()
        assertTrue(WirelessCarPlaySettings.read(context).enabled)
        activity.pause().stop().destroy()
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
        }
    }

    @Test fun invalidManualCredentialsDoNotBecomeAnActiveConfiguration() {
        val settings = WirelessCarPlaySettings.decode(
            """{"enabled":true,"ssid":"Example","passphrase":"short","security":"WPA2","preferred_phone":"bad"}""",
        )
        assertTrue(settings.enabled)
        assertNull(settings.manualHotspot)
        assertNull(settings.preferredPhone)
    }

    @Test fun pendingPairingResetOnlyClearsAppPairingsAndConsumesTheRequest() {
        val prefs = context.getSharedPreferences("xcertplay_airplay", Context.MODE_PRIVATE)
        prefs.edit().putString("pairing_id", "receiver-id")
            .putString("pairing.phone", "17").putStringSet("pairing_ids", setOf("phone"))
            .putString("lockdown_host_id", "usb-pair").commit()
        EnginePersistence.requestPairingReset(context)
        assertTrue(EnginePersistence.pairingResetRequested(context))
        EnginePersistence.applyPendingPairingReset(context)
        assertFalse(EnginePersistence.pairingResetRequested(context))
        assertFalse(prefs.contains("pairing.phone"))
        assertFalse(prefs.contains("lockdown_host_id"))
        assertEquals("receiver-id", prefs.getString("pairing_id", null))
    }

    @Test fun displayScaleSnapshotTakesPriorityOverLegacyPreferences() {
        context.getSharedPreferences("carmore_settings", Context.MODE_PRIVATE)
            .edit().putInt("display_scale", 90).commit()
        assertEquals(90, CarPlayDisplayScale.read(context))
        CarPlayDisplayScale.save(context, 120)
        assertEquals(120, CarPlayDisplayScale.read(context))
        File(context.filesDir, "carplay-display-scale").writeText("corrupt")
        assertEquals(90, CarPlayDisplayScale.read(context))
    }

    @Test fun loggingPreservesAnExplicitOptOutAndExportsOlderEventsWithoutCredentials() {
        assertTrue(CarPlayDiagnostics.enabled(context))
        CarPlayDiagnostics.setEnabled(context, false)
        assertFalse(CarPlayDiagnostics.enabled(context))
        File(context.filesDir, "carplay-session.previous.log").writeText("100 elapsed=10 usb attached\n")
        File(context.filesDir, "carplay-session.log").writeText("200 elapsed=20 first_frame\n")
        WirelessCarPlaySettings(manualHotspot = CarHotspotSavedCredentials(
            "PrivateSSID", "testpass123", ManualHotspotSecurity.WPA2,
        )).save(context)
        val output = ByteArrayOutputStream()
        CarPlayDiagnostics.export(context, output)
        val report = output.toString("UTF-8")
        assertTrue(report.contains("elapsed_ms"))
        assertTrue(report.contains("usb attached"))
        assertTrue(report.indexOf("usb attached") < report.indexOf("first_frame"))
        assertFalse(output.toString("UTF-8").contains("testpass123"))
        assertFalse(output.toString("UTF-8").contains("PrivateSSID"))
    }
}
