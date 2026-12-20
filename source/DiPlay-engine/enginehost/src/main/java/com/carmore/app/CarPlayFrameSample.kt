package com.carmore.app

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Read once on the configuration-check worker. Surface handoffs cannot measure panel refresh. */
internal object CarPlayFrameSample {
    private const val LIMIT = 64 * 1024
    private const val HOW = "停车后开启会话日志，选 60 帧重连，连续拖动地图 30 秒再检查。"
    private const val WAIT = "近期动态样本不足。$HOW"
    private val record = Regex("""([0-9]{1,15}) elapsed=([0-9]{1,15}) (.{1,200})""")
    private val pixels = Regex("""[1-9][0-9]{1,4}x[1-9][0-9]{1,4}""")
    private fun dimensions(event: String, field: String) =
        event.substringAfter(field, "").substringBefore(' ').takeIf { pixels.matches(it) }?.replace('x', '×')
    private val health = Regex("""video health windowMs=(\d{4}) rxFps=(\d{1,3}\.\d) queuedFps=(\d{1,3}\.\d) surfaceFps=(\d{1,3}\.\d) gapMs=(\d{1,4}) recoveries=(\d{1,6})(?: target=(30|60) link=(usb|hotspot|direct))?""")

    fun summarize(app: Context): String = runCatching {
        if (!CarPlayDiagnostics.enabled(app)) return "会话日志已关闭。$HOW"
        val dir = app.filesDir
        // One shared byte budget across rotation. Never read the previous log on its own.
        val bytes = ByteArray(LIMIT)
        fun tail(name: String, end: Int): Int {
            val file = File(dir, name)
            if (end == 0 || !file.isFile) return end
            return RandomAccessFile(file, "r").use { input ->
                val length = input.length()
                val count = minOf(length, end.toLong()).toInt()
                input.seek(length - count)
                input.readFully(bytes, end - count, count)
                end - count
            }
        }
        val current = tail("carplay-session.log", LIMIT)
        if (current == LIMIT) return WAIT
        val start = tail("carplay-session.previous.log", current)
        val text = String(bytes, start, LIMIT - start, Charsets.UTF_8)
        // Ignore incomplete records at either edge, including a concurrent append.
        val complete = text.substringBeforeLast('\n', "")
        val lines = if (start == 0) complete.substringAfter('\n', "") else complete
        summarize(lines.lineSequence(), System.currentTimeMillis())
    }.getOrDefault(WAIT)

    private data class Window(val wall: Long, val time: Long, val ms: Int, val rx: Double,
        val queued: Double, val surface: Double, val gap: Int, val recoveries: Int)

