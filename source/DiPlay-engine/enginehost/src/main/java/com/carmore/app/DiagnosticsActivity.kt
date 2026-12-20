package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.IOException

/** Second-level diagnostics menu: all log switches live here, with an explicit save action. */
class DiagnosticsActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var sessionSwitch: Switch
    private lateinit var root: FrameLayout
    private lateinit var menu: ScrollView
    internal lateinit var checks: HeadUnitCheckSession
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SettingsTheme.isDark(this)
        val bg = if (dark) 0xFF12151A.toInt() else 0xFFE9EEF6.toInt()
        val surface = if (dark) 0xFF1B2029.toInt() else 0xFFF8FAFD.toInt()
        val text = if (dark) 0xFFE9EEF5.toInt() else 0xFF1C1C1E.toInt()
        val secondary = if (dark) 0xFF9AA8BA.toInt() else 0xFF5A6474.toInt()
        val accent = if (dark) 0xFF5B8FD6.toInt() else 0xFF245A9C.toInt()
        val outline = if (dark) 0xFF3A4452.toInt() else 0xFFA7B5C7.toInt()

        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (!dark) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        root = FrameLayout(this).apply { setBackgroundColor(bg) }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        menu = scroll
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(40))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        content.addView(TextView(this).apply {
            this.text = "诊断与日志"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(text)
        })
        val config = resources.configuration
        val stacked = config.screenWidthDp < 520 * config.fontScale.coerceAtLeast(1f)
        val actions = LinearLayout(this).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        for (page in CheckPage.entries) {
            val params = if (stacked) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -1, 1f)
            if (actions.childCount > 0) {
                if (stacked) params.topMargin = dp(10) else params.marginStart = dp(12)
            }
            actions.addView(Button(this).apply {
                this.text = page.title
                isAllCaps = false
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (dark) bg else 0xFFFFFFFF.toInt())
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(accent)
                }
                minimumHeight = dp(54)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener { checks.start(page) }
            }, params)
        }
        content.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        content.addView(TextView(this).apply {
            this.text = "查解码器和低延迟音频，点「车机配置检查」。安卓手机连不上，点「CarLife 连接检查」查看 USB 授权、网络和画面支持。检查不改设置，不自动保存。"
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, dp(8), 0, dp(20))
        })

        sessionSwitch = switchRow("会话日志", "记录 CarPlay 连接和资源使用情况。CarLife 日志请在安卓手机页面的「Help」里保存。",
            CarPlayDiagnostics.enabled(this), surface, text, secondary, outline)
        sessionSwitch.setOnCheckedChangeListener { _, checked ->
            try {
                CarPlayDiagnostics.setEnabled(this, checked)
            } catch (_: IOException) {
                Toast.makeText(this, "无法保存日志设置，请重试", Toast.LENGTH_SHORT).show()
                recreate()
            }
        }

        content.addView(Button(this).apply {
            this.text = "导出 CarPlay 诊断日志"
            isAllCaps = false
            textSize = 16f
            setTextColor(accent)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(surface)
                setStroke(dp(1), accent)
            }
            setPadding(dp(20), dp(12), dp(20), dp(12))
            minimumHeight = dp(52)
            setOnClickListener { confirmExport() }
        })
        checks = lastNonConfigurationInstance as? HeadUnitCheckSession ?: HeadUnitCheckSession(applicationContext)
        checks.changed = { if (!isFinishing && !isDestroyed) showCheck() }
        showCheck()
    }

    private fun showCheck() {
        if (root.childCount > 1) root.removeViewAt(1)
        menu.visibility = if (checks.visible) View.GONE else View.VISIBLE
        if (!checks.visible) return
        val preview = HeadUnitReportView(this, checks, { checks.back() }, { checks.start(checks.page) }, ::pickDestination)
        root.addView(preview)
        preview.setOnScrollChangeListener { _, _, y, _, _ -> checks.scrollY = y }
        val y = checks.scrollY
        if (y > 0) preview.post { if (preview.parent == root) preview.scrollTo(0, y) }
    }

    private fun pickDestination() {
        val report = checks.pick() ?: return
        val picker = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TITLE, "CarMore-${checks.page.fileTag}-${report.capturedAt}.txt")
        if (runCatching { startActivityForResult(picker, REQUEST_CHECK) }.isFailure)
            checks.finishPicker(null, "车机未提供系统文件保存器，请重试。")
    }

    @Deprecated("Legacy CarMore shell uses Activity")
    override fun onBackPressed() {
        if (checks.visible) checks.back() else super.onBackPressed()
    }

    override fun onRetainNonConfigurationInstance(): Any = checks

    override fun onDestroy() {
        checks.changed = null
        if (!isChangingConfigurations) checks.close()
        super.onDestroy()
    }

    private fun confirmExport() {
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("导出诊断日志？")
            .setMessage("保存连接阶段、重连时间和内存采样，供复现问题时使用。")
            .setPositiveButton("选择保存位置") { _, _ ->
                val picker = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TITLE, "CarMore-CarPlay-${System.currentTimeMillis()}.txt")
                if (runCatching { startActivityForResult(picker, REQUEST_EXPORT) }.isFailure) {
                    Toast.makeText(this, "车机未提供系统文件保存器。", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CHECK) {
            if (resultCode != RESULT_OK) checks.finishPicker(null)
            else checks.finishPicker(data?.data, "保存失败，请重试。")
            return
        }
        if (requestCode != REQUEST_EXPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Thread({
            val result = runCatching {
                contentResolver.openOutputStream(uri)?.use { CarPlayDiagnostics.export(applicationContext, it) }
                    ?: throw IOException("No export output")
            }
            runOnUiThread {
                Toast.makeText(this, if (result.isSuccess) "日志已保存" else "日志保存失败，请重试",
                    Toast.LENGTH_SHORT).show()
            }
        }, "carmore-log-export").start()
    }

    private fun switchRow(
        title: String,
        desc: String,
        checked: Boolean,
        surface: Int,
        text: Int,
        secondary: Int,
        outline: Int,
    ): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(surface)
                setStroke(dp(1), outline)
            }
        }
        row.addView(TextView(this).apply {
            this.text = title
            textSize = 17f
            setTextColor(text)
            setTypeface(typeface, Typeface.BOLD)
        })
        row.addView(TextView(this).apply {
            this.text = desc
            textSize = 12f
            setTextColor(secondary)
        })
        val switch = Switch(this).apply {
            isChecked = checked
            minimumHeight = dp(48)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        row.addView(switch)
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        params.bottomMargin = dp(12)
        row.layoutParams = params
        content.addView(row)
        return switch
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQUEST_EXPORT = 82
        const val REQUEST_CHECK = 83
    }
}

