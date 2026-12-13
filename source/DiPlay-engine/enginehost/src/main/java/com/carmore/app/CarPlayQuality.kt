package com.carmore.app

import android.content.Context
import android.media.MediaCodecList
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
        supported: (Int, Int) -> Boolean = { _, _ -> false },
    ): AirPlayDisplayConfig {
        val base = CarPlayDisplayScale.display(width, height, lowRam, scale)
        val w = base.widthPixels
        val h = base.heightPixels
        fun fit(maxWidth: Int, maxHeight: Int, maxFactor: Double): AirPlayDisplayConfig {
            val ratio = minOf(maxWidth.toDouble() / w, maxHeight.toDouble() / h, maxFactor)
            return base.copy(
                widthPixels = ((w * ratio).toInt() and -2).coerceAtLeast(2),
                heightPixels = ((h * ratio).toInt() and -2).coerceAtLeast(2),
            )
        }
        if (this == NATIVE) return base
        if (this == SMOOTH) return fit(960, 540, 1.0)
        if (this == AUTO && lowRam) return base
        val hd = fit(1280, 720, if (this == AUTO) 1.25 else 2.0)
        if (this == FULL_HD && !lowRam) {
            val full = fit(1920, 1080, 2.0)
            if (full.widthPixels <= w || supported(full.widthPixels, full.heightPixels)) return full
        }
        if (hd.widthPixels <= w) return if (this == AUTO) base else hd
        return if (supported(hd.widthPixels, hd.heightPixels)) hd else base
    }

    companion object {
        private fun file(context: Context) = File(context.filesDir, "carplay-video-quality")
        fun read(context: Context): CarPlayQuality =
            runCatching { valueOf(file(context).readText()) }.getOrDefault(AUTO)
    }

    // Look up the default decoder on the startup worker. After layout only the local
    // capability table is needed. Android 8 does not expose the hardware flag.
    fun avcSupport(): (Int, Int) -> Boolean {
        if (this == NATIVE || this == SMOOTH) return { _, _ -> false }
        val video = runCatching {
            val mime = MediaFormat.MIMETYPE_VIDEO_AVC
            val decoder = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.first {
                !it.isEncoder && mime in it.supportedTypes
            }
            val name = decoder.name.lowercase()
            val hardware = if (Build.VERSION.SDK_INT >= 29) decoder.isHardwareAccelerated else
                name.startsWith("omx.") && !name.startsWith("omx.google.") &&
                    !name.contains(".sw.") && !name.contains("ffmpeg") && !name.contains("software")
            if (hardware) decoder.getCapabilitiesForType(mime).videoCapabilities else null
        }.getOrNull()
        return { w, h ->
            runCatching { video?.areSizeAndRateSupported(w, h, 30.0) == true }.getOrDefault(false)
        }
    }
}
