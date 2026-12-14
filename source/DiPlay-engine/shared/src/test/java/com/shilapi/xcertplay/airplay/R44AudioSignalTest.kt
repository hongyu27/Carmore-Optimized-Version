package com.shilapi.xcertplay.airplay

import com.shilapi.xcertplay.airplay.CarPlayAudioSignal.CALL_MODE
import com.shilapi.xcertplay.airplay.CarPlayAudioSignal.PROMPT
import com.shilapi.xcertplay.airplay.CarPlayAudioSignal.SPEECH
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.Socket
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R44AudioSignalTest {
    private val signals = mutableListOf<Pair<CarPlayAudioSignal, Boolean>>()
    private val ducks = mutableListOf<Boolean>()

    private fun session(
        wireless: Boolean = true,
        observerFails: Boolean = false,
        onClosing: (AirPlaySession) -> Unit = {},
    ) = AirPlaySession(
        Socket(), AirPlayConfig("test", "02:00:00:00:00:02", "02:00:00:00:00:01", "1.0",
            main = AirPlayDisplayConfig(800, 480), preferWirelessCarPlayMusic = wireless),
        AirPlayIdentity.generate(), PairingStore(), null,
        object : AirPlaySessionListener {
            override fun onAudioSignal(session: AirPlaySession, signal: CarPlayAudioSignal, active: Boolean) {
                signals += signal to active
                if (observerFails) error("observer unavailable")
            }
        },
        object : AirPlayMediaHandler {
            override fun onAudioDuck(session: AirPlaySession, ducked: Boolean) { ducks += ducked }
            override fun onSessionClosed(session: AirPlaySession) = onClosing(session)
        },
    )

    private class EventSocket : Socket() {
        val output = ByteArrayOutputStream()
        var incoming = ByteArray(0)
        override fun getOutputStream() = output
        override fun getInputStream() = ByteArrayInputStream(incoming)
        fun messages() = RtspMessage.parseMessages(
            ControlCipher(ByteArray(32), ByteArray(32)).decrypt(output.toByteArray()).data,
        ).messages
    }

    private fun AirPlaySession.attachEvent(): EventSocket {
        val event = EventSocket()
        javaClass.getDeclaredField("eventSocket").apply { isAccessible = true }.set(this, event)
        javaClass.getDeclaredField("eventCipher").apply { isAccessible = true }
            .set(this, ControlCipher(ByteArray(32), ByteArray(32)))
        return event
    }

    private fun modes(params: Map<String, Any>) = mapOf("type" to "modesChanged", "params" to params)
    private fun state(id: Int, key: String, value: Any) =
        modes(mapOf("appStates" to listOf(mapOf("appStateID" to id, key to value))))

    private fun AirPlaySession.control(command: Map<String, Any>) {
        val request = RtspMessage.Request("POST", "/command", "RTSP/1.0", emptyMap(), BplistCodec.encode(command))
        val reply = javaClass.getDeclaredMethod("handle", RtspMessage.Request::class.java)
            .apply { isAccessible = true }.invoke(this, request) as RtspMessage.Response
        assertEquals(200, reply.status ?: 200)
    }

    @Test fun malformedOrConflictingFieldsCannotMuteMusic() {
        session().use { session ->
            session.control(state(2, "entity", 42))
            session.control(state(1, "speechMode", 99))
            session.control(state(2, "state", "unknown"))
            session.control(modes(mapOf("appStates" to listOf(
                mapOf("appStateID" to 2, "state" to false, "entity" to 1),
                mapOf("appStateID" to 1, "speechMode" to 2, "entity" to 0),
            ))))
            assertTrue(signals.isEmpty())
            assertFalse(session.canReleaseMainAudioForCarPlay)
        }
    }

    @Test fun partialControlUpdatesKeepCallProtectionThroughSpeechAndGuidance() {
        session().use { session ->
            val event = session.attachEvent()
            session.control(state(2, "state", true))
            session.control(modes(mapOf("resources" to listOf(mapOf("resourceID" to 2, "entity" to 2)))))
            session.control(state(1, "speechMode", 1))
            session.control(mapOf("type" to "duckAudio"))
            session.control(state(1, "speechMode", -1))
            session.control(mapOf("type" to "unduckAudio"))
            session.control(state(3, "state", false))
            assertFalse(session.canReleaseMainAudioForCarPlay)
            session.control(state(2, "state", false))
            assertTrue(session.canReleaseMainAudioForCarPlay)
            assertEquals(listOf(CALL_MODE to true, SPEECH to true, PROMPT to true,
                SPEECH to false, PROMPT to false, CALL_MODE to false), signals)
            assertEquals(listOf(true, false), ducks)
            assertEquals(0, event.output.size())
        }
    }

    @Test fun encryptedEventCommandsDeliverSignalsAndAcknowledgeEachRequestWithoutMediaKeys() {
        session(wireless = false).use { session ->
            val event = session.attachEvent()
            val commands = listOf(
                modes(mapOf("modes" to mapOf("appStates" to listOf(mapOf("appStateID" to 2, "entity" to 1))))),
                state(1, "entity", 1), mapOf("type" to "duckAudio"),
                state(3, "state", false), mapOf("type" to "unduckAudio"),
                state(1, "entity", 0), state(2, "entity", 0),
            )
            val wire = ByteArrayOutputStream()
            commands.forEachIndexed { index, command ->
                val body = BplistCodec.encode(command)
                wire.write(("POST /command RTSP/1.0\r\nCSeq: ${index + 1}\r\n" +
                    "Content-Length: ${body.size}\r\n\r\n").toByteArray())
                wire.write(body)
            }
            event.incoming = ControlCipher(ByteArray(32), ByteArray(32)).encrypt(wire.toByteArray())
            session.javaClass.getDeclaredMethod("runEventRead", Socket::class.java)
                .apply { isAccessible = true }.invoke(session, event)
            assertEquals(listOf(CALL_MODE to true, SPEECH to true, PROMPT to true,
                PROMPT to false, SPEECH to false, CALL_MODE to false), signals)
            val replies = event.messages()
            assertEquals(commands.indices.map { (it + 1).toString() }, replies.map { it.headers["cseq"] })
            assertTrue(replies.all { it.path == "200" })
        }
    }

    @Test fun discretePauseAndPlayEachReleaseAndNeverToggle() {
        session().use { session ->
            assertFalse(session.sendMediaPress(CarPlayMediaButton.PAUSE))
            val event = session.attachEvent()
            assertTrue(session.sendMediaPress(CarPlayMediaButton.PAUSE))
            assertTrue(session.sendMediaPress(CarPlayMediaButton.PLAY))
            val messages = event.messages()
            assertEquals(4, messages.size)
            messages.zip(listOf(2, 0, 1, 0)).forEach { (message, index) ->
                assertEquals("POST", message.method)
                assertEquals("/command", message.path)
                val body = BplistCodec.decode(message.body) as Map<*, *>
                assertEquals("hidSendReport", body["type"])
                assertEquals(AirPlayHid.MEDIA_HID_UID.toString(16), body["uuid"])
                assertArrayEquals(byteArrayOf(index.toByte()), body["hidReport"] as ByteArray)
            }
        }
    }

    @Test fun failingObserverCannotBlockFurtherAudioCommands() {
        session(observerFails = true).use { session ->
            session.control(state(2, "state", true))
            session.control(mapOf("type" to "duckAudio"))
            session.control(mapOf("type" to "unduckAudio"))
            session.control(state(2, "state", false))
            assertEquals(listOf(CALL_MODE to true, PROMPT to true, PROMPT to false, CALL_MODE to false), signals)
            assertEquals(listOf(true, false), ducks)
            assertFalse(session.isClosed)
        }
    }

    @Test fun closingProjectionPreventsBothDelayedKeys() {
        var sentDuringClose: Boolean? = null
        session(onClosing = { sentDuringClose = it.sendMediaPress(CarPlayMediaButton.PLAY) }).use { session ->
            val event = session.attachEvent()
            session.close()
            assertEquals(false, sentDuringClose)
            assertFalse(session.sendMediaPress(CarPlayMediaButton.PAUSE))
            assertFalse(session.sendMediaPress(CarPlayMediaButton.PLAY))
            assertEquals(0, event.output.size())
        }
    }
}
