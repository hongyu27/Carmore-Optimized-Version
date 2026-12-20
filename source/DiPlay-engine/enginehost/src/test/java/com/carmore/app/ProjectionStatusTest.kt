package com.carmore.app

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "zh-rCN", manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectionStatusTest {
    @Test fun smallLandscapeKeepsRetryOutsideScrollableLongMessage() = checkPanel(320, 180, 2, 1.8f)
    @Test fun b9560KeepsFullStatusInsideWindow() = checkPanel(1024, 600, 1, 1.3f)
    @Test fun wideScreenKeepsInstructionsTogether() = checkPanel(1920, 540, 1, 1.5f)
    @Test fun croppedDoubleDensityScreen() = checkPanel(512, 252, 2, 1.3f)

    private fun checkPanel(w: Int, h: Int, density: Int, scale: Float) {
        val dpi = if (density == 1) "mdpi" else "xhdpi"
        RuntimeEnvironment.setQualifiers("zh-rCN-w${w}dp-h${h}dp-$dpi")
        val res = RuntimeEnvironment.getApplication().resources
        val restore = Configuration(res.configuration)
        res.updateConfiguration(Configuration(restore).apply { fontScale = scale }, res.displayMetrics)
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val outer = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
            var retries = 0
            var down = 0
            val layer = View(activity).apply {
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) down++
                    true
                }
            }
            outer.addView(layer, -1, -1)
            val card = ProjectionStatus(activity)
            card.setRetryAction { retries++ }
            outer.addView(card)
            val exact = View.MeasureSpec.EXACTLY
            fun layout() {
                val width = w * density
                val height = h * density
                outer.measure(View.MeasureSpec.makeMeasureSpec(width, exact), View.MeasureSpec.makeMeasureSpec(height, exact))
                outer.layout(0, 0, width, height)
            }
            fun tap(x: Float, y: Float) {
                for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val e = MotionEvent.obtain(0, 0, a, x, y, 0)
                    try { outer.dispatchTouchEvent(e) } finally { e.recycle() }
                }
            }
            fun capture(name: String) {
                val bitmap = Bitmap.createBitmap(outer.width, outer.height, Bitmap.Config.ARGB_8888)
                outer.draw(Canvas(bitmap))
                File("build/reports/t2").apply { mkdirs() }.resolve("status-$w-$name.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
            card.present("CarPlay · Wi-Fi 直连", "请在 iPhone 上选择这台车机，确认蓝牙配对。")
            layout()
            assertEquals(View.GONE, card.retry.visibility)
            assertEquals(outer.width / 2f, (card.left + card.right) / 2f, 1f)
            assertTrue(card.width <= 560 * density)
            assertTrue(card.top > 0 && card.bottom < outer.height)
            capture("waiting")
            card.log.visibility = View.VISIBLE
            card.log.text = "USB waiting\nUSB device detected\nPermission required"
            val message = "请在系统应用权限中允许无线 CarPlay 所需的蓝牙或定位权限，再重新进入苹果手机页面。"
            card.present("CarPlay · 连接失败", message, retryable = true)
            layout()
            assertTrue(card.scroll.height > 0 && card.scroll.bottom <= card.retry.top)
            assertTrue(card.retry.bottom <= card.height)
            assertTrue(card.retry.height >= 48 * density)
            assertTrue(card.retry.width >= 48 * density)
            assertEquals(View.VISIBLE, card.retry.visibility)
            assertEquals(message.length, card.message.layout.getLineEnd(card.message.lineCount - 1))
            assertEquals(0, card.message.layout.getEllipsisCount(card.message.lineCount - 1))
            assertTrue("The first line of the reason must be visible",
                card.message.top + card.message.compoundPaddingTop + card.message.layout.getLineBottom(0) <= card.scroll.height)
            if (w == 320) assertTrue(card.scroll.canScrollVertically(1))
            capture("retry")
            card.scroll.scrollTo(0, card.message.height)
            card.retry.performClick()
            assertEquals(1, retries)
            card.present("CarPlay · USB", "正在等待画面")
            layout()
            assertEquals(0, card.scroll.scrollY)
            assertEquals(View.GONE, card.retry.visibility)
            card.retry.performClick()
            assertEquals(1, retries)
            // A real tap on the previous status position must reach the map on the first frame.
            val x = outer.width / 2f
            val y = outer.height / 2f
            card.pictureReady()
            assertEquals(View.GONE, card.visibility)
            tap(x, y)
            assertEquals(1, down)
            assertEquals(1, retries)
            card.present("CarPlay", "迟到的连接进度")
            assertEquals(View.GONE, card.visibility)
        } finally {
            controller.pause().stop().destroy()
            res.updateConfiguration(restore, res.displayMetrics)
        }
    }
}
