package com.carmore.app

import com.shilapi.xcertplay.airplay.AirPlayConfig
import com.shilapi.xcertplay.airplay.AirPlayInfoPlist
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig
import com.shilapi.xcertplay.airplay.BplistCodec
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class FrameRateTest {
    private val app get() = RuntimeEnvironment.getApplication()

    // Read the same binary /info structure consumed by the phone.
    private fun wire(display: AirPlayDisplayConfig): Map<*, *> {
        val config = AirPlayConfig("CarMore", "00:00:00:00:00:00", "00:00:00:00:00:00", "950.7.1", display)
        val info = BplistCodec.decode(BplistCodec.encode(AirPlayInfoPlist.build(config))) as Map<*, *>
        return (info["displays"] as List<*>).single() as Map<*, *>
    }

    @Test fun fileIsOptInValidatesAndDoesNotLeakAcrossOtherSettings() {
        val file = File(app.filesDir,"carplay-frame-rate")
        file.delete()
        assertEquals(30, CarPlayFrameRate.read(app))
        CarPlayQuality.HD.save(app)
        CarPlayDisplayScale.save(app,110)
        CarPlayFrameRate.save(app,60)
        assertEquals(60, CarPlayFrameRate.read(app))
        assertEquals(CarPlayQuality.HD, CarPlayQuality.read(app))
        assertEquals(110, CarPlayDisplayScale.read(app))
        assertTrue(runCatching { CarPlayFrameRate.save(app,120) }.isFailure)
        assertEquals(60, CarPlayFrameRate.read(app))
        file.writeText("not a number")
        assertEquals(30, CarPlayFrameRate.read(app))
        CarPlayFrameRate.save(app,30)
        assertEquals(30,CarPlayFrameRate.read(app))
    }

    @Test fun negotiationRoundTripsAndOnlyChangesOnReconnection() {
        for (q in CarPlayQuality.entries) {
            CarPlayFrameRate.save(app,60)
            val first = q.display(1024,600,false,100,CarPlayFrameRate.read(app)) { _,_->true }
            CarPlayFrameRate.save(app,30)
            val second = q.display(1024,600,false,100,CarPlayFrameRate.read(app)) { _,_->true }
            assertEquals(60,(wire(first)["maxFPS"] as Number).toInt())
            assertEquals(30,(wire(second)["maxFPS"] as Number).toInt())
            assertEquals(first.widthPixels,(wire(first)["widthPixels"] as Number).toInt())
            assertEquals(first.heightPixels,(wire(first)["heightPixels"] as Number).toInt())
            assertEquals(first.widthPhysicalMm,second.widthPhysicalMm)
            if(q != CarPlayQuality.AUTO) assertEquals(second,first.copy(fps=30))
        }
    }

    @Test fun b9560FullHd60DoesNotUpscaleAnUnconfirmedPresetToAnIntermediateSize() {
        val full = CarPlayQuality.FULL_HD
        for (largeSupported in listOf(false, null)) {
            val display = full.display(1024, 600, false, 110, 60) { w, _ ->
                if (w > 1280) largeSupported else true
            }
            assertEquals(1024 to 600, display.widthPixels to display.heightPixels)
            assertEquals(60, (wire(display)["maxFPS"] as Number).toInt())
            assertEquals(1024, (wire(display)["widthPixels"] as Number).toInt())
            assertEquals(600, (wire(display)["heightPixels"] as Number).toInt())
        }
        val high = full.display(1024, 600, false, 110, 60) { _, _ -> true }
        assertEquals(1842 to 1080, high.widthPixels to high.heightPixels)
        val thirty = full.display(1024, 600, false, 110, 30) { w, _ -> w <= 1280 }
        assertEquals(1228 to 720, thirty.widthPixels to thirty.heightPixels)
    }

    @Test fun manualSixtyValidatesSmallerPresetsOnWideAndLowMemoryScreens() {
        for (q in listOf(CarPlayQuality.FULL_HD, CarPlayQuality.HD)) {
            val wide = q.display(2560, 720, false, 100, 60) { w, _ -> w <= 960 }
            assertEquals(960 to 270, wide.widthPixels to wide.heightPixels)
            assertEquals(60, wide.fps)
            val unknown = q.display(1024, 600, false, 100, 60)
            assertTrue(unknown.widthPixels <= 960 && unknown.heightPixels <= 540)
            val low = q.display(1024, 600, true, 100, 60) { _, _ -> true }
            assertTrue(low.widthPixels <= 960 && low.heightPixels <= 540)
            val restricted = q.display(1024, 600, false, 100, 60) { w, h ->
                w == 1228 && h == 720
            }
            assertEquals(1228 to 720, restricted.widthPixels to restricted.heightPixels)
        }
    }

    @Test fun automatic60RespectsAspectRatioHardwareAndLowRamAcrossSizes() {
        val auto=CarPlayQuality.AUTO
        for ((w,h) in listOf(800 to 480,1024 to 600,1280 to 720,1920 to 720,2560 to 720,1920 to 1080)) {
            for (low in listOf(true,false)) for(scale in listOf(80,100,140)) {
                val d=auto.display(w,h,low,scale,60) { _,_->true }
                assertEquals(60,d.fps)
                assertTrue(d.widthPixels<=w && d.heightPixels<=h)
                assertTrue(d.widthPixels<=if(low)960 else 1920)
                assertTrue(d.heightPixels<=if(low)540 else 720)
                assertEquals(w.toDouble()/h,d.widthPixels.toDouble()/d.heightPixels,0.028)
                assertEquals(0,d.widthPixels%2+d.heightPixels%2)
            }
        }
        val native=auto.display(1024,600,false,100,60) { _,_->true }
        assertEquals(1024 to 600,native.widthPixels to native.heightPixels)
        val fallback=auto.display(2560,720,false,100,60) { w,_->w<=960 }
        assertEquals(960 to 270,fallback.widthPixels to fallback.heightPixels)
        assertEquals(960,auto.display(2560,720,false,100,60).widthPixels)
        assertEquals(30,auto.display(1024,600,false,100,55).fps)
        assertEquals(30,auto.display(1024,600,false,100).fps)
    }
}
