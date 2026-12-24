package com.carmore.app

import android.graphics.Matrix
import android.view.MotionEvent
import com.shilapi.xcertplay.airplay.AirPlayContact
import com.shilapi.xcertplay.media.CarPlayTouchMapper
import com.shilapi.xcertplay.media.CarPlayVideoLayout

/** UI thread only. The texture and the full-size touch overlay share one rectangle. */
internal class ProjectionViewport {
    var content: CarPlayVideoLayout? = null
        private set
    private var windowWidth = 0
    private var windowHeight = 0
    private var pictureWidth = 0
    private var pictureHeight = 0
    private var active = 0

    /** On change the owner sends one release for the old gesture before applying [matrix]. */
    fun update(w: Int, h: Int, videoW: Int, videoH: Int, matrix: Matrix): Boolean {
        if (windowWidth == w && windowHeight == h) {
            if (pictureWidth == videoW && pictureHeight == videoH) return false
            // Contacts use fractions of the fitted rectangle. A decoder changing
            // resolution at the same aspect ratio leaves that mapping intact.
            if (content != null && videoW > 0 && videoH > 0 &&
                pictureWidth.toLong() * videoH == pictureHeight.toLong() * videoW
            ) return false
        }
        windowWidth = w
        windowHeight = h
        pictureWidth = videoW
        pictureHeight = videoH
        if (w <= 0 || h <= 0 || videoW <= 0 || videoH <= 0) {
            content = null
            matrix.reset()
            return true
        }
        val rect = CarPlayVideoLayout.fit(videoW, videoH, w, h)
        content = rect
        matrix.setScale(rect.width / w, rect.height / h)
        matrix.postTranslate(rect.left, rect.top)
        return true
    }

    fun release(): Boolean {
        val pressed = active != 0
        active = 0
        return pressed
    }

    inline fun dispatch(event: MotionEvent, send: (List<AirPlayContact>) -> Unit) {
        // Android may deliver a fresh DOWN without the previous UP/CANCEL. Release
        // first, even when the new finger starts in a black bar or reuses the same id.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && release()) send(emptyList())
        contacts(event)?.let(send)
    }

    /** A finger that started outside stays ignored. An accepted one can lift outside. */
    fun contacts(event: MotionEvent): List<AirPlayContact>? {
        val rect = content ?: return null
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) active = 0
        if (active == 0 && action != MotionEvent.ACTION_DOWN) return null
        val index = event.actionIndex
        if (index !in 0 until event.pointerCount) return null
        val bit = 1 shl event.getPointerId(index)
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(index)
                val y = event.getY(index)
                // Ignore the entire transition. A bar must not generate even an
                // extra move for the finger already on the map.
                if (!(x >= rect.left && x < rect.left + rect.width &&
                        y >= rect.top && y < rect.top + rect.height)) return null
                active = active or bit
            }
            MotionEvent.ACTION_POINTER_UP -> if (active and bit == 0) return null
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Unit
            else -> return null
        }
        val contacts = CarPlayTouchMapper.contacts(event, rect, active)
        when (action) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> active = 0
            MotionEvent.ACTION_POINTER_UP -> active = active and bit.inv()
        }
        return contacts
    }
}
