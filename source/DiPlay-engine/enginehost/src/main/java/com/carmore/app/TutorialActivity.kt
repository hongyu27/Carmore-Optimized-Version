package com.carmore.app

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** CarMore-style connection guide for CarPlay and CarLife. */
class TutorialActivity : Activity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = appTheme()
        window.statusBarColor = theme.background
        window.navigationBarColor = theme.background
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = FrameLayout(this).apply { setBackgroundColor(theme.background) }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(40))
        }
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)

        content.addView(title("连接教程", theme))
        content.addView(space(12))
        content.addView(section("CarPlay（苹果手机）—— 有线", theme, listOf(
            "1. 用苹果原装或 MFI 认证数据线，插到车机的 USB 数据口（不是充电口）。",
            "2. 打开 CarMore，点击“苹果手机”。",
            "3. 首次连接时，按提示允许“录音”和“VPN 连接”。",
            "4. iPhone 如弹出“允许 CarPlay 配件”，点允许；连接成功后车机显示 CarPlay 画面。",
        )))
        content.addView(space(12))
        content.addView(section("无线 CarPlay · 车机热点", theme, listOf(
            "1. 打开 iPhone 的蓝牙和 Wi-Fi，在车机蓝牙设置中配对。",
            "2. 在设置中启用无线 CarPlay，选「车机热点」。如需授权，允许修改系统设置后返回。读取失败时填写系统热点名称和密码。",
            "3. 拔掉 USB，在首页点击「苹果手机」。以后车机重启再打开 CarMore，会按所选方式准备网络。若有多台 iPhone，请先选择首选设备。",
        )))
        content.addView(space(12))
        content.addView(section("无线 CarPlay · Wi-Fi 直连", theme, listOf(
            "1. 选「Wi-Fi 直连」，等车机打开 Wi-Fi。按提示允许附近设备或定位权限。",
            "2. 保持无线网络和蓝牙开启，从「苹果手机」连接。车机不支持直连时可换用车机热点。",
        )))
        content.addView(space(12))
        content.addView(section("无线 CarPlay · 用 CarPlay 听歌", theme, listOf(
            "1. 停车后进入「设置 → 无线 CarPlay」。默认选「CarPlay 增强」，关闭「用原车蓝牙播放」时优先用 CarPlay。",
            "2. 改过设置后，选「彻底断开」再重连。等投屏画面出现后再点播放。",
            "3. 如果音乐仍走蓝牙或手机外放，打开 iPhone 控制中心，查看声音输出。有「CarPlay」时可手动选择。",
        )))
        content.addView(space(12))
        content.addView(section("无线 CarPlay · 播放后马上暂停", theme, listOf(
            "1. 停车后可在「设置 → 无线 CarPlay」单独打开「用原车蓝牙播放」，不用改「声音输出」。选「彻底断开」再重连。",
            "2. 在 iPhone 上把声音输出选为原车蓝牙，等投屏画面出现后再点播放。如仍然暂停，先在原车「蓝牙音乐」里播放，再回 CarPlay。",
        )))
        content.addView(space(12))
        content.addView(section("CarLife（安卓手机）", theme, listOf(
            "1. 在安卓手机安装并打开 CarLife 应用。",
            "2. 用数据线连接车机 USB 数据口。",
            "3. 打开 CarMore，点击“安卓手机”。",
            "4. 手机端允许 USB 调试/投屏权限，等待 CarLife 画面。",
        )))
        content.addView(space(20))
        content.addView(hint("连接失败时请记下屏幕提示。需要复现时，先在「设置 → 诊断与日志」开启会话日志，连接失败后再导出。", theme))
    }

    private fun title(text: String, theme: Theme): TextView = TextView(this).apply {
        this.text = text
        textSize = 28f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(theme.text)
    }

    private fun space(dp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(dp))
    }

    private fun section(title: String, theme: Theme, lines: List<String>): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(theme.surface)
                setStroke(dp(1), theme.outline)
            }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTextColor(theme.accent)
            setTypeface(typeface, Typeface.BOLD)
        })
        for (line in lines) {
            card.addView(TextView(this).apply {
                text = line
                textSize = 14f
                setTextColor(theme.text)
                setPadding(0, dp(8), 0, 0)
            })
        }
        return card
    }

    private fun hint(text: String, theme: Theme): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(theme.secondary)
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class Theme(
        val background: Int = 0xFFE9EEF6.toInt(),
        val surface: Int = 0xFFF8FAFD.toInt(),
        val accent: Int = 0xFF245A9C.toInt(),
        val text: Int = 0xFF1C1C1E.toInt(),
        val secondary: Int = 0xFF5A6474.toInt(),
        val outline: Int = 0xFFA7B5C7.toInt(),
    )

    companion object {
        private const val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
    }
}
