package com.shilapi.xcertplay.airplay

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class R42AudioRouteEventsTest {
    private val events = mutableListOf<String>()
    private var eligible = 0
    private val duringSetup = mutableListOf<Boolean>()

    private fun session(enabled: Boolean = true, muted: Boolean = false) = AirPlaySession(
        Socket(), AirPlayConfig("test", "02:00:00:00:00:02", "02:00:00:00:00:01", "1.0",
            main = AirPlayDisplayConfig(800, 480), mainBufferedAudio = true,
            preferWirelessCarPlayMusic = enabled, disableAudioOutput = muted),
        AirPlayIdentity.generate(), PairingStore(), null,
        object : AirPlaySessionListener {
            override fun onAudioRouteDiagnostic(session: AirPlaySession, event: String) { events += event }
            override fun onMainAudioAvailableToRelease(session: AirPlaySession) {
                eligible++
                error("observer unavailable")
            }
        },
        object : AirPlayMediaHandler {
            override fun onAudio(session: AirPlaySession, type: Int, stream: Map<String, Any?>): Map<String, Any?> {
                duringSetup += session.canReleaseMainAudioForCarPlay
                return mapOf("type" to type)
            }
            override fun onBufferedAudio(session: AirPlaySession, stream: Map<String, Any?>) =
                onAudio(session, 103, stream)
        },
    )

    private class EventSocket : Socket() {
        val bytes = ByteArrayOutputStream()
        var incoming = ByteArray(0)
        override fun getOutputStream() = bytes
        override fun getInputStream() = ByteArrayInputStream(incoming)
        fun messages() = RtspMessage.parseMessages(
            ControlCipher(ByteArray(32), ByteArray(32)).decrypt(bytes.toByteArray()).data).messages
    }

    private fun AirPlaySession.ready(): EventSocket {
        val event = EventSocket()
        for ((key, value) in listOf("eventSocket" to event, "eventCipher" to ControlCipher(ByteArray(32), ByteArray(32)))) {
            javaClass.getDeclaredField(key).apply { isAccessible = true }.set(this, value)
        }
        return event
    }

    private fun AirPlaySession.request(method: String, body: Map<String, Any?>) {
        val request = RtspMessage.Request(method, "/command", "RTSP/1.0", emptyMap(), BplistCodec.encode(body))
        val response = javaClass.getDeclaredMethod("handle", RtspMessage.Request::class.java)
            .apply { isAccessible = true }.invoke(this, request) as RtspMessage.Response
        assertEquals(200, response.status ?: 200)
    }

    private fun modes(params: Map<String, Any?>) = mapOf("type" to "modesChanged", "params" to params)
    private fun owner(entity: Any, permanent: Any? = null): Map<String, Any?> {
        val item = mutableMapOf("resourceID" to 2, "entity" to entity)
        if (permanent != null) item["permanentEntity"] = permanent
        return modes(mapOf("resources" to listOf(item)))
    }

    @Test fun onlyConfirmedCarOwnershipAndEnabledOutputAllowOneUntake() {
        for (session in listOf(session(enabled = false), session(muted = true))) session.use {
            val event = it.ready()
            it.request("POST", owner(2))
            assertFalse(it.releaseMainAudioForCarPlay())
            assertEquals(0, event.bytes.size())
        }
        session().use {
            val event = it.ready()
            assertFalse(it.releaseMainAudioForCarPlay())
            for (blocked in listOf(owner(1), owner(0), owner("private"), owner(2, 1), owner(2, "private"))) {
                it.request("POST", blocked)
                assertFalse(it.releaseMainAudioForCarPlay())
            }
            it.request("POST", owner(2, 2))
            assertEquals(1, eligible)
            assertTrue(it.releaseMainAudioForCarPlay())
            it.request("POST", owner(2))
            assertFalse(it.releaseMainAudioForCarPlay())
            val sent = event.messages().single()
            assertEquals("/command", sent.path)
            assertEquals(mapOf("type" to "changeModes", "params" to mapOf("resources" to listOf(
                mapOf("resourceID" to 2L, "transferType" to 2L)))), BplistCodec.decode(sent.body))
            assertTrue(events.none { entry -> "private" in entry })
        }
    }

    @Test fun lateChannelIsRetryableAndClosedSessionCannotSend() {
        session().use {
            it.request("POST", owner(2))
            assertFalse(it.releaseMainAudioForCarPlay())
            assertEquals(0, eligible)
            it.ready()
            assertTrue(it.releaseMainAudioForCarPlay())
        }
        session().use {
            it.ready()
            it.request("POST", owner(2))
            it.close()
            assertFalse(it.releaseMainAudioForCarPlay())
        }
    }

    @Test fun speechAndCallsRemainProtectedAcrossPartialChanges() {
        session().use { session ->
            session.ready()
            fun state(id: Int, field: String, value: Any) = session.request("POST", modes(
                mapOf("appStates" to listOf(mapOf("appStateID" to id, field to value)))))
            state(1, "speechMode", 1)
            session.request("POST", owner(2))
            assertFalse(session.releaseMainAudioForCarPlay())
            state(2, "state", true)
            state(1, "speechMode", -1)
            assertFalse(session.releaseMainAudioForCarPlay())
            state(2, "state", false)
            assertTrue(session.canReleaseMainAudioForCarPlay)
            session.request("POST", owner(1))
            assertFalse(session.releaseMainAudioForCarPlay())
        }
    }

    @Test fun onlyAnIdleEntityClearsSpeechOrCallProtection() {
        session().use { session ->
            session.ready()
            session.request("POST", owner(2))
            for (id in listOf(1, 2)) {
                fun appState(entity: Any) = session.request("POST", modes(mapOf("appStates" to listOf(
                    mapOf("appStateID" to id, "entity" to entity)))))
                for (active in listOf(1, 2, 99, "private")) {
                    appState(active)
                    assertFalse(session.releaseMainAudioForCarPlay())
                }
                appState(0)
                assertTrue(session.canReleaseMainAudioForCarPlay)
                session.request("POST", modes(mapOf("appStates" to listOf(
                    mapOf("appStateID" to id, "entity" to 1, "state" to false)))))
                assertFalse(session.releaseMainAudioForCarPlay())
                appState(0)
            }
            assertTrue(events.none { entry -> "private" in entry })
        }
    }

    @Test fun eachMainStreamBlocksDuringSetupAndUntilTeardown() {
        session().use { session ->
            session.ready()
            session.request("POST", owner(2))
            for (type in listOf(100, 102, 103)) {
                val body = mapOf("streams" to listOf(mapOf("type" to type, "audioType" to "telephony")))
                session.request("SETUP", body)
                assertFalse(session.releaseMainAudioForCarPlay())
                assertTrue("setup type=$type stage=requested" in events)
                session.request("TEARDOWN", body)
                assertTrue(session.canReleaseMainAudioForCarPlay)
            }
            assertEquals(listOf(false, false, false), duringSetup)
        }
    }

    @Test fun eventRepliesMatchOnlyOurCseqAndInboundModesStillGetAcknowledged() {
        session().use { session ->
            val event = session.ready()
            session.request("POST", owner(2))
            assertTrue(session.sendCommand(mapOf("type" to "showUI")))
            assertTrue(session.releaseMainAudioForCarPlay())
            val body = BplistCodec.encode(owner(1))
            val wire = "RTSP/1.0 400 private\r\nCSeq: 1\r\n\r\n" +
                "RTSP/1.0 200 OK\r\nCSeq: 2\r\n\r\n" +
                "RTSP/1.0 500 private\r\nCSeq: 2\r\n\r\n" +
                "POST /command RTSP/1.0\r\nCSeq: 77\r\nContent-Length: ${body.size}\r\n\r\n"
            event.incoming = ControlCipher(ByteArray(32), ByteArray(32)).encrypt(wire.toByteArray() + body)
            session.javaClass.getDeclaredMethod("runEventRead", Socket::class.java)
                .apply { isAccessible = true }.invoke(session, event)
            assertEquals(listOf("modes_changed resource=2 entity=2", "change_modes response=ok",
                "modes_changed resource=2 entity=1"), events)
            assertEquals("200", event.messages().last().path)
            assertEquals("77", event.messages().last().headers["cseq"])
        }
    }
}
