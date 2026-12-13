package com.carmore.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.shapes.OvalShape
import android.graphics.drawable.ShapeDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** Two independent groups. Keep the full text at large font scales and on small receivers. */
internal class PhoneAudioPanel(
    private val context: Context,
    private val theme: WirelessSettingsActivity.Palette,
    private val card: () -> LinearLayout,
    selectPhone: () -> Unit,
    toggleLaunch: () -> Unit,
    pair: () -> Unit,
    selectSound: () -> Unit,
    toggleMusic: () -> Unit,
) {
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private fun tint(alpha: Int) = (theme.accent and 0xffffff) or (alpha shl 24)
    val view = LinearLayout(context).apply {
        contentDescription = "手机连接与音乐设置"
        isBaselineAligned = false
        val config = resources.configuration
        orientation = if (config.screenWidthDp >= 760 && config.screenWidthDp >= 620 * config.fontScale)
            LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
    }

    private val phone = Row("首选 iPhone", false, selectPhone)
    private val launch = Row("首页蓝牙自动连接", true, toggleLaunch)
    private val pairing = Row("系统蓝牙配对", false, pair, highlight = false)
    private val sound = Row("声音输出", false, selectSound)
    private val music = Row("用原车蓝牙播放", true, toggleMusic)
    private val isolation = Row("隔离车机蓝牙媒体", true, {})

    init {
        addCard("iPhone 与车机蓝牙", Icon.PHONE, listOf(phone, launch, pairing))
        addCard("音乐播放", Icon.MUSIC, listOf(sound, music, isolation))
    }

    fun render(settings: WirelessCarPlaySettings, selectedName: String) {
        phone.display(selectedName)
        launch.display(when {
            !settings.enabled -> "请先启用无线 CarPlay"
            settings.preferredPhone == null -> "开启时先选择一台 iPhone"
            else -> "首选手机连上蓝牙后进入 CarPlay"
        }, settings.launchOnBluetooth && settings.preferredPhone != null && settings.enabled, settings.enabled)
        pairing.display("前往车机系统添加或管理手机")
        sound.display(when {
            settings.audioPlan(true).preferCarPlay -> "CarPlay 增强 · 优先用 CarPlay"
            settings.sound == WirelessSound.BLUETOOTH -> "仅蓝牙（试用）"
            else -> settings.sound.title
        })
        music.display(if (settings.useCarBluetooth) "iPhone 选原车蓝牙，再点播放。下次连接生效。"
            else "可单独开启原车蓝牙播放。下次连接生效。", settings.useCarBluetooth)
        isolation.display("已暂停，避免蓝牙断开后手机外放。", checked = false, enabled = false)
    }

    private fun addCard(title: String, icon: Icon, rows: List<Row>) {
        val box = card()
        box.setPadding(dp(16), dp(14), dp(16), dp(6))
        val heading = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
            addView(Symbol(icon).apply {
                background = GradientDrawable().apply {
                    setColor(tint(30))
                    cornerRadius = dp(10).toFloat()
                }
            }, dp(34), dp(34))
            addView(TextView(context).apply {
                text = title
                textSize = 17f
                setTextColor(theme.text)
                setTypeface(typeface, Typeface.BOLD)
                setPaddingRelative(dp(10), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        box.addView(heading)
        rows.forEachIndexed { index, row ->
            if (index > 0) box.addView(View(context).apply { setBackgroundColor(theme.outline); alpha = 0.48f }, MATCH_PARENT, 1)
            box.addView(row)
        }
        val params = if (view.orientation == LinearLayout.HORIZONTAL) {
            LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                if (view.childCount > 0) marginStart = dp(12)
            }
        } else LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        params.bottomMargin = dp(12)
        view.addView(box, params)
    }

    private inner class Row(title: String, toggle: Boolean, val action: () -> Unit, highlight: Boolean = !toggle) : LinearLayout(this@PhoneAudioPanel.context) {
        private val label = TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(theme.text)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            setOnClickListener { if (this@Row.isEnabled) action() }
        }
        private val summary = TextView(context).apply {
            textSize = 13f
            setTextColor(if (highlight) theme.accent else theme.secondary)
            setPadding(0, dp(3), 0, 0)
        }
        private var saved = false
        private val control = if (toggle) Switch(context).apply {
            contentDescription = title
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            showText = false
            // AOSP Switch uses optical insets for the scroll range. Draw the
            // thumb inside its slot so both ends keep the same visible margin.
            val heightDp = 26
            val diameter = dp(heightDp)
            trackDrawable = GradientDrawable().apply {
                setSize(diameter * 2, diameter)
                cornerRadius = diameter / 2f
                setColor(Color.WHITE)
            }
            thumbDrawable = ShapeDrawable(object : OvalShape() {
                override fun draw(canvas: Canvas, paint: Paint) {
                    canvas.drawCircle(width / 2f, height / 2f, minOf(width, height) / 2f - dp(3), paint)
                }
            }).apply {
                intrinsicHeight = diameter
                intrinsicWidth = diameter
                paint.color = Color.WHITE
            }
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            val off = if (SettingsTheme.isDark(context)) 0xFF54647B.toInt() else 0xFF97A8BE.toInt()
            trackTintList = ColorStateList(states, intArrayOf(theme.accent, off))
            switchMinWidth = diameter * 2
            minimumHeight = dp(48)
            // Confirmation dialogs and failed writes must leave the saved state visible.
            setOnCheckedChangeListener { _, checked ->
                if (checked != saved) {
                    isChecked = saved
                    action()
                }
            }
        } else null

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(66)
            setPadding(0, dp(10), 0, dp(10))
            background = RippleDrawable(ColorStateList.valueOf(tint(26)), null,
                GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(10).toFloat() })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                setPaddingRelative(0, 0, dp(8), 0)
                addView(label)
                addView(summary)
            }, LayoutParams(0, WRAP_CONTENT, 1f))
            if (control != null) addView(control) else addView(Symbol(Icon.NEXT), dp(22), dp(22))
            setOnClickListener { if (isEnabled) action() }
        }

        fun display(detail: String, checked: Boolean = false, enabled: Boolean = true) {
            summary.text = detail
            isEnabled = enabled
            label.isEnabled = enabled
            label.setTextColor(if (enabled) theme.text else theme.secondary)
            saved = checked
            control?.let {
                it.isChecked = checked
                it.isEnabled = enabled
                it.alpha = if (enabled) 1f else 0.5f
            }
        }
    }

    private enum class Icon { PHONE, MUSIC, NEXT }

    private inner class Symbol(val icon: Icon) : View(this@PhoneAudioPanel.context) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (icon == Icon.NEXT) theme.secondary else theme.accent
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 1.9f
        }
        private val chevron = Path().apply { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
        override fun onDraw(canvas: Canvas) {
            val save = canvas.save()
            val scale = width / if (icon == Icon.NEXT) 24f else 34f
            canvas.translate(width / 2f, height / 2f)
            canvas.scale(if (icon == Icon.NEXT && layoutDirection == LAYOUT_DIRECTION_RTL) -scale else scale, scale)
            canvas.translate(-12f, -12f)
            when (icon) {
                Icon.PHONE -> {
                    canvas.drawRoundRect(5.5f, 2f, 18.5f, 22f, 3f, 3f, pen)
                    canvas.drawLine(10f, 18.8f, 14f, 18.8f, pen)
                }
                Icon.MUSIC -> {
                    canvas.drawLine(8f, 17.5f, 8f, 6f, pen)
                    canvas.drawLine(8f, 6f, 20f, 3f, pen)
                    canvas.drawLine(20f, 3f, 20f, 14.5f, pen)
                    canvas.drawOval(2f, 15f, 8f, 20.5f, pen)
                    canvas.drawOval(14f, 12f, 20f, 17.5f, pen)
                }
                Icon.NEXT -> canvas.drawPath(chevron, pen)
            }
            canvas.restoreToCount(save)
        }
    }
}
