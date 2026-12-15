package com.carmore.app

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Environment
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R43HeadUnitCheckTest {
    @Test fun onlyTheBondCountAppearsAndNoBluetoothDiscoveryIsStarted() {
        val app = RuntimeEnvironment.getApplication()
        val adapter = requireNotNull(app.getSystemService(BluetoothManager::class.java)?.adapter)
        shadowOf(adapter).setEnabled(true)
        val phone = adapter.getRemoteDevice("02:00:00:00:00:07")
        shadowOf(phone).setName("private-phone-label")
        shadowOf(adapter).setBondedDevices(mutableSetOf(phone))
        val preview = HeadUnitCheck.scan(app).toText()
        assertTrue(preview.contains("蓝牙配对数量  1 个"))
        assertFalse(preview.contains(phone.address))
        assertFalse(preview.contains("private-phone-label"))
        assertTrue(adapter.isEnabled)
        assertFalse(adapter.isDiscovering)
        shadowOf(adapter).setEnabled(false)
        assertTrue(HeadUnitCheck.scan(app).toText().contains("蓝牙配对数量  蓝牙已关闭，未统计"))
        assertFalse(adapter.isEnabled)
    }

    @Test fun mergedChecksReadSystemFlagsAndOnlyExportTheDisplayedSnapshot() {
        val app = RuntimeEnvironment.getApplication()
        val pm = shadowOf(app.packageManager)
        pm.setSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY, false)
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED_READ_ONLY)
        val first = HeadUnitCheck.scan(app)
        val firstText = first.toText()
        assertTrue(firstText.contains("【解码能力】"))
        assertTrue(firstText.contains("厂商"))
        assertTrue(firstText.contains("外部存储状态  只读"))
        assertTrue(firstText.contains("低延迟音频  系统未声明"))
        assertTrue(firstText.contains("蓝牙适配器"))
        assertTrue(firstText.contains("蓝牙配对数量"))
        assertFalse(firstText.contains("FastMixer"))
        pm.setSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY, true)
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_UNMOUNTED)
        val secondText = HeadUnitCheck.scan(app).toText()
        assertTrue(secondText.contains("低延迟音频  系统声明支持"))
        assertTrue(secondText.contains("实际延迟需试听"))
        assertTrue(secondText.contains("外部存储状态  未挂载"))
        assertEquals(firstText, first.toText())
        assertFalse(secondText.contains("FastMixer"))
    }

    @Test fun carLifeShowsOnlyTheRelevantDecoderFromTheSameInventory() {
        val app = RuntimeEnvironment.getApplication()
        val report = CarLifeCheck.scan(app)
        val screen = report.sections.single { it.title == "系统与画面" }.rows.toMap()
        assertEquals(DecoderInventory.scan().avcLabel, screen["H.264 解码"])
        assertFalse(report.toText().contains("【解码能力】"))
    }

    @Test fun checkOnlyExportsPreviewFieldsAndLeavesCarSettingsAlone() {
        val app = RuntimeEnvironment.getApplication() as Context
        val audio = requireNotNull(app.getSystemService(AudioManager::class.java))
        val settings = WirelessCarPlaySettings(enabled = true, useWifiDirect = true,
            manualHotspot = CarHotspotSavedCredentials("HiddenNetwork", "secretabc123", ManualHotspotSecurity.WPA2),
            preferredPhone = "22:11:33:44:55:66", isolateBluetoothMedia = true)
        settings.save(app)
        CarPlayDiagnostics.setEnabled(app, false)
        val log = File(app.filesDir, "carplay-session.log")
        log.writeText("private old log words")
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val snapshot = HeadUnitCheck.scan(app)
        assertTrue(snapshot.sections.size >= 7)
        assertTrue(snapshot.sections.all { it.rows.isNotEmpty() })
        val text = snapshot.toText()
        assertTrue(text.contains("API 27"))
        assertTrue(text.contains("Wi-Fi 直连"))
        assertTrue(text.contains("车机热点状态"))
        assertTrue(text.contains("已选方式所需权限"))
        assertTrue(text.contains("媒体音量"))
        assertTrue(text.contains("Opus"))
        assertTrue(text.contains("USB"))
        for (item in listOf("HiddenNetwork", "secretabc123", "22:11", "private old log words",
            "preferred_phone", "passphrase", app.filesDir.toString())) assertFalse(item, text.contains(item))
        assertFalse(CarPlayDiagnostics.enabled(app))
        assertEquals(settings, WirelessCarPlaySettings.read(app))
        assertEquals("private old log words", log.readText())
        assertEquals(before, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        settings.copy(useWifiDirect = false).save(app)
        assertEquals(text, snapshot.toText())
        assertTrue(HeadUnitCheck.scan(app).toText().contains("车机热点"))
    }

    @Test fun noDeviceIdentifiersOrExceptionsInBuildFields() {
        assertEquals("B9560", HeadUnitCheck.modelField("B9560"))
        for (raw in listOf("AA:BB:CC:DD:EE:FF", "abc\nprivate", "12345678901234567",
            "vin-LDNB242A91A000001", "10.1.1.2", "a".repeat(90), "")) {
            assertEquals("未显示", HeadUnitCheck.modelField(raw))
        }
    }

    @Test fun eachFailureIsLocalAndNeverTellsAUserToIncreaseSystemGain() {
        assertEquals("无法读取", HeadUnitCheck.read { throw SecurityException("private detail") })
        assertEquals("无法读取", HeadUnitCheck.read { null })
        assertEquals("0 / 15 格", HeadUnitCheck.volumeLabel(0,15))
        assertEquals("无法读取", HeadUnitCheck.volumeLabel(-1,15))
        assertEquals("无法读取", HeadUnitCheck.volumeLabel(17,15))
        assertEquals("无法读取", HeadUnitCheck.volumeLabel(1,0))
    }

    @Test @Config(sdk=[33]) fun newerApiNeedsNoPermissionDialogOrWirelessConfiguration() {
        val report = HeadUnitCheck.scan(RuntimeEnvironment.getApplication())
        assertTrue(report.toText().contains("API 33"))
        assertTrue(report.toText().contains("5 GHz"))
    }
}
