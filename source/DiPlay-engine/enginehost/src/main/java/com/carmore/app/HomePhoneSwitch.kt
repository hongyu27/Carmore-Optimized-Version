package com.carmore.app

import android.app.Activity
import android.widget.Button
import android.widget.Toast

/** Adapts the two fixed shell buttons. The shell still selects the mode and binds the service. */
internal object HomePhoneSwitch {
    fun install(home: Activity) {
        // The original listener on L0 calls l(false, "android"). Resolve all three
        // members of the pinned 115 shell before replacing that listener.
        val shell = home.javaClass
        val (apple, android, enter) = runCatching {
            fun button(name: String) = shell.getDeclaredField(name).apply { isAccessible = true }.get(home) as Button
            Triple(button("K0"), button("L0"),
                shell.getDeclaredMethod("l", Boolean::class.javaPrimitiveType, String::class.java)
                    .apply { isAccessible = true })
        }.getOrNull() ?: return
        var switching = false
        android.setOnClickListener {
            if (switching || !android.isEnabled || home.isFinishing || home.isDestroyed) return@setOnClickListener
            fun retry() {
                StartupRouter.endPending(home)
                Toast.makeText(home, "连接还没释放，请稍后再点安卓手机。", Toast.LENGTH_LONG).show()
            }
            fun open() {
                StartupRouter.beginAndroid(home)
                runCatching { enter.invoke(home, false, "android") }.onFailure { retry() }
            }

            if (StartupRouter.heldToken(home) == null) {
                if (StartupRouter.appleBusy(home)) retry() else open()
                return@setOnClickListener
            }
            switching = true
            val wasEnabled = apple.isEnabled
            apple.isEnabled = false
            android.isEnabled = false
            StartupRouter.beginAndroid(home)
            AppleHandoff.releaseForAndroid(home) { released ->
                switching = false
                apple.isEnabled = wasEnabled
                android.isEnabled = true
                when {
                    home.isFinishing || home.isDestroyed || !home.hasWindowFocus() -> StartupRouter.endPending(home)
                    released -> open()
                    else -> retry()
                }
            }
        }
    }
}
