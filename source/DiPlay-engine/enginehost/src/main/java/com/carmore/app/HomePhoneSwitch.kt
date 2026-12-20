package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputFilter
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

/** Adapts the two fixed shell buttons. The shell still selects the mode and binds the service. */
internal object HomePhoneSwitch {
    // The 116 shell writes O0 before binding, then shows either the card page (O0)
    // or the cold-start overlay (T0). Neither the mode nor visibility is ours to set.
    private fun installStatus(home: Activity) {
        runCatching {
            val mode = home.javaClass.getDeclaredField("c").apply { isAccessible = true }
            fun label(name: String) = home.javaClass.getDeclaredField(name)
                .apply { isAccessible = true }.get(home) as TextView
            val status = label("O0")
            val overlay = runCatching { label("T0") }.getOrNull()
            val starting = "正在启动 CarLife，请稍候…"
            status.filters = status.filters + InputFilter { source, start, end, _, _, _ ->
                val android = runCatching { mode.get(home) }.getOrNull() == "android"
                val message = source.subSequence(start, end).toString()
                val binding = android && message == "正在准备连接模块…"
                if (overlay != null) {
                    if (binding && overlay.text.toString() == "正在启动…") overlay.text = starting
                    if (!binding && overlay.text.toString() == starting) overlay.text = "正在启动…"
                }
                when {
                    binding -> starting
                    android && message == "无法绑定连接模块。" -> "CarLife 服务暂不可用，请点「重试释放」。"
                    else -> null
                }
            }
        }
    }

    // The shell's click target covers the whole card. Its visible caption is E0.
    private fun showRelease(button: Button): () -> Unit {
        val label = runCatching {
            val card = button.parent
            card.javaClass.getDeclaredField("E0").apply { isAccessible = true }.get(card) as TextView
        }.getOrNull()
        val waiting = "正在断开苹果连接…"
        if (label == null) {
            val toast = Toast.makeText(button.context, waiting, Toast.LENGTH_LONG)
            toast.show()
            return toast::cancel
        }
        val original = label.text
        label.text = waiting
        return { if (label.text.toString() == waiting) label.text = original }
    }

