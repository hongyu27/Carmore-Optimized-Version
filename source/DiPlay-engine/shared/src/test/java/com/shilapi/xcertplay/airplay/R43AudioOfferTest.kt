package com.shilapi.xcertplay.airplay

import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class R43AudioOfferTest {
    private val events = mutableListOf<String>()
    private val config = AirPlayConfig("test", "02:00:00:00:00:02", "02:00:00:00:00:01", "1.0",
        main = AirPlayDisplayConfig(800, 480), microphone = true, mainBufferedAudio = true,
        preferWirelessCarPlayMusic = true)

    private fun session(settings: AirPlayConfig) = AirPlaySession(
        Socket(), settings, AirPlayIdentity.generate(), PairingStore(), null,
        object : AirPlaySessionListener {
            override fun onAudioRouteDiagnostic(session: AirPlaySession, event: String) {
                events += event
                error("observer unavailable")
            }
        }, object : AirPlayMediaHandler {},
    )

    private fun inspect(settings: AirPlayConfig, proposed: List<String>) = session(settings).use { session ->
        val getInfo = session.javaClass.getDeclaredMethod("handle", RtspMessage.Request::class.java)
            .apply { isAccessible = true }
        // Exercise the SETUP decision without opening the timing and event sockets.
        val negotiation = session.javaClass.getDeclaredMethod("reportBufferedNegotiation", List::class.java,
            List::class.java).apply { isAccessible = true }
        repeat(2) {
            val request = RtspMessage.Request("GET", "/info", "RTSP/1.0", emptyMap(), ByteArray(0))
            val response = getInfo.invoke(session, request) as RtspMessage.Response
            assertEquals(200, response.status ?: 200)
            negotiation.invoke(session, proposed, setupEnabledFeatures(settings, proposed))
        }
    }

    @Test fun reportsActualInputMasksAndNegotiationOnceWithoutPeerText() {
        inspect(config.copy(callAtCallRate = true), listOf("private", "mainBuffered"))
        assertEquals(listOf(
            "info opus_default=true opus_speech=true opus_telephony=false media_102=true media_103=true",
            "main_buffered proposed=true enabled=true",
        ), events)
    }

    @Test fun bufferedOfferAndPhoneProposalAreIndependent() {
        inspect(config.copy(microphoneOpus = false, mainBufferedAudio = false), listOf("mainBuffered"))
        inspect(config.copy(microphone = false), listOf("private"))
        assertEquals(listOf(
            "info opus_default=false opus_speech=false opus_telephony=false media_102=true media_103=false",
            "main_buffered proposed=true enabled=false",
            "info opus_default=false opus_speech=false opus_telephony=false media_102=true media_103=true",
            "main_buffered proposed=false enabled=false",
        ), events)
    }

    @Test fun noAdditionalReportsWithoutOptIn() {
        inspect(config.copy(preferWirelessCarPlayMusic = false), listOf("mainBuffered"))
        assertEquals(emptyList<String>(), events)
    }
}
