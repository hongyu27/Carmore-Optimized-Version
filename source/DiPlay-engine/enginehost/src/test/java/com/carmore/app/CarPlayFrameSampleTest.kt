package com.carmore.app

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class CarPlayFrameSampleTest {
    private val now = 1_800_000_000_000L
    private fun line(t: Int, event: String) = "${now - 90_000 + t} elapsed=$t $event"
    private val display = "display pixels=1280x720 scale=3 quality=AUTO fps=60"
    private val good = "video health windowMs=5000 rxFps=59.8 queuedFps=59.6 surfaceFps=59.4 gapMs=25 recoveries=0"
    private fun series(event: String = good, from: Int = 0) =
        (1..3).map { line(from + it * 5000, event) }
    private fun read(lines: List<String>) = CarPlayFrameSample.summarize(lines.asSequence(), now)
    private fun waitForSample(lines: List<String>) {
        val result = read(lines)
        assertTrue(result, "30 秒" in result && "样本不足" in result)
        assertFalse(result, "不支持" in result)
    }

    @Test fun reportsOnlyKnownValuesAndSeparatesReceivedFromHandedOff() {
        val result = read(listOf(line(0, "attempt transport=WIRELESS retry=0"),
            line(0, "wireless_setup mode=direct selected=FAKE_TITLE"),
            line(0, display)) + series() + line(16000, "disconnect manual transport=WIRELESS"))
        listOf("Wi-Fi 直连", "上次", "收到 59.8", "提交显示 59.4", "接近 60 帧", "目测").forEach {
            assertTrue(result, it in result)
        }
        assertFalse("FAKE_TITLE" in result)
    }

    @Test fun showsOnlyValidatedDimensionsFromTheSameAttempt() {
        val selected = line(0, "display pixels=1024x600 fps=60 layout_ms=160 reason=FALLBACK")
        val fit = line(500, "fit window=1024x600 video=1024x600 content=1024.0x600.0 offset=0.0,0.0")
        val result = read(listOf(selected, fit) + series())
        assertTrue(result, result.contains("请求 1024×600") && result.contains("解码 1024×600"))
        assertTrue(result, result.contains("较大尺寸未确认"))
        val next = read(listOf(selected, fit) + series() + line(20000, display) + series(from = 20000))
        assertTrue(next, next.contains("请求 1280×720") && !next.contains("1024×600"))
        val broken = read(listOf(line(0, "display pixels=FAKE_TITLE fps=60 reason=FAKE_TITLE"),
            line(500, "fit window=1024x600 video=FAKE_TITLE")) + series())
        assertFalse(broken, broken.contains("FAKE_TITLE"))
    }

    @Test fun longSessionRetainsNegotiatedModeButNeverReopensAfterAnExplicitStop() {
        val tagged = series(good + " target=60 link=usb")
        assertTrue("USB 60 帧" in read(tagged))
        assertTrue("接近 60" in read(listOf(line(0,display)) + tagged))
        for (stop in listOf("attempt transport=WIRED", "hold started transport=WIRED",
            "disconnect manual transport=WIRED", "session ended transport=WIRED")) {
            waitForSample(listOf(line(0,stop)) + tagged)
        }
        waitForSample(listOf(line(0,display.replace("fps=60","fps=30"))) + tagged)
    }

    @Test fun newestDisplayWinsAndThirtyFpsNeverCertifiesSixty() {
        val result = read(listOf(line(0, display)) + series() +
            line(20000, "attempt transport=WIRED retry=0") +
            line(20000, display.replace("fps=60", "fps=30")) +
            series(good.replace("59.", "29."), 20000))
        assertTrue(result, "USB 30 帧" in result && "仅测到 30" in result)
        assertFalse("接近 60" in result)
        waitForSample(listOf(line(0, display)) + series() + line(21000, "attempt transport=WIRELESS retry=0"))
    }

    @Test fun distinguishesSlowInputFromLowOutputAndLongGaps() {
        val prefix = listOf(line(0, "wireless_setup mode=hotspot auto=true"), line(0, display))
        val lowInput = read(prefix + series(good.replace("59.", "29.")))
        assertTrue(lowInput, "车机热点" in lowInput && "来帧不足" in lowInput)
        for (event in listOf(good.replace("59.4", "32.6"), good.replace("gapMs=25", "gapMs=240"),
            good.replace("recoveries=0", "recoveries=1"), good.replace("59.6", "45.3"))) {
            val result = read(prefix + series(event))
            assertTrue(result, "试 30 帧" in result && "接近 60" !in result)
        }
    }

    @Test fun missingStaleBrokenAndBackgroundWindowsAreInconclusive() {
        val prefix = listOf(line(0, display))
        waitForSample(series())
        waitForSample(prefix + series().take(2))
        waitForSample(prefix + series(good.replace("59.", "0.")))
        waitForSample(prefix + series(good.replace("59.4", "NaN")))
        waitForSample(prefix + series(good.replace("59.4", "0.0")))
        waitForSample(prefix + series().take(2) + line(25000, good))
        waitForSample(prefix + series().take(2) + line(11000, "hold started transport=WIRED") + line(15000, good))
        waitForSample(prefix + series() + line(17000, "video decoder_error"))
        val old = CarPlayFrameSample.summarize((prefix + series()).asSequence(), now + 86_400_000)
        assertTrue(old, "样本不足" in old)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class CarPlayFrameSampleFileTest {
    @Test fun optOutRotationTruncationAndBoundedRead() {
        val app = RuntimeEnvironment.getApplication()
        val dir = app.filesDir
        val enabled = File(dir, "carplay-log-setting")
        val current = File(dir, "carplay-session.log")
        val previous = File(dir, "carplay-session.previous.log")
        val start = System.currentTimeMillis() - 20000
        val display = "$start elapsed=0 display pixels=800x480 fps=60\n"
        val samples = (1..3).joinToString("") {
            "${start + it * 5000} elapsed=${it * 5000} video health windowMs=5000 rxFps=60.0 " +
                "queuedFps=60.0 surfaceFps=60.0 gapMs=18 recoveries=0\n"
        }
        enabled.writeText("on")
        previous.writeText(display + samples)
        assertTrue("样本不足" in CarPlayFrameSample.summarize(app))
        previous.writeText(display)
        current.writeText(samples)
        assertTrue("接近 60" in CarPlayFrameSample.summarize(app))
        assertEquals(samples, current.readText())
        assertEquals(display, previous.readText())
        enabled.writeText("off")
        assertTrue("已关闭" in CarPlayFrameSample.summarize(app))
        enabled.writeText("on")
        current.writeText(samples.trimEnd())
        assertTrue("样本不足" in CarPlayFrameSample.summarize(app))
        current.writeText(display + "0 elapsed=0 ignored\n".repeat(4096) + samples)
        assertTrue("样本不足" in CarPlayFrameSample.summarize(app))
    }
}