internal enum class CheckPage(val title: String, val fileTag: String, val scan: (Context) -> HeadUnitReport) {
    HEAD_UNIT("车机配置检查", "Check", HeadUnitCheck::scan),
    CARLIFE("CarLife 连接检查", "CarLife", CarLifeCheck::scan),
}

/** Only retains the application, work and preview across a configuration change. */
internal class HeadUnitCheckSession(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    private var picking = false
    private var closed = false
    var changed: (() -> Unit)? = null
    var scrollY = 0
    var report: HeadUnitReport? = null
        private set
    var message = ""
        private set
    var scanning = false
        private set
    val busy get() = worker != null || picking
    val visible get() = scanning || report != null || message.isNotEmpty()

    var page = CheckPage.HEAD_UNIT
        private set

    fun start(target: CheckPage = CheckPage.HEAD_UNIT, scan: (Context) -> HeadUnitReport = target.scan) {
        if (busy || closed) return
        if (page != target) {
            report = null
            scrollY = 0
        }
        page = target
        scanning = true
        message = ""
        run("carmore-check", { scan(app) }) { result ->
            scanning = false
            if (result.isSuccess) {
                report = result.getOrThrow()
                scrollY = 0
            } else message = if (report == null) "检查失败，请重试。" else "检查失败，仍显示上次的结果。"
        }
    }

    fun pick(): HeadUnitReport? {
        if (busy || closed) return null
        val snapshot = report ?: return null
        picking = true
        message = ""
        changed?.invoke()
        return snapshot
    }

    fun finishPicker(uri: Uri?, error: String = "") {
        if (!picking || closed) return
        picking = false
        val snapshot = report ?: return
        if (uri == null || uri.scheme != "content") {
            message = error
            changed?.invoke()
            return
        }
        message = "正在保存…"
        run("carmore-check-export", {
            val bytes = snapshot.toText().toByteArray(Charsets.UTF_8)
            val stream = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
            stream.use { it.write(bytes) }
        }) { message = if (it.isSuccess) "检查结果已保存。" else "保存失败，请重试。" }
    }

    private fun <T> run(name: String, work: () -> T, done: (Result<T>) -> Unit) {
        val task = Thread({
            val self = Thread.currentThread()
            val result = runCatching(work)
            main.post {
                if (!closed && worker === self) {
                    worker = null
                    done(result)
                    changed?.invoke()
                }
            }
        }, name)
        worker = task
        task.start()
        changed?.invoke()
    }

    fun back() {
        if (busy && !scanning) return
        if (scanning) {
            worker?.interrupt()
            worker = null
            scanning = false
        } else report = null
        message = ""
        scrollY = 0
        changed?.invoke()
    }

    fun close() {
        closed = true
        if (scanning) worker?.interrupt()
        worker = null
        report = null
    }
}
