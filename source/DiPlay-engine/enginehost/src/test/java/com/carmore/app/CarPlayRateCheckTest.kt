package com.carmore.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class CarPlayRateCheckTest {
    private fun check(hz: Float? = 59.94f, light: Boolean = false, q: CarPlayQuality = CarPlayQuality.AUTO,
                      width: Int = 2560, supports: (Int, Int) -> Boolean? = { _, _ -> true }) =
        CarPlayRateCheck.assess(width,720,hz,false,light,q,60,supports,"暂无动态样本").rows.toMap()

    @Test fun refreshAndDecodeMustBothBeAvailableBeforePromisingEvenNominalSupport() {
        for (hz in listOf(59.94f,60f,120f)) assertTrue(check(hz).getValue("硬件建议").contains("标称条件满足"))
        for (hz in listOf(30f,50f,58.8f)) assertTrue(check(hz).getValue("硬件建议").contains("刷新率不足"))
        for (hz in listOf(null, Float.NaN, 0f)) assertTrue(check(hz).getValue("硬件建议").contains("信息不全"))
        assertTrue(check(width=0).getValue("硬件建议").contains("信息不全"))
        assertTrue(check { _,_->null }.getValue("硬件建议").contains("未确认"))
        assertTrue(check { _,_->false }.getValue("硬件建议").contains("未通过"))
    }

    @Test fun keepsWideAspectAndRecommendsSmallerSizeWhenNativeIsTooExpensive() {
        val report = check(q=CarPlayQuality.NATIVE) { w,_->w<=1280 }
        assertTrue(report.getValue("当前画质试 60 帧").contains("2560×720"))
        assertTrue(report.getValue("自动档预计").contains("1280×360"))
        assertTrue(report.getValue("硬件建议").contains("建议改为自动"))
        assertTrue(check(q=CarPlayQuality.NATIVE) { w,_->if(w>1920) false else null }
            .getValue("硬件建议").contains("自动档能力未知"))
        assertTrue(check(light=true).getValue("自动档预计").contains("960×270"))
        assertTrue(check(light=true) { w,_->w<=800 }.getValue("自动档预计").contains("800×224"))
        assertTrue(check(light=true,q=CarPlayQuality.NATIVE).getValue("硬件建议").contains("内存有限"))
    }

    @Test fun fullHdExplainsFallbackAndDoesNotClaimThePresetIsSupported() {
        val report = CarPlayRateCheck.assess(1024, 600, 60f, false, false,
            CarPlayQuality.FULL_HD, 60, { w, _ -> w <= 1280 }, "").rows.toMap()
        assertTrue(report.getValue("当前选择").contains("超清"))
        assertTrue(report.getValue("当前画质试 60 帧").contains("1024×600"))
        assertTrue(report.getValue("选档原因").contains("较大尺寸未确认"))
        assertTrue(report.getValue("硬件建议").contains("预计尺寸"))
    }

    @Test fun lightModeDoesNotDependOnMomentaryMemoryPressure() {
        val twoGb = 2L*1024*1024*1024
        assertTrue(CarPlayFrameRate.lightMode(false,twoGb))
        assertFalse(CarPlayFrameRate.lightMode(false,twoGb+1))
        assertTrue(CarPlayFrameRate.lightMode(true,2*twoGb))
        assertFalse(CarPlayFrameRate.lightMode(false,0))
    }

    @Test fun realReportExportsReadOnlyCheckEvenWhenLoggingIsOff() {
        val app = RuntimeEnvironment.getApplication()
        CarPlayDiagnostics.setEnabled(app, false)
        CarPlayFrameRate.save(app,30)
        CarPlayQuality.SMOOTH.save(app)
        val report = HeadUnitCheck.scan(app)
        val section = report.sections.single { it.title == "CarPlay 60 帧检查" }.rows.toMap()
        assertTrue(section.getValue("当前选择").contains("流畅 · 30 帧"))
        assertTrue(section.getValue("最近投屏").contains("日志已关闭"))
        assertTrue(report.toText().contains("流畅条件"))
        assertEquals(30,CarPlayFrameRate.read(app))
        assertEquals(CarPlayQuality.SMOOTH,CarPlayQuality.read(app))
        assertFalse(CarPlayDiagnostics.enabled(app))
    }
}
