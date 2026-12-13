package com.carmore.app

import android.content.Context
import android.media.AudioManager
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R43HeadUnitCheckTest {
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
