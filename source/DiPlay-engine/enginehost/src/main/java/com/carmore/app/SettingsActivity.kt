package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** CarMore-style settings page for the unified app. */
class SettingsActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private var showingQuality = false
    private var menuScroll = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = appTheme()
        window.statusBarColor = theme.background
        window.navigationBarColor = theme.background
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = FrameLayout(this).apply { setBackgroundColor(theme.background) }
        scroll = ScrollView(this).apply { isFillViewport = true }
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

        lastWireless = WirelessCarPlaySettings.read(this)
        menuScroll = savedInstanceState?.getInt("menu_scroll") ?: 0
        if (savedInstanceState?.getBoolean("quality") == true) showQuality() else showMenu()
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putBoolean("quality", showingQuality)
        out.putInt("menu_scroll", if (showingQuality) menuScroll else scroll.scrollY)
        super.onSaveInstanceState(out)
    }

    private fun showMenu() {
        showingQuality = false
        val theme = appTheme()
        content.removeAllViews()
        scroll.post { if (!showingQuality) scroll.scrollTo(0, menuScroll) }
        content.addView(title("设置", theme))
        content.addView(subtitle("CarMore 统一连接", theme))
        content.addView(space(SETTINGS_BLOCK_GAP_DP))

        content.addView(card("启动时进入", startupLabel(), theme) { chooseStartupMode() })
        content.addView(card("无线 CarPlay", wirelessLabel(), theme) {
            startActivity(Intent(this, WirelessSettingsActivity::class.java))
        })
        content.addView(card("显示比例", "图标和文字 ${CarPlayDisplayScale.read(this)}% · 重连后生效", theme) {
            chooseScale()
        })
        content.addView(card("画质调节", "CarPlay · ${CarPlayQuality.read(this).title} · 重连后生效", theme) {
            menuScroll = scroll.scrollY
            showQuality()
        })
        val reduction = NavigationDucking.read(this)
        content.addView(card("导航播报时压低音乐",
            "降低 $reduction%，剩 ${100 - reduction}%，播完恢复。仅限有线和无线 CarPlay 音乐，彻底断开再重连生效。",
            theme) { chooseNavigationDucking() })
        content.addView(card("连接教程", "查看 CarPlay / CarLife 连接步骤", theme) {
            startActivity(Intent(this, TutorialActivity::class.java))
        })
        content.addView(card("诊断与日志", "车机配置检查、会话日志与导出", theme) {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        })
        content.addView(card("许可与致谢", "DiPlay、第三方声明与源码", theme) {
            val version = packageManager.getPackageInfo(packageName, 0).versionName
            AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
                .setTitle("CarMore $version")
                .setMessage("CarPlay 引擎基于 DiPlay 和 xcertplay，采用 GPL-3.0。DiPlay 的部分界面来源于 AGPL-3.0 的 DiAuto。交付源码附有许可证和第三方声明。CarPlay 为 Apple 的商标。本项目由社区维护。")
                .setPositiveButton("了解 DiPlay") { _, _ ->
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/shihabal3amri/DiPlay")))
                    }
                }
                .setNegativeButton("关闭", null)
                .show()
        })
    }

    private fun title(text: String, theme: Theme): TextView = TextView(this).apply {
        this.text = text
        textSize = 28f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(theme.text)
        setPadding(0, 0, 0, dp(4))
    }

    private fun subtitle(text: String, theme: Theme): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(theme.secondary)
    }

    private fun space(dp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(dp))
    }

    private fun card(title: String, desc: String, theme: Theme, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(theme.surface)
                setStroke(dp(1), theme.outline)
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTextColor(theme.text)
            setTypeface(typeface, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = desc
            textSize = 13f
            setTextColor(theme.secondary)
            setPadding(0, dp(6), 0, 0)
        })
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        params.bottomMargin = dp(SETTINGS_BLOCK_GAP_DP)
        card.layoutParams = params
        return card
    }

    private fun startupLabel(): String = when (prefs().getString(KEY_STARTUP, "home")) {
        "apple" -> "苹果手机连接页面（点击选择）"
        "android" -> "安卓手机连接页面（点击选择）"
        else -> "CarMore 首页（点击选择）"
    }

    override fun onResume() {
        super.onResume()
        if (lastWireless != WirelessCarPlaySettings.read(this)) recreate()
    }

    private lateinit var lastWireless: WirelessCarPlaySettings

    private fun chooseStartupMode() {
        val modes = listOf("home", "apple", "android")
        val current = modes.indexOf(prefs().getString(KEY_STARTUP, "home")).coerceAtLeast(0)
        val apple = if (lastWireless.enabled) "苹果手机 · 插线优先，没插线用无线" else "苹果手机 · 等待 USB 连接"
        val labels = arrayOf("CarMore 首页", apple, "安卓手机 · CarLife")
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("启动时进入（下次启动生效）")
            .setSingleChoiceItems(labels, current) { dialog, index ->
                if (index != current) {
                    // A head unit can kill the process as soon as the settings window closes.
                    if (!prefs().edit().putString(KEY_STARTUP, modes[index]).commit()) {
                        // commit() also updates the in-memory map on a failed write.
                        prefs().edit().putString(KEY_STARTUP, modes[current]).apply()
                        (dialog as AlertDialog).listView.setItemChecked(current, true)
                        Toast.makeText(this, "启动选项没能保存，请重试。", Toast.LENGTH_LONG).show()
                        return@setSingleChoiceItems
                    }
                    menuScroll = scroll.scrollY
                    showMenu()
                }
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun wirelessLabel(): String = when {
        !lastWireless.enabled -> "未启用"
        lastWireless.useWifiDirect -> "已启用 · Wi-Fi 直连"
        else -> "已启用 · 车机热点"
    }

    private fun chooseScale() {
        val values = (80..140 step 10).toList()
        val labels = values.map { if (it == 100) "100%（标准）" else "$it%" }.toTypedArray()
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("图标和文字大小")
            .setSingleChoiceItems(labels, values.indexOf(CarPlayDisplayScale.read(this))) { dialog, index ->
                if (saveForReconnect { CarPlayDisplayScale.save(this, values[index]) }) {
                    dialog.dismiss()
                    menuScroll = scroll.scrollY
                    showMenu()
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun chooseNavigationDucking() {
        val options = NavigationDucking.options
        val selected = options.indexOf(NavigationDucking.read(this))
        val labels = options.map {
            when (it) {
                0 -> "0%（不压低）"
                100 -> "100%（静音）"
                else -> "$it%（剩 ${100 - it}%）"
            }
        }.toTypedArray()
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("音乐降低比例")
            .setSingleChoiceItems(labels, selected) { dialog, index ->
                if (index == selected || saveForReconnect { NavigationDucking.save(this, options[index]) }) {
                    dialog.dismiss()
                    menuScroll = scroll.scrollY
                    showMenu()
                } else {
                    (dialog as AlertDialog).listView.setItemChecked(selected, true)
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun showQuality() {
        showingQuality = true
        content.removeAllViews()
        val theme = appTheme()
        val selected = CarPlayQuality.read(this)
        content.addView(title("画质调节", theme))
        content.addView(subtitle("只影响 CarPlay。按屏幕比例适配，车机性能不足时会降低分辨率。选好后请彻底断开再重连。", theme))
        content.addView(space(SETTINGS_BLOCK_GAP_DP))
        CarPlayQuality.entries.forEach { option ->
            val chosen = option == selected
            content.addView(card(if (chosen) "已选 · ${option.title}" else option.title,
                option.hint, if (chosen) theme.copy(text = theme.accent, outline = theme.accent) else theme) {
                if (chosen || saveForReconnect { option.save(this) }) showMenu()
            })
        }
        scroll.scrollTo(0, 0)
    }

    @Deprecated("Legacy CarMore shell uses Activity")
    override fun onBackPressed() {
        if (showingQuality) showMenu() else super.onBackPressed()
    }

    private fun saveForReconnect(save: () -> Unit): Boolean {
        return try {
            save()
            android.widget.Toast.makeText(this, "已保存，彻底断开 CarPlay 后重连生效", android.widget.Toast.LENGTH_LONG).show()
            true
        } catch (_: java.io.IOException) {
            android.widget.Toast.makeText(this, "保存失败，请重试", android.widget.Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun prefs() = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        private const val SETTINGS_BLOCK_GAP_DP = 12
        private const val PREFS = "carmore_settings"
        private const val KEY_STARTUP = "startup_mode"
    }

    private fun appTheme(): Theme {
        if (SettingsTheme.isDark(this)) {
            return Theme(
                0xFF12151A.toInt(),
                0xFF1B2029.toInt(),
                0xFF5B8FD6.toInt(),
                0xFFE9EEF5.toInt(),
                0xFF9AA8BA.toInt(),
                0xFF3A4452.toInt(),
            )
        }
        return Theme()
    }

    private data class Theme(
        val background: Int = 0xFFE9EEF6.toInt(),
        val surface: Int = 0xFFF8FAFD.toInt(),
        val accent: Int = 0xFF245A9C.toInt(),
        val text: Int = 0xFF1C1C1E.toInt(),
        val secondary: Int = 0xFF5A6474.toInt(),
        val outline: Int = 0xFFA7B5C7.toInt(),
    )
}
