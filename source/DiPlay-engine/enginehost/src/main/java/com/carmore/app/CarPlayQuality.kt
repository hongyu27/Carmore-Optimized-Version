package com.carmore.app

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig
import java.io.File

/** A video pixel budget is independent of the physical dimensions used for UI sizing. */
internal enum class CarPlayQuality(val title: String, val hint: String) {
    AUTO("自动（推荐）", "按车机能力选择，优先保证流畅。"),
    SMOOTH("流畅", "最高 960 × 540，适合老车机或画面卡顿时。"),
    NATIVE("原屏", "按投屏区域的实际大小显示。"),
    HD("高清", "最高 1280 × 720，兼顾地图细节和流畅度。"),
    FULL_HD("超清", "最高 1920 × 1080，适合配置较高的车机。");

    fun save(context: Context) = writePrivateSnapshot(file(context), name)

    fun display(
        width: Int, height: Int, lowRam: Boolean, scale: Int,
        fps: Int = CarPlayFrameRate.DEFAULT,
        supported: (Int, Int) -> Boolean? = { _, _ -> null },
    ): AirPlayDisplayConfig = plan(width, height, lowRam, scale, fps, supported).display

    enum class Reason(val explanation: String) {
        PRESET("按所选档位和投屏区域等比计算。"),
        AUTO("按投屏区域选硬解支持的尺寸，不放大画面。"),
        MEMORY("内存有限，优先选择较小的画面。"),
        FALLBACK("较大尺寸未确认支持 60 帧，改用硬解支持的尺寸。"),
        UNCONFIRMED("没有查到合适的硬解尺寸，先用流畅档。"),
    }

    data class Plan(val display: AirPlayDisplayConfig, val reason: Reason = Reason.PRESET)

    fun plan(
        width: Int, height: Int, lowRam: Boolean, scale: Int,
        fps: Int, supported: (Int, Int) -> Boolean?,
    ): Plan {
        val base = CarPlayDisplayScale.display(width, height, lowRam, scale, fps)
        val w = base.widthPixels
        val h = base.heightPixels
        fun fit(maxWidth: Int, maxHeight: Int, maxFactor: Double): AirPlayDisplayConfig {
            val ratio = minOf(maxWidth.toDouble() / w, maxHeight.toDouble() / h, maxFactor)
            return base.copy(
                widthPixels = ((w * ratio).toInt() and -2).coerceAtLeast(2),
                heightPixels = ((h * ratio).toInt() and -2).coerceAtLeast(2),
            )
        }
        if (this == NATIVE) return Plan(base)
        if (this == SMOOTH) return Plan(fit(960, 540, 1.0))
        if (base.fps == CarPlayFrameRate.HIGH) {
            // Keep an explicitly requested detail preset when the decoder confirms it.
            // Otherwise prefer a native or smaller canvas: supersampling the fallback
            // wastes bandwidth, especially on a 1024×600 wireless head unit.
            val light = fit(960, 540, 1.0)
            val candidates = linkedSetOf<AirPlayDisplayConfig>()
            if (!lowRam) {
                if (this == FULL_HD) candidates.add(fit(1920, 1080, 2.0))
                if (this == HD) candidates.add(fit(1280, 720, 2.0))
                if (this != HD) candidates.add(fit(1920, 720, 1.0))
                candidates.add(fit(1280, 720, 1.0))
            }
            candidates.add(light)
            candidates.add(fit(800, 480, 1.0))
            // Some hardware only declares particular aligned sizes.
            if (this == FULL_HD && !lowRam) candidates.add(fit(1280, 720, 2.0))
            for (d in candidates) {
                if (supported(d.widthPixels, d.heightPixels) != true) continue
                return Plan(d, when {
                    lowRam -> Reason.MEMORY
                    d != candidates.first() -> Reason.FALLBACK
                    this == AUTO -> Reason.AUTO
                    else -> Reason.PRESET
                })
            }
            return Plan(light, Reason.UNCONFIRMED)
        }
        if (this == AUTO && lowRam) return Plan(base)
        val hd = fit(1280, 720, if (this == AUTO) 1.25 else 2.0)
        // A wide panel may exceed the AVC decoder's width limit even at modest pixel counts.
        // Downgrade only on an explicit refusal and a positively supported smaller canvas.
        if (this == AUTO && (w > 1280 || h > 720) && supported(w, h) == false) {
            if (w > 1920 || h > 1080) {
                val full = fit(1920, 1080, 1.0)
                if (supported(full.widthPixels, full.heightPixels) == true) return Plan(full)
            }
            if (supported(hd.widthPixels, hd.heightPixels) == true) return Plan(hd)
            return Plan(base)
        }
        if (this == FULL_HD && !lowRam) {
            val full = fit(1920, 1080, 2.0)
            if (full.widthPixels <= w || supported(full.widthPixels, full.heightPixels) == true) return Plan(full)
        }
        if (hd.widthPixels <= w) return Plan(if (this == AUTO) base else hd)
        return Plan(if (supported(hd.widthPixels, hd.heightPixels) == true) hd else base)
    }

    companion object {
        private fun file(context: Context) = File(context.filesDir, "carplay-video-quality")
        fun read(context: Context): CarPlayQuality =
            runCatching { valueOf(file(context).readText()) }.getOrDefault(AUTO)
    }

    // Look up the default decoder on the startup worker. After layout only the local
    // capability table is needed. Android 8 does not expose the hardware flag.
    fun avcSupport(fps: Int): (Int, Int) -> Boolean? {
        if (this == NATIVE || this == SMOOTH) return { _, _ -> null }
        return avcProbe(fps, DecoderInventory.regularCodecs())
    }

    // Scan once on the startup/check worker. No codec is opened, no test stream is created.
    fun avcProbe(fps: Int, codecs: Array<MediaCodecInfo>?): (Int, Int) -> Boolean? {
        val rate = CarPlayFrameRate.normalize(fps).toDouble()
        val video = runCatching {
            val mime = MediaFormat.MIMETYPE_VIDEO_AVC
            val decoder = codecs?.firstOrNull {
                !it.isEncoder && mime in it.supportedTypes
            } ?: return@runCatching null
            val name = decoder.name.lowercase()
            val hardware = if (Build.VERSION.SDK_INT >= 29) decoder.isHardwareAccelerated else
                name.startsWith("omx.") && !name.startsWith("omx.google.") &&
                    !name.contains(".sw.") && !name.contains("ffmpeg") && !name.contains("software")
            if (hardware) decoder.getCapabilitiesForType(mime).videoCapabilities else null
        }.getOrNull()
        return { w, h ->
            runCatching { video?.areSizeAndRateSupported(w, h, rate) }.getOrNull()
        }
    }
}
