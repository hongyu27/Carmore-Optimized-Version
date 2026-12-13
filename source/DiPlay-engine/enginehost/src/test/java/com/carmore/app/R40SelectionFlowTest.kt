package com.carmore.app

import android.app.AlertDialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.os.Looper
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R40SelectionFlowTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun labels(v: View): List<TextView> = when (v) {
        is ViewGroup -> (0 until v.childCount).flatMap { labels(v.getChildAt(it)) }
        is TextView -> listOf(v)
        else -> emptyList()
    }

    private fun settings(run: (List<TextView>) -> Unit) {
        WirelessCarPlaySettings(enabled = true, useWifiDirect = true).save(app)
        val host = Robolectric.buildActivity(WirelessSettingsActivity::class.java).setup()
        try { run(labels(host.get().findViewById(android.R.id.content))) }
        finally { host.pause().stop().destroy() }
    }

    private fun dialog() = ShadowAlertDialog.getLatestAlertDialog()
    private fun settle() { shadowOf(Looper.getMainLooper()).idle() }
    private fun choose(index: Int) {
        assertTrue(dialog().listView.performItemClick(null, index, index.toLong()))
        settle()
    }

    @Test fun automaticLaunchNeedsAConfirmedPhoneAndGoingBackToAutoClearsIt() {
        val adapter = app.getSystemService(BluetoothManager::class.java)!!.adapter!!
        shadowOf(adapter).setEnabled(true)
        val phone = adapter.getRemoteDevice("02:00:00:00:00:01")
        shadowOf(phone).setName("测试 iPhone")
        shadowOf(phone).setBondState(BluetoothDevice.BOND_BONDED)
        shadowOf(adapter).setBondedDevices(mutableSetOf(phone))
        settings { views ->
            val launch = views.filterIsInstance<Switch>().single { it.contentDescription == "首页蓝牙自动连接" }
            launch.performClick()
            assertFalse(launch.isChecked)
            assertEquals(1, dialog().listView.count)
            choose(0)
            dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            settle()
            assertNull(WirelessCarPlaySettings.read(app).preferredPhone)
            assertFalse(launch.isChecked)
            launch.performClick()
            choose(0)
            dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            settle()
            assertTrue(launch.isChecked)
            assertTrue(views.any { it.text == "测试 iPhone" })
            assertEquals(phone.address, WirelessCarPlaySettings.read(app).preferredPhone)
            views.single { it.text == "首选 iPhone" }.performClick()
            assertEquals(1, dialog().listView.checkedItemPosition)
            choose(0)
            assertNull(WirelessCarPlaySettings.read(app).preferredPhone)
            assertFalse(WirelessCarPlaySettings.read(app).launchOnBluetooth || launch.isChecked)
        }
    }

    @Test fun isolationCannotOpenADialogAndMusicSwitchIsIndependentOfSoundMode() = settings { views ->
        val isolate = views.filterIsInstance<Switch>().single { it.contentDescription == "隔离车机蓝牙媒体" }
        val label = views.single { it.text == "隔离车机蓝牙媒体" }
        val row = isolate.parent as View
        val music = views.filterIsInstance<Switch>().single { it.contentDescription == "用原车蓝牙播放" }
        val initial = WirelessCarPlaySettings.read(app)
        fun checkPaused() {
            assertTrue(views.any { it.text == "已暂停，避免蓝牙断开后手机外放。" })
            assertFalse(row.isEnabled || label.isEnabled || isolate.isEnabled || isolate.isChecked)
            val previous = ShadowAlertDialog.getLatestAlertDialog()
            val saved = WirelessCarPlaySettings.read(app)
            row.performClick()
            label.performClick()
            isolate.performClick()
            settle()
            assertSame(previous, ShadowAlertDialog.getLatestAlertDialog())
            assertFalse(isolate.isChecked)
            assertEquals(saved, WirelessCarPlaySettings.read(app))
        }
        assertFalse(initial.isolateBluetoothMedia || music.isChecked)
        assertTrue(views.any { it.text.contains("CarPlay 增强") && it.text.contains("优先用 CarPlay") })
        checkPaused()
        music.performClick()
        assertTrue(music.isChecked)
        assertEquals(initial.copy(useCarBluetooth = true), WirelessCarPlaySettings.read(app))
        assertFalse(views.any { it.text.contains("优先用 CarPlay") })
        checkPaused()
        music.performClick()
        assertFalse(music.isChecked)
        assertEquals(initial, WirelessCarPlaySettings.read(app))
        views.single { it.text == "声音输出" }.performClick()
        assertEquals(WirelessSound.entries.size, dialog().listView.count)
        choose(WirelessSound.BLUETOOTH.ordinal)
        checkPaused()
        assertFalse(music.isChecked)
        assertEquals(initial.copy(sound = WirelessSound.BLUETOOTH), WirelessCarPlaySettings.read(app))
        views.single { it.text == "声音输出" }.performClick()
        choose(initial.sound.ordinal)
        checkPaused()
        assertEquals(initial, WirelessCarPlaySettings.read(app))
    }
}
