package com.carmore.app

import android.app.AlertDialog
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R44NavigationDuckingTest {
    @Test fun independentSettingSurvivesRereadingAndRejectsInvalidSnapshots() {
        val app = RuntimeEnvironment.getApplication()
        val wireless = WirelessCarPlaySettings(enabled = true, useWifiDirect = true, sound = WirelessSound.STANDARD)
        wireless.save(app)
        assertEquals(60, NavigationDucking.read(app))
        for (value in listOf(0, 20, 40, 60, 80, 100)) {
            NavigationDucking.save(app, value)
            assertEquals(value, NavigationDucking.read(app))
        }
        val file = File(app.filesDir, "carplay-navigation-ducking")
        for (bad in listOf("", "unknown", "-20", "80%", "11", "120")) {
            file.writeText(bad)
            assertEquals(60, NavigationDucking.read(app))
        }
        assertEquals(wireless, WirelessCarPlaySettings.read(app))
    }

    @Test @Config(qualifiers = "zh-rCN-w360dp-h600dp-xhdpi")
    fun compactMenu() = checkChoices(360, 1.3f)

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h600dp-land-mdpi")
    fun fullMenu() = checkChoices(1024, 1.5f)

    private fun labels(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { labels(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun checkChoices(widthDp: Int, scale: Float) {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java)
        val activity = controller.get()
        val res = activity.resources
        val original = Configuration(res.configuration)
        res.updateConfiguration(Configuration(original).apply { fontScale = scale }, res.displayMetrics)
        val main = shadowOf(Looper.getMainLooper())
        controller.setup()
        try {
            fun open(): AlertDialog {
                val entry = labels(activity.findViewById(android.R.id.content))
                    .single { it.text.toString() == "导航播报时压低音乐" }
                assertTrue((entry.parent as View).performClick())
                main.idle()
                return ShadowAlertDialog.getLatestAlertDialog()
            }
            val dialog = open()
            val list = dialog.listView
            assertEquals(6, list.count)
            assertEquals(3, list.checkedItemPosition)
            val root = dialog.window!!.decorView
            val width = (minOf(widthDp, 540) * res.displayMetrics.density).toInt()
            val height = (600 * res.displayMetrics.density).toInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST))
            root.layout(0, 0, width, root.measuredHeight)
            assertTrue(root.height in 1..height && list.height > 0)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            try {
                root.jumpDrawablesToCurrentState()
                root.draw(Canvas(image))
                File("build/reports/r44").apply { mkdirs() }.resolve("navigation-$widthDp.png")
                    .outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                image.recycle()
            }
            for (i in 0 until list.count) {
                if (i !in list.firstVisiblePosition..list.lastVisiblePosition) {
                    list.setSelectionFromTop(i, 0)
                    list.layout(list.left, list.top, list.right, list.bottom)
                }
                val text = labels(list.getChildAt(i - list.firstVisiblePosition)).single()
                val label = text.text.toString()
                assertTrue(label, label.contains("${i * 20}%"))
                assertTrue(label, text.lineCount > 0 && text.layout.height <= text.height)
                for (line in 0 until text.lineCount) assertEquals(label, 0, text.layout.getEllipsisCount(line))
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            main.idle()
            assertEquals(60, NavigationDucking.read(activity))
            open().listView.performItemClick(null, 1, 1L)
            main.idle()
            assertEquals(20, NavigationDucking.read(activity))
            val summary = labels(activity.findViewById(android.R.id.content)).single { it.text.contains("降低 20%") }
            assertTrue(summary.text.contains("剩 80%") && summary.text.contains("彻底断开"))
            val reopened = open()
            assertEquals(1, reopened.listView.checkedItemPosition)
            reopened.dismiss()
        } finally {
            controller.pause().stop().destroy()
            res.updateConfiguration(original, res.displayMetrics)
        }
    }
}
