import android.app.AlertDialog
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Checkable
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.TextView
import com.carmore.app.SettingsTheme
import com.carmore.app.WirelessCarPlaySettings
import com.carmore.app.WirelessSettingsActivity
import com.carmore.app.WirelessSound
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog

// Test-only stand-in for the shell's default-package theme field n8.a.
internal object n8 {
    @JvmField var a = "light"
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R42SoundDialogTest {
    @After fun restoreAppearance() { n8.a = "light" }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun car() = checkDialog("car", 1024, 1f, WirelessSound.ENHANCED)

    @Test @Config(qualifiers = "zh-rCN-w360dp-h600dp-xhdpi")
    fun narrow() = checkDialog("360", 360, 1.3f, WirelessSound.ENHANCED)

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-night-mdpi")
    fun largeAndDark() = checkDialog("1024", 1024, 1.5f, WirelessSound.STANDARD, dark = true)

    @Test @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h600dp-xhdpi")
    fun rightToLeft() = checkDialog("rtl", 360, 1.5f, WirelessSound.BLUETOOTH, rtl = true)

    private fun labels(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { labels(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ViewGroup.boundsOf(child: View) = Rect(0, 0, child.width, child.height).apply {
        offsetDescendantRectToMyCoords(child, this)
    }

    private fun assertReadable(view: TextView) {
        val layout = requireNotNull(view.layout)
        val label = view.text.toString()
        assertTrue(label, view.isShown && label.isNotBlank() && view.width > 0 && view.lineCount > 0)
        assertTrue(label, layout.height <= view.height)
        assertEquals(label, layout.text.length, layout.getLineEnd(view.lineCount - 1))
        for (line in 0 until view.lineCount) {
            assertEquals(label, 0, layout.getEllipsisCount(line))
            assertTrue(label, layout.getLineMax(line) <= layout.width + 1f)
        }
    }

    // Inspect actual ListView children, including options initially below the fold.
    private fun rowAt(list: ListView, position: Int): LinearLayout {
        if (position !in list.firstVisiblePosition..list.lastVisiblePosition) {
            list.setSelectionFromTop(position, 0)
            list.layout(list.left, list.top, list.right, list.bottom)
        }
        return requireNotNull(list.getChildAt(position - list.firstVisiblePosition)) as LinearLayout
    }

    private fun checkRows(list: ListView, expected: WirelessSound, rtl: Boolean) {
        val names = listOf("CarPlay 增强", "CarPlay 标准", "仅蓝牙（试用）")
        assertEquals(ListView.CHOICE_MODE_SINGLE, list.choiceMode)
        assertEquals(names.size, list.count)
        assertEquals(expected.ordinal, list.checkedItemPosition)
        val columns = mutableSetOf<Int>()
        for ((position, name) in names.withIndex()) {
            val row = rowAt(list, position)
            val radio = labels(row).filterIsInstance<RadioButton>().single()
            val text = labels(row).filter { it !is RadioButton && it.isShown }
            assertEquals(2, text.size)
            assertEquals(name, text.first().text.toString())
            assertEquals(expected.ordinal == position, (row as Checkable).isChecked)
            assertEquals(expected.ordinal == position, radio.isChecked)
            assertEquals(rtl, row.layoutDirection == View.LAYOUT_DIRECTION_RTL)
            val button = row.boundsOf(radio)
            assertTrue(radio.isShown && !button.isEmpty && button.left >= 0 && button.right <= row.width)
            assertTrue(button.top >= 0 && button.bottom <= row.height)
            columns.add(list.boundsOf(radio).centerX())
            val (title, detail) = text.map {
                assertReadable(it)
                val bounds = row.boundsOf(it)
                assertTrue(name, bounds.left >= 0 && bounds.top >= 0 &&
                    bounds.right <= row.width && bounds.bottom <= row.height)
                assertTrue(name, bounds.right <= button.left || button.right <= bounds.left)
                bounds
            }
            assertTrue(name, title.bottom <= detail.top)
        }
        assertEquals("Radio buttons must line up", 1, columns.size)
    }

    private fun capture(root: View, name: String, dark: Boolean) {
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(if (dark) 0xff12151a.toInt() else 0xffe9eef6.toInt())
            root.jumpDrawablesToCurrentState()
            root.draw(canvas)
            val dir = File("build/reports/r42").apply { mkdirs() }
            dir.resolve("sound-$name.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun checkDialog(name: String, widthDp: Int, scale: Float, initial: WirelessSound,
                            dark: Boolean = false, rtl: Boolean = false) {
        n8.a = if (dark) "dark" else "light"
        val app = RuntimeEnvironment.getApplication()
        val saved = WirelessCarPlaySettings(enabled = true, useWifiDirect = true, sound = initial)
        saved.save(app)
        val controller = Robolectric.buildActivity(WirelessSettingsActivity::class.java)
        val activity = controller.get()
        val res = activity.resources
        val original = Configuration(res.configuration)
        val info = activity.applicationInfo
        val oldFlags = info.flags
        info.flags = oldFlags or ApplicationInfo.FLAG_SUPPORTS_RTL
        res.updateConfiguration(Configuration(original).apply { fontScale = scale }, res.displayMetrics)
        val main = shadowOf(Looper.getMainLooper())
        val width = (minOf(widthDp, 540) * res.displayMetrics.density).toInt()
        val height = (600 * res.displayMetrics.density).toInt()
        controller.setup()
        try {
            assertEquals(dark, SettingsTheme.isDark(activity))
            val sound = labels(activity.findViewById(android.R.id.content)).single { it.text.toString() == "声音输出" }
            fun open(): AlertDialog {
                assertTrue(sound.performClick())
                main.idle()
                val dialog = ShadowAlertDialog.getLatestAlertDialog()
                assertTrue(dialog.isShowing)
                val root = dialog.window!!.decorView
                root.layoutDirection = res.configuration.layoutDirection
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST))
                root.layout(0, 0, width, root.measuredHeight)
                assertTrue(root.height in 1..height && dialog.listView.height > 0)
                return dialog
            }
            val first = open()
            val root = first.window!!.decorView
            val cancel = requireNotNull(first.getButton(AlertDialog.BUTTON_NEGATIVE))
            assertEquals("取消", cancel.text.toString())
            assertReadable(labels(root).first { it.text.contains("声音输出") })
            assertReadable(cancel)
            capture(root, name, dark)
            checkRows(first.listView, initial, rtl)
            assertTrue(cancel.performClick())
            main.idle()
            assertFalse(first.isShowing)
            assertEquals(saved, WirelessCarPlaySettings.read(app))

            val second = open()
            val list = second.listView
            val next = WirelessSound.entries[(initial.ordinal + 1) % list.count]
            val item = rowAt(list, next.ordinal)
            assertTrue(list.performItemClick(item, next.ordinal, list.getItemIdAtPosition(next.ordinal)))
            main.idle()
            assertFalse(second.isShowing)
            assertEquals(saved.copy(sound = next), WirelessCarPlaySettings.read(app))
            val reopened = open()
            checkRows(reopened.listView, next, rtl)
            reopened.dismiss()
            main.idle()
        } finally {
            controller.pause().stop().destroy()
            info.flags = oldFlags
            res.updateConfiguration(original, res.displayMetrics)
        }
    }
}
