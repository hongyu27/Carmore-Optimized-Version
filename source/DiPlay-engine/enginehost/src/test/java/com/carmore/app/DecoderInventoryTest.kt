package com.carmore.app

import com.carmore.app.DecoderInventory.Codec
import org.junit.Assert.*
import org.junit.Test

class DecoderInventoryTest {
    private fun DecoderInventory.row(label: String) = section.rows.single { it.first == label }.second

    @Test fun oneDecoderCanCoverMultipleTypesButNotRepeatInOneRow() {
        val report = DecoderInventory.summarize(29, listOf(
            Codec("private-a", listOf("VIDEO/AVC", "video/x-h264", "video/hevc"), hardware = true, software = false),
            Codec("private-b", listOf("video/avc"), hardware = false, software = true),
            Codec("private-c", listOf("video/avc")),
            Codec("private-d", listOf("video/avc"), encoder = true),
            Codec("private-e", listOf("video/avc"), alias = true)
        ))
        assertEquals("硬件 1 / 软件 1 / 未分类 1", report.row("H.264"))
        assertEquals("硬件 1 / 软件 0 / 未分类 0", report.row("H.265"))
        assertEquals("3 个", report.row("解码器合计"))
        assertEquals("硬件 1 / 软件 1 / 未分类 1", report.row("合计分类"))
        assertEquals("1 个", report.row("跳过编码器"))
        assertEquals(true, report.avcListed)
        assertTrue(report.avcLabel.contains("系统已列出"))
        assertFalse(report.section.rows.toString().contains("private"))
    }

    @Test fun duplicateRecordsAndAliasesDoNotInflateTotals() {
        val audio = Codec("private-a", listOf("audio/opus"), hardware = false, software = true)
        val report = DecoderInventory.summarize(33, listOf(audio, audio,
            audio.copy(name = "audio-alias", alias = true), Codec("private-b", listOf("audio/custom"))))
        assertEquals("硬件 0 / 软件 1 / 未分类 0", report.row("Opus"))
        assertEquals("2 个", report.row("解码器合计"))
        assertEquals("硬件 0 / 软件 1 / 未分类 1", report.row("合计分类"))
        assertEquals("无法读取", DecoderInventory.summarize(24, listOf(null)).row("解码器列表"))
    }

    @Test fun legacyVendorNamesDoNotImplyHardwareAndCountsUseExactTypes() {
        val report = DecoderInventory.summarize(27, listOf(
            Codec("OMX.google.vp8.decoder", listOf("video/x-vnd.on2.vp8")),
            Codec("vendor.vp8.software", listOf("video/x-vnd.on2.vp8")),
            Codec("AVC", listOf("video/av01", "audio/mp4a-latm", "audio/opus", "video/mp4v-es")),
            Codec("private", listOf("video/x-vnd.on2.vp9"))
        ))
        assertEquals("估计软件 1 / 未分类 1", report.row("VP8"))
        for (label in listOf("VP9", "AV1", "AAC", "Opus", "MPEG-4")) {
            assertEquals("估计软件 0 / 未分类 1", report.row(label))
        }
        assertEquals(false, report.avcListed)
        assertEquals("系统未列出", report.avcLabel)
    }

    @Test fun failedQueriesAndMissingMimesNeverClaimNoSupport() {
        assertEquals("无法读取", DecoderInventory.summarize(33, null).avcLabel)
        assertEquals("系统未列出", DecoderInventory.summarize(33, emptyList()).avcLabel)
        val partial = DecoderInventory.summarize(33, listOf(null, Codec("private", null)))
        assertNull(partial.avcListed)
        assertEquals("无法读取", partial.row("H.264"))
        val found = DecoderInventory.summarize(33, listOf(null,
            Codec("OMX.google.name", listOf("video/avc"), hardware = true, software = true)))
        assertTrue(found.avcLabel.contains("未分类 1"))
        assertTrue(found.avcLabel.contains("部分"))
    }
}
