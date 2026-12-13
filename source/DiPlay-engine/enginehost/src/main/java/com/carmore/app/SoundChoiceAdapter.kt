package com.carmore.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Checkable
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import kotlin.math.roundToInt

/** OEM CheckedTextView can place the checkmark at the end of the first line.
 * Give the indicator its own column and let the list handle selection for the whole row. */
internal class SoundChoiceAdapter(
    private val theme: WirelessSettingsActivity.Palette,
    private val carBluetooth: Boolean,
) : BaseAdapter() {
    override fun getCount() = WirelessSound.entries.size
    override fun getItem(index: Int) = WirelessSound.entries[index]
    override fun getItemId(index: Int) = index.toLong()
    override fun getView(index: Int, reused: View?, parent: ViewGroup): View =
        (reused as? Choice ?: Choice(parent.context, theme)).apply { bind(getItem(index), carBluetooth) }

    private class Choice(context: Context, private val colors: WirelessSettingsActivity.Palette) :
        LinearLayout(context), Checkable {
        private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
        private fun shade(alpha: Int) = colors.accent and 0xffffff or (alpha shl 24)
        private val title = TextView(context).apply {
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        }
        private val detail = TextView(context).apply {
            textSize = 14f
            setTextColor(colors.secondary)
            setPadding(0, dp(3), 0, 0)
        }
        private val dot = RadioButton(context).apply {
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(0, 0, 0, 0)
            background = null
            buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(colors.accent, colors.secondary),
            )
        }
        private val fill = ColorDrawable()

        init {
            layoutParams = AbsListView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            minimumHeight = dp(74)
            setPaddingRelative(dp(24), dp(10), dp(20), dp(10))
            background = RippleDrawable(ColorStateList.valueOf(shade(32)), fill, null)
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                setPaddingRelative(0, 0, dp(12), 0)
                addView(title, MATCH_PARENT, WRAP_CONTENT)
                addView(detail, MATCH_PARENT, WRAP_CONTENT)
            }, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(dot, dp(32), dp(40))
        }

        fun bind(mode: WirelessSound, carBluetooth: Boolean) {
            title.text = if (mode == WirelessSound.BLUETOOTH) "仅蓝牙（试用）" else mode.title
            detail.text = when (mode) {
                WirelessSound.ENHANCED -> if (carBluetooth) "已选原车蓝牙，关闭后优先用 CarPlay" else "优先用 CarPlay 播放音乐，支持缓冲"
                WirelessSound.STANDARD -> "连接时为音乐预留播放权"
                WirelessSound.BLUETOOTH -> "关闭 CarPlay 声音，可能影响导航和通话"
            }
            contentDescription = "${title.text}，${detail.text}"
            setChecked(false)
        }

        override fun isChecked() = dot.isChecked
        override fun setChecked(checked: Boolean) {
            dot.isChecked = checked
            title.setTextColor(if (checked) colors.accent else colors.text)
            fill.color = if (checked) shade(22) else 0
        }
        override fun toggle() = setChecked(!isChecked)
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = RadioButton::class.java.name
            info.isCheckable = true
            info.isChecked = isChecked
        }
    }
}
