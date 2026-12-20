package com.carmore.app

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.io.IOException

/** The settings UI and the projection service live in separate processes.
 * A running session keeps the value negotiated at startup until it disconnects. */
internal object CarPlayFrameRate {
    const val DEFAULT = 30
    const val HIGH = 60
    fun normalize(fps: Int): Int = if (fps == HIGH) HIGH else DEFAULT

    // Only cap auto 60 on older head units that fail to set the low-RAM flag.
    // Never make a permanent choice based on temporary free memory.
    fun lightMode(lowRam: Boolean, totalBytes: Long) =
        lowRam || totalBytes in 1L..(2L * 1024 * 1024 * 1024)

    fun lightMode(context: Context, lowRam: Boolean): Boolean {
        if (lowRam) return true
        return runCatching {
            val manager = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(memory)
            lightMode(false, memory.totalMem)
        }.getOrDefault(false)
    }

    private fun file(context: Context) = File(context.filesDir, "carplay-frame-rate")

    fun read(context: Context): Int = try {
        if (file(context).readText().trim() == HIGH.toString()) HIGH else DEFAULT
    } catch (_: IOException) {
        DEFAULT
    } catch (_: SecurityException) {
        DEFAULT
    }

    fun save(context: Context, fps: Int) {
        require(fps == DEFAULT || fps == HIGH)
        writePrivateSnapshot(file(context), fps.toString())
    }
}
