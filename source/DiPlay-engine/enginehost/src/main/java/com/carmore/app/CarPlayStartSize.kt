package com.carmore.app

import android.graphics.Point
import android.os.Handler
import android.os.SystemClock
import android.view.Display
import android.view.View

/** One decision before /info. A first USB layout can still include a transient system bar. */
internal object CarPlayStartSize {
    private const val WAIT_MS = 240L
    private const val STEP_MS = 40L

    // A panel is only a reference for detecting layout changes. Never draw under a
    // permanent OEM bar or use the panel in place of a smaller usable window.
    @Suppress("DEPRECATION")
    fun panel(display: Display?): Point? = runCatching {
        val size = Point()
        display?.getRealSize(size)
        size.takeIf { it.x > 1 && it.y > 1 }
    }.getOrNull()

    fun post(
        handler: Handler, view: View, waitForLayout: Boolean,
        active: () -> Boolean, ready: (Int, Int, Long) -> Unit,
    ) {
        handler.post {
            if (!active()) return@post
            val start = SystemClock.uptimeMillis()
            val panel = if (waitForLayout) panel(view.display) else null
            fun measure() {
                if (!active()) return
                val elapsed = SystemClock.uptimeMillis() - start
                val w = view.width
                val h = view.height
                val complete = panel != null && w == panel.x && h == panel.y && !view.isLayoutRequested
                if (waitForLayout && !complete && elapsed < WAIT_MS) {
                    handler.postDelayed({ measure() }, minOf(STEP_MS, WAIT_MS - elapsed))
                    return
                }
                if (w > 1 && h > 1) ready(w, h, elapsed)
                else {
                    val metrics = view.resources.displayMetrics
                    ready(metrics.widthPixels, metrics.heightPixels, elapsed)
                }
            }
            measure()
        }
    }
}