    internal fun summarize(lines: Sequence<String>, now: Long): String {
        var connection = ""
        var target = 0
        var requested: String? = null
        var decoded: String? = null
        var reason = ""
        var visibleSince = 0L
        var visible = false
        // Start mid-session only when the leading connection record is missing.
        // Never let a late health line reactivate an explicitly closed session.
        var missingStart = true
        val run = ArrayList<Window>(3)
        var last: List<Window>? = null
        for (line in lines) {
            val (wall, elapsed, event) = record.matchEntire(line)?.destructured ?: continue
            val time = elapsed.toLong()
            when {
                event.startsWith("attempt transport=") || event.startsWith("begin transport=") ||
                    event.startsWith("held_wireless_retry ") || event.startsWith("held_wired_retry ") -> {
                    connection = when (event.substringAfter("transport=", "").substringBefore(' ')) {
                        "WIRED" -> "USB"
                        "WIRELESS" -> "无线"
                        else -> ""
                    }
                    missingStart = false
                    target = 0
                    requested = null
                    decoded = null
                    reason = ""
                    last = null
                    run.clear()
                }
                event.startsWith("wireless_setup mode=") -> {
                    connection = when (event.substringAfter("mode=").substringBefore(' ')) {
                        "direct" -> "Wi-Fi 直连"
                        "hotspot" -> "车机热点"
                        else -> "无线"
                    }
                }
                event.startsWith("display pixels=") -> {
                    missingStart = false
                    target = event.substringAfter(" fps=", "").substringBefore(' ').toIntOrNull() ?: 0
                    requested = dimensions(event, " pixels=")
                    decoded = null
                    val code = event.substringAfter(" reason=", "").substringBefore(' ')
                    reason = if (target == 60) CarPlayQuality.Reason.entries
                        .firstOrNull { it.name == code }?.explanation.orEmpty() else ""
                    last = null
                    run.clear()
                    visible = true
                    visibleSince = time
                }
                visible && requested != null && event.startsWith("fit window=") -> {
                    decoded = dimensions(event, " video=")
                }
                event.startsWith("hold started ") || event.startsWith("hold released ") ||
                    event.startsWith("disconnect manual ") || event.startsWith("session ended ") ||
                    event.startsWith("connection stopped ") || event == "keep_alive stopped" -> {
                    missingStart = false
                    visible = false
                    run.clear()
                }
                event.startsWith("hold resumed ") -> {
                    missingStart = target == 0
                    visible = true
                    visibleSince = time
                    run.clear()
                }
                event == "video decoder_error" || event == "video recovery" -> {
                    run.clear()
                    last = null
                }
                (visible || missingStart) && event.startsWith("video health ") -> {
                    val fields = health.matchEntire(event)?.groupValues
                    if (fields == null) {
                        run.clear()
                        continue
                    }
                    val tagged = fields[7].toIntOrNull()
                    if (missingStart && tagged != null) {
                        target = tagged
                        connection = when (fields[8]) {
                            "usb" -> "USB"
                            "direct" -> "Wi-Fi 直连"
                            else -> "车机热点"
                        }
                        missingStart = false
                        visible = true
                    }
                    if (!visible || (target != 30 && target != 60) || (tagged != null && tagged != target)) {
                        run.clear()
                        continue
                    }
                    val w = Window(wall.toLong(), time, fields[1].toInt(), fields[2].toDouble(),
                        fields[3].toDouble(), fields[4].toDouble(), fields[5].toInt(), fields[6].toInt())
                    // Ignore idle, background, stale and incomplete windows, never interpret them as slow.
                    if (now - w.wall !in 0L..3_600_000L || w.ms !in 5000..6500 ||
                        w.time - w.ms < visibleSince - 500 || w.rx !in 20.0..120.0 ||
                        w.queued !in 1.0..120.0 || w.surface !in 1.0..120.0) {
                        run.clear()
                        continue
                    }
                    val prev = run.lastOrNull()
                    if (prev != null && (abs(w.time - prev.time - w.ms) > 750 ||
                            abs(w.wall - prev.wall - w.ms) > 1000)) run.clear()
                    if (run.size == 3) run.removeAt(0)
                    run.add(w)
                    if (run.size == 3) last = run.toList()
                }
            }
        }
        val windows = last ?: return WAIT
        val totalMs = windows.sumOf { it.ms }
        fun rate(value: (Window) -> Double) = String.format(Locale.ROOT, "%.1f",
            windows.sumOf { value(it) * it.ms } / totalMs)
        val stamp = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(windows.last().wall))
        val path = if (connection.isBlank()) "" else "$connection "
        val result = "上次 $stamp · $path$target 帧，约 ${totalMs / 1000} 秒内平均每秒收到 ${rate { it.rx }} 帧，提交显示 ${rate { it.surface }} 帧。"
        val advice = when {
            target == 30 -> "仅测到 30 帧档。$HOW"
            windows.any { it.rx < 55 } -> "来帧不足，建议持续拖图或换接法复测。"
            windows.any { it.queued < 55 || it.surface < 55 || it.gap > 120 || it.recoveries > 0 } ->
                "帧率或来帧间隔有波动，卡顿时建议试 30 帧。"
            else -> "接近 60 帧，屏幕流畅度还需目测。"
        }
        val sizes = requested?.let { "请求 $it" + (decoded?.let { video -> "，解码 $video" } ?: "") + "。" }.orEmpty()
        return result + sizes + reason + advice
    }
}
