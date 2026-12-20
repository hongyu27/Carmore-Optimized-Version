package com.carmore.app

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.view.Display
import java.util.Locale

/** Only the explicit head-unit check calls this, never the frame loop or the UI thread.
 * Use the same dimensions and H.264 capability lookup as the next real connection. */
internal object CarPlayRateCheck {
    fun scan(app: Context, codecs: Array<MediaCodecInfo>?): HeadUnitSection {
        val display = runCatching {
            app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
        val hz = runCatching { display?.refreshRate }.getOrNull()
        val low = runCatching {
            app.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        }.getOrDefault(false)
        val metrics = app.resources.displayMetrics
        // Settings may still show navigation bars that disappear during projection.
        val panel = CarPlayStartSize.panel(display)?.takeIf {
            it.x >= metrics.widthPixels && it.y >= metrics.heightPixels
        }
        return assess(panel?.x ?: metrics.widthPixels, panel?.y ?: metrics.heightPixels, hz, low,
            CarPlayFrameRate.lightMode(app, low), CarPlayQuality.read(app), CarPlayFrameRate.read(app),
            CarPlayQuality.AUTO.avcProbe(CarPlayFrameRate.HIGH, codecs), CarPlayFrameSample.summarize(app))
    }

    internal fun assess(width: Int, height: Int, hz: Float?, low: Boolean, light: Boolean,
                        quality: CarPlayQuality, fps: Int, supports: (Int, Int) -> Boolean?,
                        recent: String): HeadUnitSection {
        val refresh = hz?.takeIf { it.isFinite() && it > 0f }
        val valid = width > 1 && height > 1
        fun plan(q: CarPlayQuality) = q.plan(width, height, if (q == CarPlayQuality.AUTO) light else low,
            100, CarPlayFrameRate.HIGH, supports)
        val selection = plan(quality)
        val chosen = selection.display
        val auto = plan(CarPlayQuality.AUTO).display
        fun pixels(w: Int, h: Int) = if (valid) "${w}×${h}" else "尺寸未知"
        fun support(w: Int, h: Int) = if (valid) supports(w, h) else null
        val declared = support(chosen.widthPixels, chosen.heightPixels)
        val recommended = support(auto.widthPixels, auto.heightPixels)
        val advice = when {
            refresh != null && refresh < 59f -> "当前刷新率不足。建议用 30 帧，屏幕无法显示完整 60 帧。"
            !valid || refresh == null -> "屏幕信息不全。先用 30 帧，有条件再试自动画质。"
            recommended == false && declared != true -> "硬解未通过 60 帧检查。建议用 30 帧。"
            declared == false && recommended == true -> "当前画质负担过大。建议改为自动后再试 60 帧。"
            declared == false -> "当前画质不支持 60 帧，自动档能力未知。建议先用 30 帧。"
            declared == null -> "硬解能力未确认。先用 30 帧，或用流畅档实测 60 帧。"
            light && chosen.widthPixels.toLong()*chosen.heightPixels > auto.widthPixels.toLong()*auto.heightPixels ->
                "内存有限。建议选自动画质，减轻 60 帧负担。"
            else -> "按预计尺寸，硬件标称条件满足，可试 60 帧。持续表现看实测。"
        }
        val decode = when (declared) {
            true -> "标称支持"
            false -> "该尺寸不支持"
            null -> "无法确认"
        }
        return HeadUnitSection("CarPlay 60 帧检查", listOf(
            "硬件建议" to advice,
            "当前选择" to "${quality.title} · $fps 帧，重连生效",
            "屏幕刷新率" to (refresh?.let { String.format(Locale.ROOT, "%.2f Hz", it) } ?: "无法读取"),
            "当前画质试 60 帧" to "${pixels(chosen.widthPixels, chosen.heightPixels)} · H.264 硬解$decode",
            "选档原因" to if (valid) selection.reason.explanation +
                "按全屏估算，固定系统栏会占用部分画面。" else "屏幕尺寸未知，连接后再看实际画面。",
            "自动档预计" to ("${pixels(auto.widthPixels, auto.heightPixels)} · " +
                (if (light) "低内存保护" else "按可用画面选档")),
            "最近投屏" to recent,
            "流畅条件" to "屏幕约 60 Hz 或更高，硬解支持当前尺寸，手机持续送帧，连接稳定。先用 USB 对照。过热、断音或拖动卡顿时降画质或切回 30 帧。",
        ))
    }
}
