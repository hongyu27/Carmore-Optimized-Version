package com.shilapi.xcertplay.airplay

import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class AudioRouteDiagnosticTest {
    private val events = mutableListOf<String>()
    private var commands = 0
    private var setups = 0

    private fun session(buffered: Boolean = false) = AirPlaySession(
        Socket(), AirPlayConfig("test", "02:00:00:00:00:02", "02:00:00:00:00:01", "1.0",
            main = AirPlayDisplayConfig(800, 480), mainBufferedAudio = buffered),
        AirPlayIdentity.generate(), PairingStore(), null,
        object : AirPlaySessionListener {
            override fun onAudioRouteDiagnostic(session: AirPlaySession, event: String) {
                events += event
                if (event.endsWith("unknown")) error("diagnostics unavailable")
            }
            override fun onCommand(session: AirPlaySession, type: String, params: Map<String, Any?>) { commands++ }
        },
        object : AirPlayMediaHandler {
            override fun onBufferedAudio(session: AirPlaySession, stream: Map<String, Any?>): Map<String, Any?>? {
                setups++
                return null
            }
        },
    )

    private fun request(session: AirPlaySession, method: String, body: Map<String, Any?>) {
        val request = RtspMessage.Request(method, "/command", "RTSP/1.0", emptyMap(), BplistCodec.encode(body))
        val response = AirPlaySession::class.java.getDeclaredMethod("handle", RtspMessage.Request::class.java)
            .apply { isAccessible = true }.invoke(session, request) as RtspMessage.Response
        assertEquals(200, response.status ?: 200)
        if (method == "SETUP") assertEquals(emptyList<Any>(), (BplistCodec.decode(response.body) as Map<*, *>)["streams"])
    }

    @Test fun onlyThePreHandlerDeclineIsReportedOnce() {
        val setup = mapOf("streams" to listOf(mapOf("type" to 103, "clientID" to "private", "shk" to ByteArray(32))))
        session().use { session -> repeat(2) { request(session, "SETUP", setup) } }
        assertEquals(0, setups)
        session(buffered = true).use { request(it, "SETUP", setup) }
        assertEquals(1, setups)
        assertEquals(listOf("setup type=103 accepted=false reason=buffered_disabled"), events)
    }

    @Test fun onlyMainAudioChangesReachDiagnosticsEvenWhenTheObserverFails() {
        session().use { session ->
            fun report(id: Int, entity: Any) {
                val resource = mapOf("resourceID" to id, "entity" to entity, "name" to "private")
                request(session, "POST", mapOf("type" to "modesChanged",
                    "params" to mapOf("resources" to listOf(resource))))
            }
            report(1, 1)
            report(2, 1)
            report(2, 1)
            report(2, "private")
            report(2, 98765)
            report(2, 2)
            request(session, "POST", mapOf("type" to "modesChanged", "params" to mapOf(
                "modes" to mapOf("resources" to listOf(mapOf("resourceID" to 2, "entityID" to 0))))))
        }
        assertEquals(7, commands)
        assertEquals(listOf("1", "unknown", "2", "0").map { "modes_changed resource=2 entity=$it" }, events)
    }
}
