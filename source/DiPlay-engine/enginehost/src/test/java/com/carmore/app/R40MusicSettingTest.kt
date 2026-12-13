package com.carmore.app

import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R40MusicSettingTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun upgradingNeverOptsIn() {
        for (legacy in listOf("1:p2p", "1:manual", """{"enabled":true,"sound":"STANDARD"}"""))
            assertFalse(WirelessCarPlaySettings.decode(legacy).useCarBluetooth)
    }

    @Test fun optionKeepsTheSelectedAudioModeAndDoesNotChangeWiredAudio() {
        for (sound in WirelessSound.entries) for (direct in listOf(true, false)) {
            val old = WirelessCarPlaySettings(enabled = true, sound = sound, useWifiDirect = direct,
                isolateBluetoothMedia = true)
            val next = old.copy(useCarBluetooth = true)
            next.save(app)
            assertEquals(next, WirelessCarPlaySettings.read(app))
            assertEquals(old.audioPlan(false), next.audioPlan(false))
            assertFalse(next.audioPlan(false).useCarBluetooth)
            val plan = next.audioPlan(true)
            assertTrue(plan.useCarBluetooth)
            assertFalse(plan.isolate)
            assertEquals(sound, plan.choice)
            assertFalse(old.canResumeWith(next))
            assertTrue(next.canResumeWith(WirelessCarPlaySettings.read(app)))
            assertEquals(old.audioPlan(true), next.copy(useCarBluetooth = false).audioPlan(true))
        }
    }

    private fun all(view: View): List<View> = if (view is ViewGroup)
        listOf(view) + (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else listOf(view)

    @Test fun switchPersistsWithoutActivatingOrErasingTheOldIsolationSetting() {
        val original = WirelessCarPlaySettings(enabled = true, useWifiDirect = true, sound = WirelessSound.STANDARD,
            isolateBluetoothMedia = true, preferredPhone = "02:00:00:00:00:01", launchOnBluetooth = true)
        original.save(app)
        for (enabled in listOf(false, true)) {
            val host = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
            try {
                val views = all(host.get().findViewById(android.R.id.content))
                val toggle = views.filterIsInstance<Switch>().single { it.contentDescription == "用原车蓝牙播放" }
                val isolate = views.filterIsInstance<TextView>().single { it.text.startsWith("隔离车机蓝牙媒体") }
                val dormant = views.filterIsInstance<Switch>().single { it.contentDescription == isolate.text.toString() }
                assertEquals(enabled, toggle.isChecked)
                assertFalse(isolate.isEnabled || dormant.isEnabled || dormant.isChecked)
                toggle.performClick()
                assertEquals(!enabled, toggle.isChecked)
                assertFalse(isolate.isEnabled || dormant.isEnabled || dormant.isChecked)
                assertEquals(original.copy(useCarBluetooth = !enabled), WirelessCarPlaySettings.read(app))
            } finally { host.pause().stop().destroy() }
        }
    }
}
