package com.carmore.app

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController

/** Only the projection window is immersive. A fixed OEM bar must still reserve its space. */
@Suppress("DEPRECATION")
internal class ProjectionFullscreen(private val window: Window) {
    private val decor = window.decorView
    private val hideAfterGesture = Runnable {
        if (decor.isAttachedToWindow && decor.hasWindowFocus()) hide()
    }

    fun install() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(true)
            decor.setOnApplyWindowInsetsListener { view, insets ->
                if (insets.isVisible(WindowInsets.Type.statusBars()) ||
                    insets.isVisible(WindowInsets.Type.navigationBars())) scheduleHide()
                view.onApplyWindowInsets(insets)
            }
        } else {
            decor.setOnSystemUiVisibilityChangeListener { flags ->
                if (flags and HIDE_FLAGS != HIDE_FLAGS) scheduleHide()
            }
        }
        hide()
    }

    fun restore() {
        if (decor.hasWindowFocus()) hide()
        scheduleHide()
    }

    private fun scheduleHide() {
        decor.removeCallbacks(hideAfterGesture)
        decor.postDelayed(hideAfterGesture, 1_500L)
    }

    private fun hide() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.apply {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            // No LAYOUT_FULLSCREEN: a bar locked by the firmware must not cover the touch area.
            val flags = HIDE_FLAGS or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            if (decor.systemUiVisibility != flags) decor.systemUiVisibility = flags
        }
    }

    fun dispose() {
        decor.removeCallbacks(hideAfterGesture)
        if (Build.VERSION.SDK_INT >= 30) decor.setOnApplyWindowInsetsListener(null)
        else decor.setOnSystemUiVisibilityChangeListener(null)
    }

    private companion object {
        const val HIDE_FLAGS = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    }
}
