package com.carmore.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "zh-rCN", manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R34MenuTest {
    private fun children(v: View): List<View> = if (v is ViewGroup)
        listOf(v) + (0 until v.childCount).flatMap { children(v.getChildAt(it)) } else listOf(v)

    @Test fun compactMenu() = checkMenu(360, 2, 1.3f)
    @Test fun fullMenu() = checkMenu(1024, 1, 1.5f)

    @Test fun compactProjectionMenu() = checkProjectionMenu(360, 2, 1.3f)
    @Test fun fullProjectionMenu() = checkProjectionMenu(1024, 1, 1.5f)

    private fun checkProjectionMenu(widthDp: Int, density: Int, scale: Float) {
        val dpi = if (density == 2) "xhdpi" else "mdpi"
        RuntimeEnvironment.setQualifiers("zh-rCN-w${widthDp}dp-h600dp-$dpi")
        val res = RuntimeEnvironment.getApplication().resources
        val restore = Configuration(res.configuration)
        res.updateConfiguration(Configuration(restore).apply { fontScale = scale }, res.displayMetrics)
        val controller = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val activity = controller.get()
        val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun checkChoices(connected: Boolean, expected: List<String>, screenshot: String) {
            for ((index, choice) in expected.withIndex()) {
                val actions = mutableListOf<String>()
                var dismissals = 0
                val dialog = activity.showProjectionMenu(connected,
                    disconnect = { actions.add("彻底断开") },
                    hold = { actions.add("后台保持") },
                    dismissed = { dismissals++ })
                main.idle()
                val root = dialog.window!!.decorView
                val views = children(root)
                assertFalse(views.filterIsInstance<TextView>().any { it.text.contains("用原车蓝牙播放") })
                val buttons = views.filterIsInstance<android.widget.Button>().filter { it.isShown }
                assertEquals(expected.sorted(), buttons.map { it.text.toString() }.sorted())
                if (index == 0) {
                    capture(root, minOf(widthDp, 540) * density, screenshot)
                    assertTrue(root.height in 1..(600 * density))
                }
                val button = buttons.single { it.text.toString() == choice }
                assertTrue(button.isEnabled && button.isClickable)
                assertTrue(button.performClick())
                main.idle()
                assertFalse(dialog.isShowing)
                assertEquals(1, dismissals)
                assertEquals(if (choice == "取消") emptyList() else listOf(choice), actions)
            }
        }
        try {
            checkChoices(true, listOf("后台保持", "取消", "彻底断开"), "projection-$widthDp")
            checkChoices(false, listOf("取消", "彻底断开"), "projection-waiting-$widthDp")
        } finally {
            controller.pause().stop().destroy()
            res.updateConfiguration(restore, res.displayMetrics)
        }
    }

    private fun checkMenu(widthDp: Int, density: Int, scale: Float) {
        val width = widthDp * density
        val dpi = if (density == 2) "xhdpi" else "mdpi"
        RuntimeEnvironment.setQualifiers("zh-rCN-w${widthDp}dp-h600dp-$dpi")
        val app = RuntimeEnvironment.getApplication()
        val res = app.resources
        val restore = Configuration(res.configuration)
        res.updateConfiguration(Configuration(restore).apply { fontScale = scale }, res.displayMetrics)
        CarPlayDisplayScale.save(app, 110)
        try {
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            val body = children(activity.findViewById(android.R.id.content)).filterIsInstance<LinearLayout>()
                .first { it.childCount >= 7 }
            fun cards() = (0 until body.childCount).map { body.getChildAt(it) }
                .filterIsInstance<LinearLayout>().filter { it.isClickable }
            fun names() = cards().map { (it.getChildAt(0) as TextView).text.toString() }
            val menu = listOf("启动时进入", "无线 CarPlay", "显示比例", "画质调节", "导航播报时压低音乐", "连接教程", "诊断与日志", "许可与致谢")
            assertEquals(menu, names())
            capture(body, width, "settings-$widthDp")
            cards()[0].performClick()
            val startup = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals(3, startup.listView.count)
            assertEquals(0, startup.listView.checkedItemPosition)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            startup.listView.scrollIndicators = 0
            capture(startup.listView, width - 64 * density, "startup-$widthDp")
            startup.listView.performItemClick(null, 1, 1L)
            assertEquals("apple", activity.getSharedPreferences("carmore_settings", 0).getString("startup_mode", null))
            assertNull(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
            cards()[0].performClick()
            val second = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals(1, second.listView.checkedItemPosition)
            second.cancel()
            assertEquals(menu, names())
            cards()[3].performClick()
            assertEquals(5, cards().size)
            assertTrue(names().first().contains("已选"))
            capture(body, width, "quality-$widthDp")
            fun fpsButton(label: String) = children(body).filterIsInstance<android.widget.Button>()
                .single { it.text.toString() == label }
            val standard = fpsButton("30 帧（默认）")
            val high = fpsButton("60 帧")
            assertTrue(standard.isSelected && !high.isSelected)
            assertTrue(high.performClick())
            val cancel = ShadowAlertDialog.getLatestAlertDialog()
            assertTrue(cancel.isShowing)
            cancel.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick()
            val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            main.idle()
            assertTrue(standard.isSelected && !high.isSelected)
            assertEquals(30, CarPlayFrameRate.read(activity))
            high.performClick()
            val confirm = ShadowAlertDialog.getLatestAlertDialog()
            confirm.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
            main.idle()
            assertTrue(high.isSelected && !standard.isSelected)
            assertEquals(60, CarPlayFrameRate.read(activity))
            assertEquals(CarPlayQuality.AUTO, CarPlayQuality.read(activity))
            assertEquals(110, CarPlayDisplayScale.read(activity))
            assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("重连生效"))
            assertNull(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
            cards()[3].performClick()
            assertEquals(CarPlayQuality.HD, CarPlayQuality.read(activity))
            assertEquals(110, CarPlayDisplayScale.read(activity))
            assertEquals(menu, names())
            assertTrue((cards()[3].getChildAt(1) as TextView).text.contains("60 帧"))
            cards()[3].performClick()
            assertTrue(names()[3].contains("已选"))
            assertTrue(fpsButton("60 帧").isSelected)
            fpsButton("30 帧（默认）").performClick()
            assertTrue(fpsButton("30 帧（默认）").isSelected)
            assertEquals(30, CarPlayFrameRate.read(activity))
            assertEquals(CarPlayQuality.HD, CarPlayQuality.read(activity))
            assertNull(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
            activity.onBackPressed()
            assertEquals(menu, names())
            assertTrue((cards()[3].getChildAt(1) as TextView).text.contains("30 帧"))
            cards()[2].performClick()
            val dialog = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals(7, dialog.listView.count)
            dialog.listView.performItemClick(null, 6, 6L)
            assertEquals(140, CarPlayDisplayScale.read(activity))
            assertEquals(CarPlayQuality.HD, CarPlayQuality.read(activity))
            controller.pause().stop().destroy()
        } finally {
            res.updateConfiguration(restore, res.displayMetrics)
        }
    }

    private fun capture(view: View, width: Int, name: String) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            if (view is android.widget.ListView) View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.AT_MOST)
            else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, width, view.measuredHeight)
        if (view is android.widget.ListView) assertEquals(view.count, view.childCount)
        for (label in children(view).filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE && it.text.isNotEmpty() }) {
            assertTrue(label.width > 0 && label.height > 0)
            assertTrue(label.layout.getEllipsisCount(label.lineCount - 1) == 0)
        }
        val bitmap = Bitmap.createBitmap(width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xffe9eef6.toInt())
        view.draw(canvas)
        File("build/reports/r34").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
