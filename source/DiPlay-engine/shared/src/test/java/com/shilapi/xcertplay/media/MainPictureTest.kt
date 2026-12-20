package com.shilapi.xcertplay.media

import android.media.MediaFormat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class MainPictureTest {
    private fun size(w: Int = 1920, h: Int = 1088) =
        MediaFormat.createVideoFormat("video/avc", w, h)
    @Test fun visibleAreaUsesInclusiveCropNotStrideOrCodecPadding() {
        val f = size().apply {
            setInteger("stride", 2048)
            setInteger("crop-left", 16)
            setInteger("crop-right", 1903)
            setInteger("crop-top", 4)
            setInteger("crop-bottom", 1083)
        }
        assertEquals(MainPicture(1888, 1080), MainPicture.from(f))
        assertEquals(MainPicture(1280, 480), MainPicture.from(size(1280, 480)))
    }

    @Test fun brokenOutputNeverReplacesTheLastKnownShape() {
        assertNull(MainPicture.from(MediaFormat()))
        assertNull(MainPicture.from(size(0, 720)))
        assertNull(MainPicture.from(size(1280, 99999999)))
        assertNull(MainPicture.from(size().apply { setInteger("crop-right", -1) }))
        assertNull(MainPicture.from(size().apply {
            setInteger("crop-left", 1920)
            setInteger("crop-right", Int.MAX_VALUE)
            setInteger("crop-top", 0)
            setInteger("crop-bottom", 1080)
        }))
    }
}
