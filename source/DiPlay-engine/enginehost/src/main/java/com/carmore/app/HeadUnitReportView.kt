package com.carmore.app

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** The report is an in-memory preview. The system document picker is the only way to save it. */
internal class HeadUnitReportView(
    context: Context,
    state: HeadUnitCheckSession,
    back: () -> Unit,
    refresh: () -> Unit,
    save: () -> Unit,
) : ScrollView(context) {
    private val dark = SettingsTheme.isDark(context)
    private val ink = if (dark) 0xffedf2fa.toInt() else 0xff192637.toInt()
    private val muted = if (dark) 0xffadbccf.toInt() else 0xff52637a.toInt()
    private val accent = if (dark) 0xff9ec8ff.toInt() else 0xff235b9b.toInt()
    private val line = if (dark) 0xff354254.toInt() else 0xffdce4ee.toInt()
    private val surface = if (dark) 0xff1b222e.toInt() else 0xfffafcff.toInt()
    private val widthDp = resources.configuration.screenWidthDp
    private val scale = resources.configuration.fontScale.coerceAtLeast(1f)
    private val wide = widthDp >= 860 && widthDp >= 750 * scale
    private val narrow = widthDp < 460 * scale
    private val gap = dp(12)
    private val edge = if (narrow) gap else dp(22)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun group(vertical: Boolean) = LinearLayout(context).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        isBaselineAligned = false
    }
    private fun label(value: String, size: Int, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun shape(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
        if (color == surface) setStroke(dp(1), line)
    }
    private fun action(title: String, enabled: Boolean, primary: Boolean = false, click: () -> Unit) =
        Button(context).apply {
            text = title
            isAllCaps = false
            textSize = 15f
            minimumHeight = dp(48)
            minWidth = 0
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = shape(if (primary) accent else surface)
            setTextColor(if (!primary) accent else if (dark) 0xff112139.toInt() else 0xffffffff.toInt())
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.55f
            setOnClickListener { if (isEnabled) click() }
        }

    init {
        isFillViewport = true
        val carLife = state.page == CheckPage.CARLIFE
        contentDescription = state.page.title + "预览"
        val body = group(true)
        body.setPadding(edge, gap, edge, edge)
        addView(body, MATCH_PARENT, WRAP_CONTENT)
        val header = group(false).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(action(if (state.scanning) "取消" else "返回", !state.busy || state.scanning, click = back),
            LinearLayout.LayoutParams(dp(72), WRAP_CONTENT))
        header.addView(label(state.page.title, 21, ink, true).apply { setPaddingRelative(gap, 0, 0, 0) },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        body.addView(header)
        val report = state.report
        if (state.scanning) {
            body.addView(ProgressBar(context), LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(44)
            })
            body.addView(label(if (carLife) "正在检查 CarLife 连接条件…" else "正在读取车机配置…", 16, muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, gap, 0, 0)
            })
        } else {
            val actions = group(false)
            actions.addView(action("重新检查", !state.busy, click = refresh),
                LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            if (report != null) actions.addView(action(if (carLife) "导出结果" else "导出配置", !state.busy, true, save),
                LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = gap })
            if (widthDp >= 700 * scale) header.addView(actions, dp(280), WRAP_CONTENT)
            else body.addView(actions, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = gap })
            if (state.message.isNotEmpty()) body.addView(label(state.message, 15, accent, true).apply {
                setPadding(0, gap, 0, 0)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
            if (report != null) {
                val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(report.capturedAt))
                val note = if (carLife) "只检查当前环境。插拔数据线后请点「重新检查」。授权不代表已投屏。"
                    else "只导出本页内容，含车机型号，不含原始日志。分享前请核对。"
                body.addView(label("$date  ·  $note", 13, muted)
                    .apply { setPadding(0, gap, 0, 0) })
                val columns = group(false)
                body.addView(columns)
                val lanes = List(if (wide) 2 else 1) { index ->
                    group(true).also {
                        columns.addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                            if (index != 0) marginStart = gap
                        })
                    }
                }
                report.sections.forEachIndexed { index, section ->
                    lanes[index % lanes.size].addView(sectionCard(section),
                        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = gap })
                }
            }
        }
    }

    private fun sectionCard(section: HeadUnitSection) = group(true).apply {
        background = shape(surface)
        setPadding(gap, gap, gap, dp(6))
        addView(label(section.title, 16, accent, true).apply { setPadding(0, 0, 0, dp(6)) })
        for ((key, value) in section.rows) {
            addView(View(context).apply { setBackgroundColor(line) }, MATCH_PARENT, dp(1))
            val row = group(narrow)
            row.setPadding(0, dp(7), 0, dp(7))
            val name = label(key, 13, muted)
            val result = label(value, 14, ink)
            if (narrow) {
                row.addView(name)
                row.addView(result)
            } else {
                row.addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.36f))
                row.addView(result, LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.64f).apply { marginStart = gap })
            }
            addView(row)
        }
    }
}
