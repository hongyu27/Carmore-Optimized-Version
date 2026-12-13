package com.carmore.app

import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40MusicMenuTest {
    @Test @Config(qualifiers = "zh-rCN-w360dp-h600dp-xhdpi")
    fun narrowMusicCard() = checkCard(360, 1.3f, "audio-360")

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun wideMusicCard() = checkCard(1024, 1.5f, "audio-1024")

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun carScreenAtNormalScale() = checkCard(1024, 1f, "audio-car")

    @Test @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h600dp-xhdpi")
    fun mirroredMusicCard() = checkCard(360, 1.5f, "audio-rtl", rtl = true)

    private fun views(view: View): List<View> = if (view is ViewGroup)
        listOf(view) + (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else listOf(view)

    private fun ViewGroup.boundsOf(child: View) = Rect(0, 0, child.width, child.height).apply {
        offsetDescendantRectToMyCoords(child, this)
    }

    private fun checkLayout(group: LinearLayout, width: Int, rtl: Boolean) {
        val cards = (0 until group.childCount).map(group::getChildAt).filterIsInstance<ViewGroup>()
        assertEquals(2, cards.size)
        val (first, second) = cards
        assertTrue(cards.all { it.width > 0 && it.height > 0 && it.left >= 0 && it.right <= width })
        if (group.orientation == LinearLayout.VERTICAL) {
            assertTrue(first.bottom <= second.top)
        } else {
            assertTrue(if (rtl) second.right <= first.left else first.right <= second.left)
        }
        for (card in cards) {
            val titles = views(card).filterIsInstance<TextView>()
                .filter { it !is Switch && it.isShown && it.isClickable }
            assertEquals(3, titles.size)
            val leadingEdges = titles.map { card.boundsOf(it) }.map { if (rtl) it.right else it.left }
            assertEquals(1, leadingEdges.distinct().size)
        }
        val visible = views(group).filter { it.isShown }
        for (control in visible.filterIsInstance<Switch>()) {
            val row = control.parent as ViewGroup
            val label = views(row).filterIsInstance<TextView>()
                .single { it !== control && it.text.toString() == control.contentDescription?.toString() }
            val title = row.boundsOf(label)
            val button = row.boundsOf(control)
            assertEquals(rtl, row.layoutDirection == View.LAYOUT_DIRECTION_RTL)
            assertEquals(control.isEnabled, label.isEnabled)
            assertTrue(button.width() > 0 && button.left >= 0 && button.right <= row.width)
            assertTrue(if (rtl) button.right <= title.left else title.right <= button.left)
        }
        val text = visible.filterIsInstance<TextView>().filter { it.text.isNotEmpty() }
        assertTrue(text.any { it.text.startsWith("声音输出") })
        assertTrue(text.any { it.text.contains("蓝牙") && it.text.contains("下次连接生效") })
        for (view in text) {
            val layout = view.layout
            val bounds = group.boundsOf(view)
            assertTrue(view.text.toString(), bounds.left >= 0 && bounds.right <= width &&
                bounds.top >= 0 && bounds.bottom <= group.height && !bounds.isEmpty)
            assertTrue(view.text.toString(), view.lineCount > 0 && layout.height <= view.height)
            assertEquals(layout.text.length, layout.getLineEnd(view.lineCount - 1))
            for (line in 0 until view.lineCount) {
                assertEquals(view.text.toString(), 0, layout.getEllipsisCount(line))
            }
        }
    }

    private fun capture(view: View, width: Int, height: Int, path: String) {
        assertTrue(view.width <= width && view.height <= height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xffe9eef6.toInt())
            canvas.translate((width - view.width) / 2f, (height - view.height) / 2f)
            view.draw(canvas)
            val file = File("build/reports/$path.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun checkCard(widthDp: Int, scale: Float, name: String, rtl: Boolean = false) {
        val app = RuntimeEnvironment.getApplication()
        val initial = WirelessCarPlaySettings(enabled = true, useWifiDirect = true)
        initial.save(app)
        val controller = Robolectric.buildActivity(WirelessSettingsActivity::class.java)
        val activity = controller.get()
        val info = activity.applicationInfo
        val oldFlags = info.flags
        info.flags = oldFlags or ApplicationInfo.FLAG_SUPPORTS_RTL
        val res = activity.resources
        val original = Configuration(res.configuration)
        val config = Configuration(original).apply { fontScale = scale }
        res.updateConfiguration(config, res.displayMetrics)
        controller.setup()
        try {
            val title = "用原车蓝牙播放"
            val group = views(activity.findViewById(android.R.id.content)).filterIsInstance<LinearLayout>()
                .single { it.contentDescription?.toString() == "手机连接与音乐设置" }
            val control = views(group).filterIsInstance<Switch>()
                .single { it.contentDescription?.toString() == title }
            val row = control.parent as ViewGroup
            val isolation = views(group).filterIsInstance<TextView>()
                .single { it !is Switch && it.text.toString() == "隔离车机蓝牙媒体" }
            val isolate = views(group).filterIsInstance<Switch>()
                .single { it.contentDescription?.toString() == isolation.text.toString() }
            assertTrue(isolation.isShown && isolate.isShown)
            assertFalse(isolation.isEnabled || isolate.isEnabled)
            assertTrue(control.isShown && control.isEnabled && control.isClickable)
            assertFalse(control.isChecked)
            assertFalse(isolate.isChecked)

            group.layoutDirection = config.layoutDirection
            val parent = group.parent as ViewGroup
            val width = (widthDp * res.displayMetrics.density).toInt()
            val groupWidth = width - parent.paddingLeft - parent.paddingRight
            fun capturePanel(folder: String) {
                group.jumpDrawablesToCurrentState()
                group.measure(View.MeasureSpec.makeMeasureSpec(groupWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                group.layout(0, 0, groupWidth, group.measuredHeight)
                assertEquals(groupWidth, group.width)
                val expected = if (widthDp == 360) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                assertEquals(expected, group.orientation)
                checkLayout(group, groupWidth, rtl)
                val height = if (scale == 1f) 600 else group.height + 2 * parent.paddingTop
                capture(group, width, height, "$folder/$name")
            }
            capturePanel("r42")
            assertEquals(initial, WirelessCarPlaySettings.read(app))

            control.performClick()
            assertTrue(control.isChecked)
            assertEquals(initial.copy(useCarBluetooth = true), WirelessCarPlaySettings.read(app))
            assertFalse(isolation.isEnabled || isolate.isEnabled || isolate.isChecked)
            capturePanel("r40")
            assertTrue(row.performClick())
            assertFalse(control.isChecked)
            assertFalse(isolation.isEnabled || isolate.isEnabled || isolate.isChecked)
            assertEquals(initial, WirelessCarPlaySettings.read(app))
        } finally {
            controller.pause().stop().destroy()
            info.flags = oldFlags
            res.updateConfiguration(original, res.displayMetrics)
        }
    }
}
