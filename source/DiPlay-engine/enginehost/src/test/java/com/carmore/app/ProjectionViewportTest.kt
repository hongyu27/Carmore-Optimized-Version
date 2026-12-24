package com.carmore.app

import android.graphics.Matrix
import android.view.MotionEvent
import android.view.MotionEvent.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class ProjectionViewportTest {
    private val view = ProjectionViewport()
    private val matrix = Matrix()
    private fun fit(w: Int = 1920, h: Int = 720, vw: Int = 1280, vh: Int = 720) =
        view.update(w, h, vw, vh, matrix)
    private fun touch(action: Int, vararg fingers: Triple<Int, Float, Float>) =
        MotionEvent.obtain(0, 0, action, fingers.size,
            fingers.map { f -> PointerProperties().apply { id = f.first } }.toTypedArray(),
            fingers.map { f -> PointerCoords().apply { x = f.second; y = f.third } }.toTypedArray(),
            0, 0, 1f, 1f, 0, 0, 0, 0).let {
            try { view.contacts(it) } finally { it.recycle() }
        }
    private val a = Triple(2, 640f, 360f)
    private val b = Triple(31, 1280f, 180f)
    private val outside = Triple(4, 48f, 400f)
    private val add = ACTION_POINTER_DOWN or (1 shl ACTION_POINTER_INDEX_SHIFT)
    private val lift = ACTION_POINTER_UP or (1 shl ACTION_POINTER_INDEX_SHIFT)

    @Test fun autoUsesTheLargestSupportedSmallerPresetWhenNativeWideDecodingIsRefused() {
        val auto = CarPlayQuality.AUTO
        fun wide(limit: Int) = auto.display(2560, 720, false, 100) { w, _ -> w <= limit }
        val native = wide(2560)
        val large = wide(1920)
        val small = wide(1280)
        assertEquals(listOf(2560 to 720, 1920 to 540, 1280 to 360),
            listOf(native, large, small).map { it.widthPixels to it.heightPixels })
        assertEquals(native.widthPhysicalMm, small.widthPhysicalMm)
        assertEquals(native.heightPhysicalMm, large.heightPhysicalMm)
        assertEquals(native, wide(0))
        assertEquals(native, auto.display(2560, 720, false, 100))
        assertEquals(native, auto.display(2560, 720, false, 100) { w, _ -> if (w == 2560) null else true })
        assertEquals(native, CarPlayQuality.NATIVE.display(2560, 720, false, 100) { w, _ -> w <= 1280 })
        assertEquals(1280, auto.display(2560, 720, true, 100) { _, _ -> true }.widthPixels)
        assertEquals(1024, auto.display(1024, 600, false, 100) { _, _ -> false }.widthPixels)
        // The B9560 canvas still fits the 720 px height cap and even-pixel requirement.
        val b9560 = auto.display(1024, 600, false, 100) { _, _ -> true }
        assertEquals(1228 to 720, b9560.widthPixels to b9560.heightPixels)
    }

    @Test fun wideCanvasKeepsTheOriginalManualAndLowRamLimits() {
        for (q in CarPlayQuality.entries) {
            val config = q.display(2560, 720, true, 100) { _, _ -> true }
            assertTrue(config.widthPixels <= 1280 && config.heightPixels <= 720)
            assertEquals(32.0 / 9, config.widthPixels.toDouble() / config.heightPixels, 0.02)
        }
        val smooth = CarPlayQuality.SMOOTH.display(2560, 720, false, 100)
        assertTrue(smooth.widthPixels <= 960 && smooth.heightPixels <= 540)
        assertEquals(2560, CarPlayQuality.NATIVE.display(2560, 720, false, 100).widthPixels)
    }

    @Test fun displayAndTouchUseTheSameBoundsOnWideAndStandardScreens() {
        assertTrue(fit())
        val corners = floatArrayOf(0f, 0f, 1920f, 720f)
        matrix.mapPoints(corners)
        assertArrayEquals(floatArrayOf(320f, 0f, 1600f, 720f), corners, 0.001f)
        assertEquals(0.25, touch(ACTION_DOWN, a)!!.single().x, 0.0001)
        assertFalse(fit())
        assertTrue(touch(ACTION_MOVE, a)!!.single().down)
        assertTrue(view.release())
        assertTrue(fit(1024, 768))
        val standard = floatArrayOf(0f, 0f, 1024f, 768f)
        matrix.mapPoints(standard)
        assertArrayEquals(floatArrayOf(0f, 96f, 1024f, 672f), standard, 0.001f)
        assertNull(touch(ACTION_DOWN, Triple(0, 512f, 95f)))
        assertEquals(0.5, touch(ACTION_DOWN, Triple(0, 512f, 384f))!!.single().y, 0.0001)
    }

    @Test fun aNewDownAfterAMissingUpReleasesBeforeReusingThePointerOrIgnoringABar() {
        fit()
        val reports = mutableListOf<List<Int>>()
        fun send(action: Int, x: Float) {
            val event = MotionEvent.obtain(0L, 0L, action, x, 100f, 0)
            try {
                view.dispatch(event) { contacts -> reports.add(contacts.map { it.id }) }
            } finally {
                event.recycle()
            }
        }
        send(ACTION_DOWN, 640f)
        send(ACTION_DOWN, 660f) // an OEM lost UP/CANCEL, pointer 0 is reused
        send(ACTION_DOWN, 0f) // release the previous press even on a bar
        send(ACTION_MOVE, 650f)
        send(ACTION_UP, 650f)
        assertEquals(listOf(listOf(0), emptyList(), listOf(0), emptyList()), reports)
        assertFalse(view.release())
    }

    @Test fun blackBarStartCannotSlideInOrRecruitAnotherFinger() {
        fit()
        assertNull(touch(ACTION_DOWN, outside))
        assertNull(touch(ACTION_MOVE, a.copy(first = 4)))
        assertNull(touch(add, outside, b))
        assertNull(touch(ACTION_UP, b))
        assertNull(touch(ACTION_DOWN, a.copy(second = 1600f)))
        assertFalse(view.release())
    }

    @Test fun pinchTracksIdsAndReleasesAfterDraggingPastTheEdge() {
        fit()
        touch(ACTION_DOWN, a)
        assertEquals(listOf(2, 31), touch(add, a, b)!!.map { it.id })
        assertEquals(listOf(31 to true, 2 to false), touch(lift, b, a)!!.map { it.id to it.down })
        assertEquals(0.75, touch(ACTION_MOVE, b)!!.single().x, 0.0001)
        val up = touch(ACTION_UP, b.copy(second = 1919f))!!.single()
        assertFalse(up.down)
        assertEquals(1.0, up.x, 0.0)
        assertFalse(view.release())
    }

    @Test fun secondaryFingerOnBarStaysIgnoredAndCancelReleases() {
        fit()
        touch(ACTION_DOWN, a)
        assertNull(touch(add, a, outside))
        assertEquals(listOf(2), touch(ACTION_MOVE, a, b.copy(first = 4))!!.map { it.id })
        assertFalse(touch(ACTION_CANCEL, a, outside)!!.single().down)
        assertFalse(view.release())
    }

    @Test fun everyCornerUsesTheFittedPictureAcrossAllFourteenPanelShapes() {
        val panels = listOf(800 to 600, 1280 to 800, 800 to 480, 1024 to 600, 1280 to 720,
            1440 to 720, 1260 to 540, 2560 to 1080, 1440 to 600, 1600 to 640, 1920 to 720,
            1440 to 480, 1920 to 600, 2560 to 720)
        for ((w, h) in panels) for ((cw, ch) in listOf(1280 to 720, 1024 to 384, 1920 to 1080)) {
            fit(w, h, cw, ch)
            val rect = requireNotNull(view.content)
            assertTrue(rect.left >= -0.001 && rect.top >= -0.001)
            assertEquals(w.toFloat(), rect.width + 2 * rect.left, 0.001f)
            assertEquals(h.toFloat(), rect.height + 2 * rect.top, 0.001f)
            assertEquals(cw.toDouble() / ch, rect.width.toDouble() / rect.height, 0.0001)
            for (x in listOf(0f, 1f)) for (y in listOf(0f, 1f)) {
                val finger = Triple(0, rect.left + x * (rect.width - 1f), rect.top + y * (rect.height - 1f))
                val down = touch(ACTION_DOWN, finger)!!.single()
                assertTrue(down.down)
                assertEquals(x.toDouble(), down.x, 0.005)
                assertEquals(y.toDouble(), down.y, 0.005)
                assertFalse(touch(ACTION_UP, finger)!!.single().down)
            }
        }
    }

    @Test fun resizeDropsOldGestureAndRestoresFullCanvas() {
        assertNull(touch(ACTION_DOWN, a))
        fit()
        touch(ACTION_DOWN, a)
        assertTrue(fit(1280, 720))
        assertTrue(view.release())
        assertFalse(view.release())
        assertNull(touch(ACTION_MOVE, a))
        assertNull(touch(ACTION_UP, a))
        assertTrue(matrix.isIdentity)
        assertEquals(0.5, touch(ACTION_DOWN, a)!!.single().x, 0.0)
        assertTrue(fit(0, 0))
        assertTrue(view.release())
        assertNull(touch(ACTION_DOWN, a))
    }

    @Test fun sameShapeDecoderChangePreservesThePinchAndItsNormalizedCoordinates() {
        assertTrue(fit())
        val bounds = view.content
        touch(ACTION_DOWN, a)
        val before = touch(add, a, b)!!
        assertFalse(fit(vw = 1920, vh = 1080))
        assertSame(bounds, view.content)
        assertEquals(before, touch(ACTION_MOVE, a, b))
        assertEquals(listOf(true, false), touch(lift, a, b)!!.map { it.down })
        assertFalse(touch(ACTION_UP, a)!!.single().down)
        assertFalse(view.release())
    }

    @Test fun changedShapeWindowOrSessionStillEndsTheGesture() {
        assertTrue(fit())
        touch(ACTION_DOWN, a)
        assertTrue(fit(vw = 1280, vh = 480))
        assertTrue(view.release())
        assertNull(touch(ACTION_MOVE, a))
        touch(ACTION_DOWN, a)
        assertTrue(fit(1280, 480, 1920, 720))
        assertTrue(view.release())
        assertNull(touch(ACTION_MOVE, a))
        touch(ACTION_DOWN, a)
        // An explicit session boundary clears local contacts even with an identical rectangle.
        assertTrue(view.release())
        assertFalse(fit(1280, 480, 1280, 480))
        assertNull(touch(ACTION_MOVE, a))
        assertNull(touch(ACTION_UP, a))
        assertTrue(touch(ACTION_DOWN, a)!!.single().down)
    }

    @Test fun missingDecoderSizeIsNotASameShapeChange() {
        assertTrue(fit(1024, 600))
        assertEquals(12f, view.content!!.top, 0.001f)
        touch(ACTION_DOWN, a)
        assertTrue(fit(1024, 600, 0, 0))
        assertNull(view.content)
        assertTrue(view.release())
        assertTrue(fit(1024, 600, 1920, 1080))
        assertNull(touch(ACTION_MOVE, a))
        assertNull(touch(ACTION_DOWN, a.copy(third = 11f)))
        assertEquals(0.0, touch(ACTION_DOWN, a.copy(third = 12f))!!.single().y, 0.0001)
    }
}
