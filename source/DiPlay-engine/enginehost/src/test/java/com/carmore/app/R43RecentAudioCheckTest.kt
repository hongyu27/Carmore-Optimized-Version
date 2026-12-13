package com.carmore.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R43RecentAudioCheckTest {
    private val wireless = "attempt transport=WIRELESS retry=0"
    private val route = "audio route=ENHANCED isolate=false car_bluetooth=false prefer_carplay=true build=114 mic_opus=true"
    private val stream = "music source=stream playing=true"
    private val signal = "music source=car_a2dp_signal playing=true peer="

    private fun checkRows(vararg events: String): Map<String, String> {
        val input = events.asSequence().mapIndexed { index, event -> "1000 elapsed=$index $event" }
        val report = RecentAudioCheck.summarize(input, 114)
        assertTrue(report.rows.size <= 10)
        assertFalse(report.toString().contains("private"))
        return report.rows.toMap()
    }

    @Test fun onlyKnownOfferFieldsAreSummarizedAndNeverCountAsPlayback() {
        val fields = checkRows(wireless, route, "audio_route bt_identity source=fallback",
            "audio_route info opus_default=true opus_speech=true opus_telephony=true media_102=true media_103=true",
            "audio_route main_buffered proposed=true enabled=false private=test")
        assertEquals("已提供 Opus", fields["无线语音格式"])
        assertEquals("手机提出，未启用", fields["缓冲音乐协商"])
        assertEquals("备用标识", fields["车机蓝牙标识来源"])
        assertEquals("未确认收到音乐数据", fields["CarPlay 音乐数据"])
        val unknown = checkRows(wireless, route, "audio_route bt_identity source=private",
            "audio_route info opus_default=private", "audio_route main_buffered proposed=private")
        assertFalse(unknown.values.any { "已提供" in it || "已启用" in it })
    }

    @Test fun volumeAtPlaybackStaysSeparateFromTheCurrentSystemSetting() {
        val sample = "android_music_volume=5 android_music_max=15 android_muted=false"
        val phone = "music phone_playing=true car_a2dp_sink=connected "
        assertEquals("5 / 15 格", checkRows(wireless, route, phone + sample)["播放时系统音量"])
        assertEquals("未记录", checkRows(wireless, route, phone + sample, wireless, route,
            signal + "other " + sample, phone + sample.replace("=5 ", "=private "))["播放时系统音量"])
        assertEquals("5 / 15 格 · 已静音", checkRows("attempt transport=WIRED retry=0",
            "audio route=USB build=114 mic_opus=false", stream, "music stream_volume " +
            sample.replace("false", "true"))["播放时系统音量"])
    }

    @Test fun neverFallsBackToAnOlderVersionAttemptOrRotatedFragment() {
        assertEquals("暂无本版记录", checkRows(route, stream)["状态"])
        for (last in listOf(
            "audio route=ENHANCED isolate=false", route.replace("114", "113"),
            route.substringBefore(" mic_opus="), route.replace("ENHANCED", "USB"),
            "connection stopped state=failed",
        )) {
            assertEquals("暂无本版记录", checkRows(wireless, route, stream, wireless, last)["状态"])
        }
        for (boundary in listOf("attempt transport=WIRED retry=0", "held_wireless_retry attempt=1",
            "held_wired_retry attempt=1", "begin transport=WIRELESS apple_present=false")) {
            assertEquals("暂无本版记录", checkRows(wireless, route, stream, boundary)["状态"])
        }
    }

    @Test fun aRetryStartsEmptyAndBluetoothConnectionOrGuidanceNeverCountsAsMusic() {
        val rows = checkRows(wireless, route, stream, signal + "current",
            "attempt transport=WIRELESS retry=1", "wireless_setup mode=direct result=ready", route,
            "music source=iphone playing=true", "music phone_playing=true car_a2dp_sink=connected",
            "audio setup type=100 kind=other accepted=true", "audio setup type=101 kind=default accepted=true",
            "music local_stats kind=default packets=true written=true advancing=true",
            "music source=car_a2dp_signal playing=false peer=current")
        assertEquals("无线（Wi-Fi 直连）", rows["连接方式"])
        assertEquals("曾报告播放", rows["iPhone 播放状态"])
        assertEquals("仅见连接，未确认播放", rows["原车蓝牙播放信号"])
        assertEquals("未见建立记录", rows["CarPlay 音乐通道"])
        assertEquals("未确认收到音乐数据", rows["CarPlay 音乐数据"])
        assertTrue(rows.containsKey("下一步"))
    }

    @Test fun usbFirstFrameProvesDeliveryButDoesNotInheritWirelessProgress() {
        val rows = checkRows(wireless, route, "music route_check output=advancing", signal + "other",
            "attempt transport=WIRED retry=0", "audio route=USB build=114 mic_opus=false",
            "audio setup type=100 kind=media codec=LPCM accepted=true", stream,
            "disconnect manual transport=WIRED", signal + "current")
        assertEquals("USB 有线", rows["连接方式"])
        assertEquals("已启动", rows["CarPlay 音乐通道"])
        assertEquals("收到过音乐数据，未确认播放进度", rows["CarPlay 音乐数据"])
        assertEquals("未见播放信号", rows["原车蓝牙播放信号"])
    }

    @Test fun reportsSeparateBluetoothAndCarPlayEvidenceWithoutCopyingLogText() {
        val rows = checkRows(wireless, "wireless_setup mode=hotspot ssid=private", route,
            "audio setup type=103 kind=media accepted=true", stream,
            "music local_stats kind=media packets=true written=true advancing=true",
            signal + "current", signal + "other", signal + "unknown", signal + "private",
            "music source=iphone playing=false title=private")
        assertEquals("无线（车机热点）", rows["连接方式"])
        assertEquals("车机已收到音乐，播放进度有变化", rows["CarPlay 音乐数据"])
        assertEquals("当前 iPhone、其他设备、来源不明", rows["原车蓝牙播放信号"])
    }

    @Test fun anAcceptedRequestAloneDoesNotProveDelivery() {
        val rows = checkRows(wireless, route, "audio setup type=102 kind=media codec=AAC_LC accepted=true")
        assertEquals("已接受音乐请求", rows["CarPlay 音乐通道"])
        assertEquals("未确认收到音乐数据", rows["CarPlay 音乐数据"])
    }

    @Test fun optOutAndMissingCurrentFileNeverExposeThePreviousLog() {
        val app = RuntimeEnvironment.getApplication()
        val sample = "1000 elapsed=10 $wireless\n1001 elapsed=11 $route\n1002 elapsed=12 $stream\n"
        File(app.filesDir, "carplay-session.previous.log").writeText(sample)
        CarPlayDiagnostics.setEnabled(app, true)
        assertEquals("暂无本版记录", RecentAudioCheck.read(app).rows.toMap()["状态"])
        File(app.filesDir, "carplay-session.log").writeText(sample)
        CarPlayDiagnostics.setEnabled(app, false)
        assertEquals("诊断日志已关闭", RecentAudioCheck.read(app).rows.toMap()["状态"])
    }
}
