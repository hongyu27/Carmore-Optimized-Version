package com.carmore.app

import android.content.Context
import java.io.File
import java.io.IOException

/** Reduction, not remaining volume. The shell and projection read this independently. */
internal object NavigationDucking {
    val options = (0..100 step 20).toList()
    private const val DEFAULT_REDUCTION = 60

    private fun snapshot(context: Context) = File(context.filesDir, "carplay-navigation-ducking")

    fun read(context: Context): Int {
        val saved = try {
            snapshot(context).readText().toIntOrNull()
        } catch (_: IOException) {
            null
        }
        return saved?.takeIf { it in options } ?: DEFAULT_REDUCTION
    }

    fun save(context: Context, reduction: Int) {
        require(reduction in options)
        writePrivateSnapshot(snapshot(context), reduction.toString())
    }
}
