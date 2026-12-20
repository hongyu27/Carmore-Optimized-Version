package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

private const val ACTION_HEIGHT_DP = 60
private const val ACTION_INSET_DP = 4
private const val ACTION_PADDING_DP = 10
private const val MENU_PADDING_DP = 8

/** The themed dialog can be narrower than the activity, especially with system bars. */
private class ProjectionActions(context: Context) : LinearLayout(context) {
    init { isBaselineAligned = false }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val slot = MeasureSpec.getSize(widthSpec) / childCount
        val fits = (0 until childCount).all {
            val button = getChildAt(it) as Button
            button.paint.measureText(button.text.toString()) + button.compoundPaddingLeft +
                button.compoundPaddingRight <= slot
        }
        val direction = if (fits) HORIZONTAL else VERTICAL
        if (direction != orientation) {
            orientation = direction
            // As in the platform's stacked button bar, keep the primary action first
            // and the destructive one last when scrolling is needed.
            for (index in childCount - 2 downTo 0) bringChildToFront(getChildAt(index))
            for (index in 0 until childCount) {
                val params = getChildAt(index).layoutParams as LayoutParams
                params.width = if (fits) 0 else MATCH_PARENT
                params.weight = if (fits) 1f else 0f
            }
        }
        super.onMeasure(widthSpec, heightSpec)
    }
}

internal fun Activity.showProjectionMenu(
    connected: Boolean,
    disconnect: () -> Unit,
    hold: () -> Unit,
    dismissed: () -> Unit,
): AlertDialog {
    val dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
        .setOnDismissListener { dismissed() }
        .create()
    val theme = dialog.context
    fun dp(value: Int) = (value * theme.resources.displayMetrics.density).roundToInt()
    val pad = dp(MENU_PADDING_DP)
    val actions = ProjectionActions(theme)
    var selected = false
    fun action(label: String, accent: Int, filled: Boolean = false, onClick: () -> Unit) {
        val ink = 0xff101820.toInt()
        fun face(solid: Boolean) = InsetDrawable(GradientDrawable().apply {
            cornerRadius = dp(ACTION_HEIGHT_DP / 4).toFloat()
            setColor(if (solid) accent else 0)
            setStroke(dp(1).coerceAtLeast(1), accent)
        }, dp(ACTION_INSET_DP))
        val states = arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf(android.R.attr.state_focused), intArrayOf())
        val normal = if (filled) ink else accent
        val active = if (filled) accent else ink
        actions.addView(Button(theme).apply {
            text = label
            textSize = 16f
            gravity = Gravity.CENTER
            setSingleLine(false)
            ellipsize = null
            setAllCaps(false)
            backgroundTintList = null
            stateListAnimator = null
            background = StateListDrawable().apply {
                for (i in states.indices) addState(states[i], face(if (i == states.lastIndex) filled else !filled))
            }
            setTextColor(ColorStateList(states, intArrayOf(active, active, normal)))
            minimumHeight = dp(ACTION_HEIGHT_DP)
            val inset = dp(ACTION_PADDING_DP)
            setPadding(inset, inset, inset, inset)
            setOnClickListener {
                if (selected || !dialog.isShowing || isFinishing || isDestroyed) return@setOnClickListener
                selected = true
                try {
                    onClick()
                } finally {
                    dialog.dismiss()
                }
            }
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }
    action("彻底断开", 0xffffb4a8.toInt(), onClick = disconnect)
    action("取消", 0xffe0e6ee.toInt()) {}
    if (connected) action("后台保持", 0xff9ccaff.toInt(), filled = true, onClick = hold)

    // With enlarged text on short displays even the button bar may exceed the window.
    val content = LinearLayout(theme).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad, pad, pad)
        addView(TextView(theme).apply {
            text = if (connected) "断开 CarPlay 将停止自动重连。" else "断开 CarPlay 并停止自动重连？"
            textSize = 16f
            setTextColor(0xffffffff.toInt())
            setPadding(dp(ACTION_INSET_DP), 0, dp(ACTION_INSET_DP), pad)
        }, MATCH_PARENT, WRAP_CONTENT)
        addView(actions, MATCH_PARENT, WRAP_CONTENT)
    }
    dialog.setView(ScrollView(theme).apply { addView(content, MATCH_PARENT, WRAP_CONTENT) })
    dialog.show()
    return dialog
}