    // Use the platform dialog's scrolling text and button bar. Short labels
    // leave room for the two outlined actions even on narrow head units.
    private fun styleActions(dialog: AlertDialog) {
        val dark = SettingsTheme.isDark(dialog.context)
        val accent = if (dark) 0xFF9CCAFF.toInt() else 0xFF245A9C.toInt()
        val ink = if (dark) 0xFF101820.toInt() else 0xFFFFFFFF.toInt()
        val density = dialog.context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()
        fun face(filled: Boolean) = InsetDrawable(GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (filled) accent else 0)
            setStroke(dp(1).coerceAtLeast(1), accent)
        }, dp(4))
        for (type in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE)) {
            val positive = type == AlertDialog.BUTTON_POSITIVE
            dialog.getButton(type).apply {
                if (Build.VERSION.SDK_INT >= 21) backgroundTintList = null
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), face(!positive))
                    addState(intArrayOf(android.R.attr.state_focused), face(!positive))
                    addState(intArrayOf(), face(positive))
                }
                setTextColor(android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    if (positive) intArrayOf(accent, accent, ink) else intArrayOf(ink, ink, accent),
                ))
                minimumHeight = dp(52)
                setPadding(dp(16), dp(6), dp(16), dp(6))
            }
        }
    }

    /** Return a hook for the home lifecycle to discard unanswered prompts. */
    fun install(home: Activity, visit: () -> Int = { 0 }, onSelection: () -> Unit = {}): () -> Unit {
        StartupRouter.claimHome(home)
        installStatus(home)
        // The original listener on L0 calls l(false, "android"). Resolve all three
        // members of the pinned 116 shell before replacing that listener.
        val shell = home.javaClass
        val (apple, android, enter) = runCatching {
            fun button(name: String) = shell.getDeclaredField(name).apply { isAccessible = true }.get(home) as Button
            Triple(button("K0"), button("L0"),
                shell.getDeclaredMethod("l", Boolean::class.javaPrimitiveType, String::class.java)
                    .apply { isAccessible = true })
        }.getOrNull() ?: return {}
        var switching = false
        var confirmation: AlertDialog? = null
        android.setOnClickListener {
            if (switching || confirmation != null || !android.isEnabled || home.isFinishing || home.isDestroyed ||
                !StartupRouter.isCurrentHome(home)) return@setOnClickListener
            onSelection()
            fun retry(message: String, token: String? = null) {
                if (token != null) StartupRouter.endPending(home, token)
                Toast.makeText(home, message, Toast.LENGTH_LONG).show()
            }
            val prepareFailed = "无法准备安卓连接，请稍后重试。"
            fun open(afterRelease: String? = null) {
                val token = StartupRouter.beginAndroid(home, afterRelease) ?: return retry(prepareFailed, afterRelease)
                // Ignore duplicate clicks already queued before the shell can update its buttons.
                switching = true
                Handler(Looper.getMainLooper()).post { switching = false }
                runCatching { enter.invoke(home, false, "android") }.onFailure {
                    retry("未能打开 CarLife，请返回首页重试。", token)
                }
            }

            val hold = StartupRouter.heldToken(home)
            if (hold == null) {
                if (StartupRouter.appleBusy(home)) retry("苹果连接仍在使用，请稍后再点安卓手机。") else open()
                return@setOnClickListener
            }
            val requestedVisit = visit()
            val previousRequest = StartupRouter.pendingAndroid(home)
            fun stillHere() = !home.isFinishing && !home.isDestroyed &&
                StartupRouter.isCurrentHome(home) && visit() == requestedVisit
            fun confirmed() {
                if (!stillHere() || !android.isEnabled ||
                    StartupRouter.pendingAndroid(home) != previousRequest) return
                if (StartupRouter.heldToken(home) != hold) {
                    return retry("苹果连接状态已变化，请重新选择手机。")
                }
                val request = StartupRouter.beginAndroid(home) ?: return retry(prepareFailed)
                switching = true
                val wasEnabled = apple.isEnabled
                apple.isEnabled = false
                android.isEnabled = false
                val restore = showRelease(android)
                val started = SystemClock.elapsedRealtime()
                AppleHandoff.releaseForAndroid(home, hold) { released ->
                    restore()
                    switching = false
                    apple.isEnabled = wasEnabled
                    android.isEnabled = true
                    when {
                        StartupRouter.pendingAndroid(home) != request -> Unit
                        !stillHere() || !home.hasWindowFocus() -> StartupRouter.endPending(home, request)
                        released -> open(request)
                        SystemClock.elapsedRealtime() - started >= AppleHandoff.TIMEOUT_MS ->
                            retry("等待苹果断开超时，请稍后再点安卓手机。", request)
                        else -> retry("未确认苹果已断开，请稍后再点安卓手机。", request)
                    }
                }
            }

            // Do not reserve Android or touch the background session before consent.
            // Wait until the modal is gone before starting the release handshake.
            var approved = false
            val prompt = AlertDialog.Builder(home, SettingsTheme.dialogTheme(home))
                .setTitle("切换到安卓手机？")
                .setMessage("CarPlay 正在后台保持。切换会先断开 CarPlay，再启动 CarLife。")
                .setNegativeButton("取消", null)
                .setPositiveButton("切换") { _, _ -> approved = true }
                .setOnDismissListener { dismissed ->
                    if (confirmation !== dismissed) return@setOnDismissListener
                    confirmation = null
                    if (approved) confirmed()
                }
                .create()
            confirmation = prompt
            prompt.show()
            styleActions(prompt)
        }
        return {
            val dialog = confirmation
            confirmation = null
            dialog?.dismiss()
        }
    }
}
