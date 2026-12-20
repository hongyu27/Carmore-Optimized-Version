package com.carmore.app

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.View
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class CarPlayStartSizeTest {
    private val main = Handler(Looper.getMainLooper())
    private val app = RuntimeEnvironment.getApplication()
    private val panel = app.getSystemService(DisplayManager::class.java)!!.getDisplay(Display.DEFAULT_DISPLAY)!!.also {
        shadowOf(it).setRealWidth(1024)
        shadowOf(it).setRealHeight(600)
    }
    private val view = object : View(app) {
        override fun getDisplay() = panel
    }
    private val starts = mutableListOf<Triple<Int, Int, Long>>()
    private var current = true
    private fun start(wait: Boolean = true) {
        CarPlayStartSize.post(main, view, wait, { current }) { w, h, ms -> starts.add(Triple(w, h, ms)) }
    }
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    @Test fun b9560ImmersiveLayoutArrivesAfter121msAndNegotiatesOnlyOnce() {
        view.layout(0, 0, 1024, 552)
        start()
        idle(121)
        assertTrue(starts.isEmpty())
        view.layout(0, 0, 1024, 600)
        idle(50)
        val (w, h, ms) = starts.single()
        assertEquals(1024 to 600, w to h)
        assertTrue(ms in 121L..171L)
        val plan = CarPlayQuality.FULL_HD.plan(w, h, false, 100, 60) { width, _ -> width <= 1280 }
        assertEquals(CarPlayQuality.Reason.FALLBACK, plan.reason)
        assertEquals(1024 to 600, plan.display.widthPixels to plan.display.heightPixels)
        view.layout(0, 0, 1024, 552)
        idle(1000)
        assertEquals(1, starts.size)
    }

    @Test fun fixedSystemBarNeverForcesFullSizeAndDoesNotWaitForever() {
        view.layout(0, 0, 1024, 552)
        start()
        idle(1000)
        assertEquals(Triple(1024, 552, 240L), starts.single())
    }

    @Test fun completeWindowAndPreparationErrorsReturnImmediately() {
        view.layout(0, 0, 1024, 600)
        start()
        idle(1)
        assertEquals(Triple(1024, 600, 0L), starts.single())
        view.layout(0, 0, 1024, 552)
        start(wait = false)
        idle(1)
        assertEquals(Triple(1024, 552, 0L), starts.last())
    }

    @Test fun cancelledAttemptNeverRunsItsDeferredController() {
        view.layout(0, 0, 1024, 552)
        start()
        idle(100)
        current = false
        view.layout(0, 0, 1024, 600)
        idle(500)
        assertTrue(starts.isEmpty())
    }

    @Test fun missingLayoutFallsBackToOneConsistentMetricsPair() {
        view.layout(0, 0, 1024, 0)
        start()
        idle(300)
        val metrics = view.resources.displayMetrics
        assertEquals(Triple(metrics.widthPixels, metrics.heightPixels, 240L), starts.single())
    }
}
