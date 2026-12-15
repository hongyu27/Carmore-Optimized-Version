package com.carmore.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarLifeTutorialTest {
    @Test @Config(qualifiers = "zh-rCN-w360dp-h600dp-xhdpi")
    fun compactGuide() = checkGuide(360)

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun fullGuide() = checkGuide(1024)

    private fun views(view: View): List<View> = if (view is ViewGroup)
        listOf(view) + (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else listOf(view)

    private fun checkGuide(widthDp: Int) {
        val controller = Robolectric.buildActivity(TutorialActivity::class.java)
        val activity = controller.get()
        val res = activity.resources
        val original = Configuration(res.configuration)
        res.updateConfiguration(Configuration(original).apply { fontScale = 1.5f }, res.displayMetrics)
        controller.setup()
        try {
            val scroll = views(activity.findViewById(android.R.id.content)).filterIsInstance<ScrollView>().single()
            val width = (widthDp * res.displayMetrics.density).toInt()
            val height = (600 * res.displayMetrics.density).toInt()
            scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            scroll.layout(0, 0, width, height)
            val body = scroll.getChildAt(0)
            val labels = views(body).filterIsInstance<TextView>()
            val guide = labels.joinToString("\n") { it.text }
            for (step in listOf("安卓手机", "「有线」", "USB 数据口", "授权", "「热点」", "同一网络",
                "「USB 设备」", "「扫描」", "设置 → 诊断与日志 → CarLife 连接检查",
                "保存日志", "确认创建", "CarMoreLogs", "导出 CarPlay 诊断日志", "无线 CarPlay · 用 CarPlay 听歌")) {
                assertTrue(step, guide.contains(step))
            }
            assertFalse(guide.contains("USB 调试"))
            for (label in labels) {
                val layout = requireNotNull(label.layout)
                assertTrue(label.text.toString(), layout.height <= label.height && label.lineCount > 0)
                assertEquals(label.text.length, layout.getLineEnd(label.lineCount - 1))
                for (line in 0 until label.lineCount) assertEquals(0, layout.getEllipsisCount(line))
            }
            assertTrue(scroll.canScrollVertically(1))
            scroll.scrollTo(0, body.height)
            assertEquals(body.height, scroll.scrollY + scroll.height)
            val bitmap = Bitmap.createBitmap(width, body.height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(((scroll.parent as View).background as android.graphics.drawable.ColorDrawable).color)
                body.draw(Canvas(bitmap))
                val file = File("build/reports/carlife/tutorial-$widthDp.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
        } finally {
            controller.pause().stop().destroy()
            res.updateConfiguration(original, res.displayMetrics)
        }
    }
}
