package com.carmore.app

import android.content.Context
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig
import com.shilapi.xcertplay.airplay.AirPlayDisplaySettings
import kotlin.math.roundToInt
import java.io.File
import java.io.IOException

internal object CarPlayDisplayScale {
    // iOS sizes the controls using the physical width. Keep the native video pixels
    // and the touch surface independent of the requested control size.
    fun display(width: Int, height: Int, lowRam: Boolean, scale: Int,
                fps: Int = CarPlayFrameRate.DEFAULT): AirPlayDisplayConfig {
        val w = width.coerceAtLeast(2)
        val h = height.coerceAtLeast(2)
        val limit = if (lowRam) minOf(1.0, 1280.0 / w, 720.0 / h) else 1.0
        val pixelsX = ((w * limit).toInt() and -2).coerceAtLeast(2)
        val pixelsY = ((h * limit).toInt() and -2).coerceAtLeast(2)
        val widthMm = (AirPlayDisplaySettings.DEFAULT_WIDTH_PHYSICAL_MM * 100.0 /
            scale.coerceIn(80, 140)).roundToInt()
        return AirPlayDisplayConfig(
            widthPixels = pixelsX, heightPixels = pixelsY,
            widthPhysicalMm = widthMm,
            heightPhysicalMm = (widthMm.toDouble() * pixelsY / pixelsX).roundToInt().coerceAtLeast(1),
            fps = CarPlayFrameRate.normalize(fps), primaryInputDevice = 1,
        )
    }

    fun read(context: Context): Int {
        val saved = try {
            snapshot(context).readText().toIntOrNull()
        } catch (_: IOException) {
            null
        }
        return (saved ?: context.getSharedPreferences("carmore_settings", Context.MODE_PRIVATE)
            .getInt("display_scale", 100)).coerceIn(80, 140)
    }

    fun save(context: Context, scale: Int) {
        writePrivateSnapshot(snapshot(context), scale.coerceIn(80, 140).toString())
    }

    private fun snapshot(context: Context) = File(context.filesDir, "carplay-display-scale")
}
