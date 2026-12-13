package com.carmore.app

import android.content.Context
import java.io.File

private fun String.field(name: String) = substringAfter(" $name=", "").substringBefore(' ')

/** Read on the report worker. No exported log text, device identifiers or playback controls. */
internal object RecentAudioCheck {
    private const val TITLE = "最近一次 CarPlay 音乐检查"

    @Suppress("DEPRECATION")
    fun read(context: Context): HeadUnitSection {
        if (!CarPlayDiagnostics.enabled(context)) return unavailable("诊断日志已关闭")
        return runCatching {
            val build = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
            File(context.filesDir, "carplay-session.log").useLines { summarize(it, build) }
        }.getOrElse { unavailable() }
    }

    private fun unavailable(status: String = "暂无本版记录") = HeadUnitSection(TITLE, listOf(
        "状态" to status,
        "下一步" to "开启诊断后，停车重连 CarPlay，播放音乐 15 秒再查看。",
    ))

    internal fun summarize(lines: Sequence<String>, build: Int): HeadUnitSection {
        var transport = ""
        var network = ""
        var current: Evidence? = null
        var ended = false
        for (line in lines) {
            val event = line.substringAfter(" elapsed=", "").substringAfter(' ', "")
            when {
                event.startsWith("attempt transport=") || event.startsWith("begin transport=") ||
                    event.startsWith("held_wireless_retry ") || event.startsWith("held_wired_retry ") -> {
                    // Never reuse a previous attempt if initialization failed or the file rotated.
                    transport = if (event.startsWith("attempt ")) event.field("transport") else ""
                    network = ""
                    current = null
                    ended = false
                }
                event.startsWith("wireless_setup ") -> network = event.field("mode")
                event.startsWith("audio route=") -> {
                    val route = event.field("route")
                    val connection = when {
                        transport == "WIRED" && route == "USB" -> "USB 有线"
                        transport == "WIRELESS" && route in setOf("ENHANCED", "STANDARD", "BLUETOOTH") ->
                            when (network) {
                                "direct" -> "无线（Wi-Fi 直连）"
                                "hotspot" -> "无线（车机热点）"
                                else -> "无线"
                            }
                        else -> null
                    }
                    val marked = build > 0 && event.field("build") == build.toString() &&
                        event.field("mic_opus").toBooleanStrictOrNull() != null
                    current = if (!ended && connection != null && marked)
                        Evidence(connection, route == "BLUETOOTH" || event.field("car_bluetooth") == "true")
                    else null
                    transport = "" // Require a fresh attempt marker before accepting another route.
                }
                event.startsWith("disconnect manual ") || event.startsWith("session ended ") ||
                    event.startsWith("connection stopped ") || event == "keep_alive stopped" -> ended = true
                !ended -> current?.accept(event)
            }
        }
        return current?.section() ?: unavailable()
    }

    private class Evidence(private val connection: String, private val bluetoothSelected: Boolean) {
        private var phonePlayed = false
        private var accepted = false
        private var declined = false
        private var started = false
        private var received = false
        private var advancing = false
        private var linked = false
        private var playbackVolume = "未记录"
        private var voice: String? = null
        private var buffer: String? = null
        private var localId: String? = null
        private val signals = linkedSetOf<String>()

