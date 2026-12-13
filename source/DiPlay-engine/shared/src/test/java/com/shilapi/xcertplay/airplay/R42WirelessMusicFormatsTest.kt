package com.shilapi.xcertplay.airplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class R42WirelessMusicFormatsTest {
    private val base = AirPlayConfig(
        "test", "02:00:00:00:00:01", "02:00:00:00:00:02", "1", AirPlayDisplayConfig(800, 480),
        microphone = true, microphoneOpus = false,
    )

    // Inspect what crosses the wire, including integer widths and nested dictionaries.
    private fun info(config: AirPlayConfig) =
        BplistCodec.decode(BplistCodec.encode(AirPlayInfoPlist.build(config))) as Map<*, *>

    private fun Map<*, *>.rows(key: String) = (this[key] as List<*>).map { it as Map<*, *> }

    @Test fun widerOfferOnlyChangesMusicAndKeepsTheExistingDefaultLatency() {
        for (buffered in listOf(false, true)) {
            val config = base.copy(mainBufferedAudio = buffered)
            val old = info(config)
            val next = info(config.copy(preferWirelessCarPlayMusic = true))
            val musicTypes = if (buffered) listOf(102L, 103L) else listOf(102L)
            fun music(row: Map<*, *>) = row["audioType"] == "media" &&
                (row["type"] == 102L || row["type"] == 103L)
            for (key in listOf("audioFormats", "audioLatencies")) {
                assertEquals(old.rows(key).filterNot(::music), next.rows(key).filterNot(::music))
                assertEquals(musicTypes, next.rows(key).filter(::music).map { it["type"] })
                if (!buffered) assertFalse(next.rows(key).any { it["type"] == 103L })
            }
            assertTrue(next.rows("audioLatencies").any { it["type"] == 102L && it["audioType"] == "default" })
            assertEquals(buffered, "mainBufferedInfo" in next)
            assertEquals(old["features"], next["features"])
            for (row in next.rows("audioFormats").filter(::music)) {
                assertFalse("audioInputFormats" in row)
                val mask = row["audioOutputFormats"] as Long
                assertEquals(0xc00000L, mask)
                for ((bit, rate) in listOf(0x400000L to 44_100, 0x800000L to 48_000)) {
                    val format = AudioStreamCodec.fromFormatBits(mask and bit, (row["type"] as Long).toInt())
                    assertEquals(AudioCodecKind.AAC_LC, format.codec)
                    assertEquals(rate, format.sampleRate)
                    assertEquals(2, format.channels)
                }
            }
        }
    }

    @Test fun defaultOfferKeepsOneRateAndNoAdditionalLatencyRows() {
        for ((rate, mask) in listOf(44_100 to 0x400000L, 48_000 to 0x800000L)) {
            val old = info(base.copy(entertainmentSampleRate = rate, mainBufferedAudio = true))
            for (type in listOf(102L, 103L)) {
                assertEquals(mask, old.rows("audioFormats").single { it["type"] == type }["audioOutputFormats"])
                assertFalse(old.rows("audioLatencies").any { it["type"] == type && it["audioType"] == "media" })
            }
        }
    }

    @Test fun disabledAudioOverridesBothOptions() {
        val muted = base.copy(disableAudioOutput = true, mainBufferedAudio = true, preferWirelessCarPlayMusic = true)
        val offer = info(muted)
        assertFalse("audioFormats" in offer || "audioLatencies" in offer || "mainBufferedInfo" in offer)
        assertEquals(AirPlayInfoPlist.features(base.copy(disableAudioOutput = true)), offer["features"])
        assertFalse(MAIN_BUFFERED_FEATURE in setupEnabledFeatures(muted, listOf(MAIN_BUFFERED_FEATURE)))
    }
}
