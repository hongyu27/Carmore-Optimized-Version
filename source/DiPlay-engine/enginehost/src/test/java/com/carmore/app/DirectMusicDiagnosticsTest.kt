package com.carmore.app

import org.junit.Assert.*
import org.junit.Test

class DirectMusicDiagnosticsTest {
    private val stats = "audio stats audioType=media channel=MEDIA payloadType=102 routeType=2 codec=AAC_LC " +
        "sampleRate=48000 rx=23 dropped=4 underruns=+2 queue=7 maxGapMs=387 sinceRxMs=31 maxWriteMs=52 " +
        "estimatedQueuedFrames=2400 writeErrors=1 decoderDroppedTotal=5 rebuffers=3 artist=private ended=false"

    @Test fun savedDirectChoiceNeverEnablesRecoveryForUsbOrBluetooth() {
        for (mode in WirelessSound.entries) for (useBluetooth in listOf(false, true)) {
            val settings = WirelessCarPlaySettings(enabled = true, sound = mode, useCarBluetooth = useBluetooth)
            for (direct in listOf(true, false)) {
                val path = if (direct) WirelessMusicPath.DIRECT else WirelessMusicPath.HOTSPOT
                val music = mode != WirelessSound.BLUETOOTH && !useBluetooth
                assertEquals(if (music) path else null, settings.audioPlan(true).musicPath(direct))
                assertNull(settings.audioPlan(false).musicPath(direct))
            }
        }
    }

    @Test fun exportComparesNumericMusicWindowsAndTeardownWithoutRawFields() {
        val events = mutableListOf<String>()
        for (path in WirelessMusicPath.entries) {
            val d = PlaybackDiagnostics(events::add, path)
            for (type in listOf(100, 102, 103)) {
                d.audio(stats.replace("102", "$type"))
                assertEquals("music health mode=${path.name.lowercase()} type=$type rx=23 gapMs=387 idleMs=31 " +
                    "under=2 dropped=4 queue=7 queuedMs=50 writeMs=52 errors=1 decDrop=5 refills=3 end=0", events.last())
            }
            d.audio(stats.replace("rx=23", "rx=private").replace("ended=false", "ended=true"))
            assertTrue("rx=-1 " in events.last() && events.last().endsWith("end=1"))
            d.audio(stats.replace(Regex("=\\+?\\d+"), "=999999999").replace("payloadType=999999999", "payloadType=102"))
            assertTrue(events.all { it.length <= 200 && "private" !in it })
        }
        assertEquals(10, events.size)
    }

    @Test fun promptsAndUnsupportedTypesAreIgnoredAndOnlyDirectRecoveryReportsItsTarget() {
        val events = mutableListOf<String>()
        val d = PlaybackDiagnostics(events::add, WirelessMusicPath.DIRECT)
        for (kind in listOf("default", "compatibility", "telephony", "speechrecognition")) {
            d.audio(stats.replace("media", kind))
        }
        d.audio(stats.replace("MEDIA", "NAVIGATION"))
        d.audio(stats.replace("102", "101"))
        PlaybackDiagnostics(events::add).audio(stats)
        assertTrue(events.isEmpty())
        val pause = "Audio: rebuffer paused audioType=media rebufferCount=1 retainedMs=10 directTargetMs=400"
        d.audio(pause)
        PlaybackDiagnostics(events::add, WirelessMusicPath.HOTSPOT).audio(pause)
        assertEquals(listOf("audio rebuffer direct_target_ms=400", "audio rebuffer"), events)
    }

    @Test fun directWindowsExportOnlyNumericFieldsForRealtimeMusic() {
        val events = mutableListOf<String>()
        val line = "Audio: direct music type=102 rate=44100 capacityMs=1100 targetMs=900 " +
            "minMs=44 seqSkip=5 late=1 artist=private ended=true"
        PlaybackDiagnostics(events::add, WirelessMusicPath.HOTSPOT).audio(line)
        PlaybackDiagnostics(events::add).audio(line)
        val direct = PlaybackDiagnostics(events::add, WirelessMusicPath.DIRECT)
        direct.audio(line.replace("102", "103"))
        assertTrue(events.isEmpty())
        direct.audio(line)
        assertEquals("music direct type=102 rate=44100 capacityMs=1100 targetMs=900 " +
            "minMs=44 seqSkip=5 late=1 end=1", events.single())
        direct.audio(line.replace("minMs=44", "minMs=private"))
        assertTrue("minMs=-1" in events.last())
    }
}
