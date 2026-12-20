package com.carmore.app

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/** A single waiting panel. The video and its input layer always retain the full window. */
internal class ProjectionStatus(context: Context) : LinearLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val gutter = dp(12)
    private val maxWidth = dp(540)
    private val accent = 0xff9ccaff.toInt()
    private var headingText = ""
    private var compact = false
    private val title = TextView(context).apply {
        textSize = 18f
        setTextColor(accent)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    val message = TextView(context).apply {
        textSize = 17f
        setTextColor(0xfff4f8fb.toInt())
        setPadding(0, dp(6), 0, 0)
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    val log = TextView(context).apply {
        setTextColor(0xffb9cbd9.toInt())
        typeface = Typeface.MONOSPACE
        textSize = 11f
        setPadding(0, dp(8), 0, 0)
        visibility = GONE
    }
    val scroll = ScrollView(context).apply {
        // A fixed bar signals that a long reason continues below the fold.
        isScrollbarFadingEnabled = false
        scrollBarStyle = SCROLLBARS_INSIDE_INSET
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(title, MATCH_PARENT, WRAP_CONTENT)
            addView(message, MATCH_PARENT, WRAP_CONTENT)
            addView(log, MATCH_PARENT, WRAP_CONTENT)
        }, MATCH_PARENT, WRAP_CONTENT)
    }
    val retry = Button(context).apply {
        text = "重新连接"
        textSize = 17f
        setTextColor(0xff101820.toInt())
        setSingleLine(false)
        ellipsize = null
        backgroundTintList = null
        minHeight = dp(52)
        setPadding(gutter, dp(6), gutter, dp(6))
        fun fill(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(14).toFloat()
        }
        stateListAnimator = null
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), fill(0xff68a4e4.toInt()))
            addState(intArrayOf(android.R.attr.state_focused), fill(0xffc8e3ff.toInt()))
            addState(intArrayOf(), fill(accent))
        }
        visibility = GONE
    }

    init {
        orientation = VERTICAL
        layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(gutter, dp(8), gutter, dp(8))
        }
        setPadding(dp(18), gutter, dp(18), gutter)
        background = GradientDrawable().apply {
            setColor(0xff14212c.toInt())
            setStroke(dp(1).coerceAtLeast(1), 0xff405567.toInt())
            cornerRadius = dp(20).toFloat()
        }
        addView(scroll, LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        addView(retry, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        present("CarPlay", "正在初始化…")
    }

    fun setRetryAction(onRetry: () -> Unit) {
        fun retryIfShown() {
            if (visibility == VISIBLE && retry.visibility == VISIBLE) onRetry()
        }
        message.setOnClickListener { retryIfShown() }
        retry.setOnClickListener { retryIfShown() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.AT_MOST)
            MeasureSpec.makeMeasureSpec(minOf(maxWidth, MeasureSpec.getSize(widthMeasureSpec)), MeasureSpec.EXACTLY)
        else widthMeasureSpec
        val short = MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED &&
            MeasureSpec.getSize(heightMeasureSpec) < dp(200)
        if (compact != short) {
            compact = short
            val side = if (short) gutter else dp(18)
            val vertical = if (short) dp(6) else gutter
            setPadding(side, vertical, side, vertical)
            title.textSize = if (short) 15f else 18f
            message.textSize = if (short) 16f else 17f
            message.setPadding(0, if (short) dp(2) else dp(6), 0, 0)
        }
        // Leave the reason and the retry action visible even with very large type.
        val room = MeasureSpec.getSize(width) - paddingLeft - paddingRight
        val label = if (room > 0 && title.paint.measureText(headingText) > room)
            headingText.substringAfter(" · ") else headingText
        if (title.text != label) title.text = label
        super.onMeasure(width, heightMeasureSpec)
    }

    fun present(heading: String, body: String, retryable: Boolean = false) {
        if (visibility != VISIBLE) return
        if (headingText != heading || (retry.visibility == VISIBLE) != retryable) scroll.scrollTo(0, 0)
        if (headingText != heading) {
            headingText = heading
            title.contentDescription = heading
            requestLayout()
        }
        if (message.text != body) message.text = body
        retry.visibility = if (retryable) VISIBLE else GONE
    }

    fun pictureReady() {
        // The first tap belongs to the phone, even before the next measure pass.
        visibility = GONE
        log.visibility = GONE
        retry.visibility = GONE
    }
}