        fun accept(event: String) {
            if (event.startsWith("music phone_playing=true ") ||
                event.startsWith("music stream_volume ") ||
                event.startsWith("music source=car_a2dp_signal playing=true peer=current ")) {
                val value = event.field("android_music_volume").toIntOrNull()
                val maximum = event.field("android_music_max").toIntOrNull()
                if (value != null && maximum != null && maximum in 1..10000 && value in 0..maximum) {
                    playbackVolume = HeadUnitCheck.volumeLabel(value, maximum) +
                        if (event.field("android_muted") == "true") " · 已静音" else ""
                }
            }
            when {
                event.startsWith("audio_route info ") -> {
                    val inputs = listOf("opus_default", "opus_speech", "opus_telephony")
                        .map { event.field(it).toBooleanStrictOrNull() }
                    voice = when {
                        inputs.all { it == true } -> "已提供 Opus"
                        inputs.all { it == false } -> "未提供 Opus"
                        else -> "未确认"
                    }
                }
                event.startsWith("audio_route main_buffered ") -> {
                    val proposed = event.field("proposed").toBooleanStrictOrNull()
                    val enabled = event.field("enabled").toBooleanStrictOrNull()
                    buffer = when {
                        proposed == true && enabled == true -> "已启用，仍需核对收包"
                        proposed == true && enabled == false -> "手机提出，未启用"
                        proposed == false && enabled == false -> "手机未提出"
                        else -> "未确认"
                    }
                }
                event.startsWith("audio_route bt_identity ") -> localId = when (event.field("source")) {
                    "adapter" -> "系统蓝牙"
                    "settings" -> "系统设置"
                    "fallback" -> "备用标识"
                    "placeholder" -> "系统占位值"
                    else -> "未确认"
                }
                event.startsWith("music source=iphone ") && event.field("playing") == "true" -> phonePlayed = true
                event.startsWith("music source=stream ") && event.field("playing") == "true" -> {
                    // Both real-time and buffered renderers start on their first delivered media frame.
                    started = true
                    received = true
                }
                event.startsWith("audio setup ") && event.field("kind") == "media" &&
                    event.field("type") in setOf("100", "102", "103") -> when (event.field("accepted")) {
                    "true" -> accepted = true
                    "false" -> declined = true
                }
                event.startsWith("music local_stats ") && event.field("kind") == "media" -> {
                    val written = event.field("written") == "true"
                    if (written || event.field("packets") == "true") received = true
                    if (written && event.field("advancing") == "true") advancing = true
                }
                event.startsWith("music route_check ") -> when (event.field("output")) {
                    "advancing" -> advancing = true
                    "received" -> received = true
                }
                event.startsWith("music phone_playing=") && event.field("car_a2dp_sink") == "connected" ->
                    linked = true
                event.startsWith("music source=car_a2dp_signal ") && event.field("playing") == "true" ->
                    signals += when (event.field("peer")) {
                        "current" -> "当前 iPhone"
                        "other" -> "其他设备"
                        else -> "来源不明"
                    }
            }
        }

        fun section() = HeadUnitSection(RecentAudioCheck.TITLE, listOfNotNull(
            "连接方式" to connection,
            "iPhone 播放状态" to if (phonePlayed) "曾报告播放" else "未见播放记录",
            "CarPlay 音乐通道" to when {
                started -> "已启动"
                accepted -> "已接受音乐请求"
                declined -> "音乐请求未被接受"
                else -> "未见建立记录"
            },
            "CarPlay 音乐数据" to when {
                advancing -> "车机已收到音乐，播放进度有变化"
                received -> "收到过音乐数据，未确认播放进度"
                else -> "未确认收到音乐数据"
            },
            "原车蓝牙播放信号" to when {
                signals.isNotEmpty() -> signals.joinToString("、")
                linked -> "仅见连接，未确认播放"
                else -> "未见播放信号"
            },
            "播放时系统音量" to playbackVolume,
            voice?.let { "无线语音格式" to it },
            buffer?.let { "缓冲音乐协商" to it },
            localId?.let { "车机蓝牙标识来源" to it },
            "下一步" to when {
                advancing || received -> "停车后核对实际听感，记录无法确认扬声器是否出声。"
                bluetoothSelected -> "停车后在原车蓝牙音乐界面确认连接并播放。"
                !phonePlayed -> "停车后在 iPhone 播放音乐 15 秒，再查看报告。"
                else -> "停车后检查 iPhone 声音输出，若有 CarPlay 可选中后再试。"
            },
        ))
    }
}
