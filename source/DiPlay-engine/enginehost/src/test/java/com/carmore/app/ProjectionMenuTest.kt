package com.carmore.app

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "zh-rCN", manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectionMenuTest {
    private fun tree(v: View): List<View> = if (v is ViewGroup)
        listOf(v) + (0 until v.childCount).flatMap { tree(v.getChildAt(it)) } else listOf(v)

    private fun withScreen(spec: String, scale: Float, run: (Activity) -> Unit) {
        RuntimeEnvironment.setQualifiers(spec)
        val resources = RuntimeEnvironment.getApplication().resources
        val old = Configuration(resources.configuration)
        resources.updateConfiguration(Configuration(old).apply { fontScale = scale }, resources.displayMetrics)
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            run(controller.get())
        } finally {
            controller.pause().stop().destroy()
            resources.updateConfiguration(old, resources.displayMetrics)
        }
    }

    private val main get() = shadowOf(Looper.getMainLooper())

    @Test fun doubleTapAndStaleButtonsDoNotRunAnotherAction() {
        withScreen("zh-rCN-w800dp-h480dp-land-mdpi", 1f) { activity ->
            for (first in listOf("取消", "后台保持", "彻底断开", "系统返回")) {
                val events = mutableListOf<String>()
                val dialog = activity.showProjectionMenu(true, { events.add("彻底断开") },
                    { events.add("后台保持") }, { events.add("关闭") })
                main.idle()
                val buttons = tree(dialog.window!!.decorView).filterIsInstance<Button>().filter { it.isShown }
                if (first == "系统返回") dialog.cancel() else buttons.single { it.text == first }.performClick()
                buttons.forEach { it.performClick() }
                main.idle()
                val expected = if (first == "取消" || first == "系统返回") listOf("关闭") else listOf(first, "关闭")
                assertEquals(first, expected, events)
                assertFalse(dialog.isShowing)
            }
        }
    }

    @Test fun narrowHighDensity() = checkScreen("zh-rCN-w320dp-h180dp-land-xhdpi", 320, 180, 1.8f, "compact")
    @Test fun wideLowHeight() = checkScreen("zh-rCN-w640dp-h160dp-land-mdpi", 640, 160, 1.5f, "short")
    @Test fun standardLargeFont() = checkScreen("zh-rCN-w1024dp-h600dp-land-mdpi", 1024, 600, 1.5f, "full")
    @Test fun rtlLargeFont() = checkScreen("ar-rEG-ldrtl-w800dp-h480dp-land-mdpi", 800, 480, 1.5f, "rtl")

    private fun checkScreen(spec: String, width: Int, height: Int, scale: Float, label: String) {
        withScreen(spec, scale) { activity ->
            val density = activity.resources.displayMetrics.density
            for (connected in listOf(true, false)) {
                val dialog = activity.showProjectionMenu(connected, {}, {}, {})
                main.idle()
                val root = dialog.window!!.decorView as ViewGroup
                if (label == "rtl") root.layoutDirection = View.LAYOUT_DIRECTION_RTL
                root.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.AT_MOST))
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                val visible = tree(root).filter { it.isShown }
                val buttons = visible.filterIsInstance<Button>()
                assertEquals(if (connected) 3 else 2, buttons.size)
                assertEquals(connected, buttons.any { it.text.toString() == "后台保持" })
                assertTrue(visible.filterIsInstance<TextView>().any { "停止自动重连" in it.text })
                val scroll = visible.filterIsInstance<ScrollView>().firstOrNull()
                val rects = mutableListOf<Rect>()
                for (button in buttons) {
                    val bounds = Rect(0, 0, button.width, button.height)
                    root.offsetDescendantRectToMyCoords(button, bounds)
                    assertTrue("touch ${button.text}: $bounds", button.width >= 48 * density && button.height >= 48 * density)
                    assertTrue("width $bounds", bounds.left >= 0 && bounds.right <= root.width)
                    assertFalse("overlap $bounds", rects.any { Rect.intersects(it, bounds) })
                    rects.add(bounds)
                    assertEquals("missing label", button.text.length, button.layout.getLineEnd(button.lineCount - 1))
                    for (line in 0 until button.lineCount) {
                        assertEquals(0, button.layout.getEllipsisCount(line))
                        assertTrue("clipped text ${button.text}", button.layout.getLineWidth(line) <= button.layout.width + 1)
                    }
                }
                if (label == "compact") {
                    if (connected) assertEquals("后台保持", buttons.first().text.toString())
                    if (rects.first().top != rects.last().top) {
                        assertEquals("彻底断开", buttons.last().text.toString())
                    }
                    val first = buttons.first()
                    val visibleArea = Rect()
                    assertTrue(first.getLocalVisibleRect(visibleArea))
                    assertEquals("first option must be visible without scrolling", first.height, visibleArea.height())
                } else {
                    assertEquals("彻底断开", buttons.first().text.toString())
                    assertEquals(1, rects.map { it.top }.distinct().size)
                }
                if (connected) capture(root, label)
                if (scroll != null) {
                    scroll.fullScroll(View.FOCUS_DOWN)
                    scroll.scrollTo(0, scroll.getChildAt(0).height)
                }
                val last = buttons.last()
                val bounds = Rect(0, 0, last.width, last.height)
                root.offsetDescendantRectToMyCoords(last, bounds)
                assertTrue("unreachable $bounds vs root ${root.height}", bounds.bottom <= root.height && bounds.top >= 0)
                if (connected && label == "compact") capture(root, "compact-end")
                dialog.cancel()
                main.idle()
            }
        }
    }

    private fun capture(root: View, label: String) {
        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(image))
        File("build/reports/t2-projection-menu").apply { mkdirs() }.resolve("$label.png").outputStream().use {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        image.recycle()
    }
}
