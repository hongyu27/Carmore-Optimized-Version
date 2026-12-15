package com.carmore.app

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import n8
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R43DiagnosticsUiTest {
    @After fun resetTheme() { n8.a = "light" }

    private fun sample() = HeadUnitReport(1797123456000L, listOf(
        HeadUnitSection("车机系统", listOf("系统版本" to "Android 8.1", "处理器" to "ARM 64 位",
            "可用内存" to "1.2 GB", "存储空间" to "可用 8.4 GB")),
        HeadUnitSection("屏幕与显示", listOf("屏幕分辨率" to "1024 × 600", "显示比例" to "100%",
            "画质调节" to "自动", "视频解码" to "支持 H.264")),
        HeadUnitSection("无线连接", listOf("连接方式" to "Wi-Fi 直连", "蓝牙" to "已开启",
            "网络状态" to "等待连接", "车机热点" to "未开启")),
        HeadUnitSection("音乐与通话", listOf("声音输出" to "CarPlay 增强", "麦克风" to "已授权",
            "原车蓝牙播放" to "关闭", "音频设备" to "车机扬声器")),
        HeadUnitSection("USB 连接", listOf("USB 数据口" to "支持", "已连接设备" to "0")),
        HeadUnitSection("应用权限", listOf("定位" to "未授权", "录音" to "已授权")),
        HeadUnitSection("其他配置", listOf("设备支持情况" to "系统未提供该信息，无法确认是否支持此功能。"))
    ))

    private fun views(v: View): List<View> = if (v is ViewGroup)
        listOf(v) + (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else listOf(v)
    private fun DiagnosticsActivity.body() = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    private fun DiagnosticsActivity.button(name: String) =
        views(body()).filterIsInstance<TextView>().single { it.isShown && it.text.toString() == name }

    private fun waitForWork(checks: HeadUnitCheckSession) {
        val main = shadowOf(Looper.getMainLooper())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (checks.busy && System.nanoTime() < deadline) {
            main.idle()
            Thread.sleep(2)
        }
        assertFalse(checks.busy)
    }

    @Test fun cancelOldCheckIgnoresLateCompletionAndKeepsLogSettings() {
        val controller = Robolectric.buildActivity(DiagnosticsActivity::class.java).setup()
        val a = controller.get()
        try {
            val before = CarPlayDiagnostics.enabled(a)
            assertTrue(a.button("车机配置检查").isEnabled)
            assertTrue(a.button("导出 CarPlay 诊断日志").isEnabled)
            assertEquals(before, views(a.body()).filterIsInstance<Switch>().single().isChecked)
            val entered = CountDownLatch(1)
            val finished = CountDownLatch(1)
            a.checks.start {
                entered.countDown()
                try { Thread.sleep(5000) } catch (_: InterruptedException) { finished.countDown() }
                sample().copy(capturedAt = 1)
            }
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            a.checks.start { error("Double click") }
            assertTrue(a.button("取消").performClick())
            assertTrue(finished.await(3, TimeUnit.SECONDS))
            assertFalse(a.checks.visible)
            val expected = sample()
            a.checks.start { expected }
            waitForWork(a.checks)
            assertSame(expected, a.checks.report)
            a.checks.start { throw IOException() }
            waitForWork(a.checks)
            assertSame(expected, a.checks.report)
            assertTrue(a.button("返回").performClick())
            assertTrue(a.button("车机配置检查").isEnabled)
            assertEquals(before, CarPlayDiagnostics.enabled(a))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun carLifeRefreshRotationExportAndBackNeverSwitchReports() {
        val controller = Robolectric.buildActivity(DiagnosticsActivity::class.java).setup()
        try {
            val original = controller.get()
            val logging = CarPlayDiagnostics.enabled(original)
            original.button("CarLife 连接检查").performClick()
            waitForWork(original.checks)
            val first = requireNotNull(original.checks.report)
            assertTrue(first.toText().startsWith("CarMore CarLife 连接检查"))
            controller.recreate()
            val a = controller.get()
            assertEquals(first, a.checks.report)
            a.button("重新检查").performClick()
            waitForWork(a.checks)
            val current = requireNotNull(a.checks.report)
            assertNotSame(first, current)
            assertTrue(current.toText().startsWith("CarMore CarLife 连接检查"))
            assertFalse(current.toText().contains("CarPlay"))
            val shadow = shadowOf(a)
            assertNull(shadow.nextStartedActivity)
            a.button("导出结果").performClick()
            val picker = requireNotNull(shadow.nextStartedActivityForResult).intent
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.action)
            assertEquals("CarMore-CarLife-${current.capturedAt}.txt", picker.getStringExtra(Intent.EXTRA_TITLE))
            val uri = Uri.parse("content://test/carlife")
            val bytes = ByteArrayOutputStream()
            shadowOf(a.contentResolver).registerOutputStream(uri, bytes)
            shadow.receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
            waitForWork(a.checks)
            assertArrayEquals(current.toText().toByteArray(), bytes.toByteArray())
            a.onBackPressed()
            a.button("车机配置检查").performClick()
            waitForWork(a.checks)
            assertTrue(requireNotNull(a.checks.report).toText().startsWith("CarMore 车机配置检查"))
            assertEquals(logging, CarPlayDiagnostics.enabled(a))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun previewSurvivesRotationAndOnlyTheReviewedTextIsWrittenAfterRetry() {
        val controller = Robolectric.buildActivity(DiagnosticsActivity::class.java).setup()
        val expected = sample()
        try {
            controller.get().checks.start { expected }
            waitForWork(controller.get().checks)
            controller.recreate()
            val a = controller.get()
            assertEquals(expected, a.checks.report)
            val shadow = shadowOf(a)
            fun choose(): Intent {
                assertTrue(a.button("导出配置").performClick())
                assertFalse(a.button("重新检查").isEnabled)
                assertFalse(a.button("导出配置").isEnabled)
                return requireNotNull(shadow.nextStartedActivityForResult).intent.also {
                    assertEquals(Intent.ACTION_CREATE_DOCUMENT, it.action)
                    assertEquals("text/plain", it.type)
                    assertEquals("CarMore-Check-${expected.capturedAt}.txt", it.getStringExtra(Intent.EXTRA_TITLE))
                }
            }
            val cancel = choose()
            shadow.receiveResult(cancel, Activity.RESULT_CANCELED, null)
            assertEquals(expected, a.checks.report)
            val uri = Uri.parse("content://test/check")
            val resolver = shadowOf(a.contentResolver)
            resolver.registerOutputStream(uri, object : java.io.OutputStream() {
                override fun write(b: Int) { throw IOException() }
            })
            val failed = choose()
            shadow.receiveResult(failed, Activity.RESULT_OK, Intent().setData(uri))
            waitForWork(a.checks)
            assertTrue(a.checks.message.contains("失败"))
            val bytes = ByteArrayOutputStream()
            resolver.registerOutputStream(uri, bytes)
            val retry = choose()
            shadow.receiveResult(retry, Activity.RESULT_OK, Intent().setData(uri))
            waitForWork(a.checks)
            assertArrayEquals(expected.toText().toByteArray(), bytes.toByteArray())
            a.onBackPressed()
            assertFalse(a.checks.visible || a.isFinishing)
        } finally { controller.pause().stop().destroy() }
    }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun car() = screen("car", 1024, 1f)
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun large() = screen("large", 1024, 1.5f)
    @Test @Config(qualifiers = "zh-rCN-w360dp-h600dp-night-xhdpi")
    fun compact() = screen("compact", 360, 1.45f, true)
    @Test @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h600dp-xhdpi")
    fun rtl() = screen("rtl", 360, 1.3f)

    private fun screen(name: String, widthDp: Int, scale: Float, dark: Boolean = false) {
        n8.a = if (dark) "dark" else "light"
        val controller = Robolectric.buildActivity(DiagnosticsActivity::class.java)
        val a = controller.get()
        val info = a.applicationInfo
        val flags = info.flags
        info.flags = flags or ApplicationInfo.FLAG_SUPPORTS_RTL
        val res = a.resources
        val original = Configuration(res.configuration)
        res.updateConfiguration(Configuration(original).apply { fontScale = scale }, res.displayMetrics)
        controller.setup()
        try {
            val root = a.body()
            val w = (widthDp * res.displayMetrics.density).toInt()
            val h = (600 * res.displayMetrics.density).toInt()
            fun capture(prefix: String) {
                root.layoutDirection = res.configuration.layoutDirection
                root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, w, h)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    root.draw(Canvas(bitmap))
                    val file = File("build/reports/r43/$prefix-$name.png")
                    file.parentFile!!.mkdirs()
                    file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { bitmap.recycle() }
                for (label in views(root).filterIsInstance<TextView>().filter { it.isShown && it.text.isNotEmpty() }) {
                    val layout = requireNotNull(label.layout)
                    assertTrue(label.text.toString(), label.lineCount > 0 && layout.height <= label.height)
                    for (line in 0 until layout.lineCount) assertEquals(0, layout.getEllipsisCount(line))
                }
            }
            capture("menu")
            assertTrue(a.button("车机配置检查").performClick())
            waitForWork(a.checks)
            val expected = requireNotNull(a.checks.report)
            assertTrue(expected.sections.isNotEmpty())
            capture("check")
            val report = views(root).filterIsInstance<HeadUnitReportView>().single()
            assertTrue(report.canScrollVertically(1))
            assertTrue(a.button("重新检查").isEnabled && a.button("导出配置").isEnabled)
            for (section in expected.sections) assertTrue(a.button(section.title).isShown)
            a.button("返回").performClick()
            a.button("CarLife 连接检查").performClick()
            waitForWork(a.checks)
            capture("carlife")
            assertTrue(a.button("导出结果").isEnabled)
            assertTrue(a.button("CarLife 连接检查").isShown)
            for (section in requireNotNull(a.checks.report).sections) assertTrue(a.button(section.title).isShown)
        } finally {
            controller.pause().stop().destroy()
            info.flags = flags
            res.updateConfiguration(original, res.displayMetrics)
        }
    }
}
