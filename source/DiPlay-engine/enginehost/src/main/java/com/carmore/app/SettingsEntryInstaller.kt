package com.carmore.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Draws the "设置" button and the day/night/follow-system icon next to the CarMore home
 * "关于与帮助" button. The row lives in a normal clickable overlay on the decor view and its
 * position is updated on every pre-draw frame, so it tracks the about button exactly (including
 * transitions/animations) while CarMore's own layout tree is never modified.
 */
object SettingsEntryInstaller {

    private const val ID_ROW = 0x0CA5E7
    private const val ID_THEME = 0x0CA5E9
    private const val ID_SETTINGS = 0x0CA5EA
    private const val ABOUT_VIEW_ID = 0x7f0a007e
    private const val THEME_CLASS = "n8"
    private const val THEME_PROVIDER_HELPER = "d71"
    private val THEME_MODES = arrayOf("light", "dark", "system")

    @JvmStatic
    fun install(activity: Activity) {
        val decor = activity.window?.decorView as? ViewGroup ?: return
        if (android.os.Build.VERSION.SDK_INT >= 24) HomeWirelessEntry(activity).install()
        decor.post { runCatching { place(activity, decor) } }
    }

    private fun place(activity: Activity, decor: ViewGroup) {
        if (decor.findViewById<View>(ID_ROW) != null) return
        if (android.os.Build.VERSION.SDK_INT >= 24) CarPlayHomeBluetooth(activity).install(decor)
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val theme = ImageButton(activity).apply {
            id = ID_THEME
            isClickable = true
            scaleType = ImageView.ScaleType.CENTER
        }
        val settings = Button(activity).apply {
            id = ID_SETTINGS
            text = "设置"
            isAllCaps = false
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                activity.startActivity(Intent().setClassName(activity, "com.carmore.app.SettingsActivity"))
            }
        }
        val row = LinearLayout(activity).apply {
            id = ID_ROW
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.INVISIBLE
            addView(theme)
            addView(View(activity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
            addView(settings)
        }
        decor.addView(
            row,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ),
        )

        var styledAbout: TextView? = null
        val aboutLocation = IntArray(2)
        val decorLocation = IntArray(2)
        var styledTheme = currentTheme(activity)
        var styledHeight = -1
        var styledColor = -1
        var styledTextSize = -1f

        fun syncStyle(current: TextView) {
            val height = current.height.coerceAtLeast(dp(44))
            val bg = current.background?.constantState?.newDrawable()?.mutate()
            val color = current.currentTextColor
            val aboutPadding = intArrayOf(
                current.paddingLeft,
                current.paddingTop,
                current.paddingRight,
                current.paddingBottom,
            )
            listOf<View>(theme, settings).forEach { view ->
                view.background = bg?.constantState?.newDrawable()?.mutate()
                view.minimumHeight = height
                val lp = view.layoutParams as? LinearLayout.LayoutParams
                if (lp != null) {
                    lp.height = height
                    if (view === theme) lp.width = height else lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
            theme.setPadding(dp(6), dp(6), dp(6), dp(6))
            theme.setImageDrawable(
                ThemeIconDrawable(currentTheme(activity), color).apply { setBounds(0, 0, dp(26), dp(26)) },
            )
            theme.contentDescription = "主题"
            settings.setTextColor(color)
            settings.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, current.textSize)
            settings.typeface = current.typeface
            settings.setPadding(aboutPadding[0], aboutPadding[1], aboutPadding[2], aboutPadding[3])
            row.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            styledAbout = current
            styledTheme = currentTheme(activity)
            styledHeight = height
            styledColor = color
            styledTextSize = current.textSize
        }

        fun follow() {
            val about = styledAbout?.takeIf { it.isAttachedToWindow } ?: findAbout(decor)
            if (about == null || !about.isShown || about.height <= 0 || about.width <= 0) {
                row.visibility = View.INVISIBLE
                return
            }
            if (about !== styledAbout || about.height != styledHeight ||
                about.currentTextColor != styledColor || about.textSize != styledTextSize ||
                currentTheme(activity) != styledTheme
            ) {
                syncStyle(about)
            }
            if (row.measuredWidth <= 0 || row.measuredHeight <= 0) {
                row.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
            }
            about.getLocationInWindow(aboutLocation)
            decor.getLocationInWindow(decorLocation)
            val aboutLeft = aboutLocation[0] - decorLocation[0]
            val aboutTop = aboutLocation[1] - decorLocation[1]
            // Follow the about button even when it scrolls/animation-moves off the visible area.
            val visible = aboutTop + about.height > 0 && aboutTop < decor.height &&
                aboutLeft + about.width > 0 && aboutLeft < decor.width
            if (!visible || about.alpha <= 0.01f) {
                row.visibility = View.INVISIBLE
                return
            }
            val gap = dp(10)
            row.translationX = (aboutLeft - row.measuredWidth - gap).toFloat()
            row.translationY = (aboutTop + (about.height - row.measuredHeight) / 2.0f).toFloat()
            row.alpha = about.alpha
            row.visibility = View.VISIBLE
        }

        theme.setOnClickListener {
            cycleTheme(activity)
            styledAbout = null
            for (delay in longArrayOf(120, 300, 700, 1200, 2000)) {
                decor.postDelayed({ runCatching { styledAbout = null; follow() } }, delay)
            }
        }

        val preDraw = ViewTreeObserver.OnPreDrawListener {
            runCatching { follow() }
            true
        }
        decor.viewTreeObserver.addOnPreDrawListener(preDraw)
        decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                runCatching { decor.viewTreeObserver.removeOnPreDrawListener(preDraw) }
            }
        })
        for (delay in longArrayOf(120, 350, 800, 1500, 2500)) {
            decor.postDelayed({ runCatching { follow() } }, delay)
        }
    }

    private fun findAbout(decor: ViewGroup): TextView? {
        decor.findViewById<TextView>(ABOUT_VIEW_ID)?.let { return it }
        val targets = setOf("关于与帮助", "关于和帮助", "关于", "帮助")
        var found: TextView? = null
        fun walk(view: View) {
            if (found != null) return
            if (view is TextView) {
                val value = view.text?.toString()?.trim().orEmpty()
                if (targets.contains(value)) found = view
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(decor)
        return found
    }

    private fun currentTheme(context: Context): String = runCatching {
        val cls = Class.forName(THEME_CLASS)
        val field = cls.getDeclaredField("a")
        field.isAccessible = true
        val value = field.get(null) as? String
        if (value in THEME_MODES) value!! else "light"
    }.getOrDefault("light")

    private fun cycleTheme(context: Context) {
        val current = currentTheme(context)
        val index = THEME_MODES.indexOf(current).takeIf { it >= 0 } ?: 0
        applyTheme(context, THEME_MODES[(index + 1) % THEME_MODES.size])
    }

    private fun applyTheme(context: Context, mode: String): Boolean = runCatching {
        val helper = Class.forName(THEME_PROVIDER_HELPER)
        val save = helper.getMethod(
            "a",
            Context::class.java,
            String::class.java,
            String::class.java,
            Bundle::class.java,
        )
        val result = save.invoke(null, context, "theme_set", mode, null) as? Bundle
        if (result?.getBoolean("accepted") != true) return false
        Class.forName(THEME_CLASS).getMethod("j", Context::class.java).invoke(null, context)
        context.sendBroadcast(
            Intent("com.unifiedconnect.APPEARANCE_CHANGED").setPackage(context.packageName),
        )
        true
    }.getOrDefault(false)

    private class ThemeIconDrawable(private val mode: String, private val color: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            strokeCap = Paint.Cap.ROUND
            this.color = this@ThemeIconDrawable.color
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = this@ThemeIconDrawable.color
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            val scale = minOf(b.width(), b.height()) / 24f
            canvas.save()
            canvas.translate(b.exactCenterX(), b.exactCenterY())
            canvas.scale(scale, scale)
            when (mode) {
                "dark" -> drawMoon(canvas)
                "system" -> drawSystem(canvas)
                else -> drawSun(canvas)
            }
            canvas.restore()
        }

        private fun drawSun(canvas: Canvas) {
            paint.strokeWidth = 2.4f
            canvas.drawCircle(0f, 0f, 6.2f, paint)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                canvas.drawLine(
                    (Math.cos(a) * 10.0).toFloat(), (Math.sin(a) * 10.0).toFloat(),
                    (Math.cos(a) * 12.2).toFloat(), (Math.sin(a) * 12.2).toFloat(), paint,
                )
            }
        }

        private fun drawMoon(canvas: Canvas) {
            val outer = Path().apply { addCircle(0f, 0f, 9f, Path.Direction.CW) }
            val inner = Path().apply { addCircle(4.2f, -1.8f, 8f, Path.Direction.CW) }
            val moon = Path().apply { op(outer, inner, Path.Op.DIFFERENCE) }
            canvas.drawPath(moon, fillPaint)
        }

        private fun drawSystem(canvas: Canvas) {
            paint.strokeWidth = 2.2f
            val rect = RectF(-9f, -9f, 9f, 9f)
            canvas.drawArc(rect, 0f, 360f, false, paint)
            canvas.drawArc(rect, -90f, 180f, true, fillPaint)
            canvas.drawLine(0f, -9f, 0f, 9f, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            fillPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
