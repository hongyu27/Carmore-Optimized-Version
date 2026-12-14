package com.carmore.app

import android.os.Looper
import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.iap2.message.Iap2Messages
import com.shilapi.xcertplay.iap2.wire.Iap2Frame
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.orchestration.*
import com.shilapi.xcertplay.transport.Iap2IdentificationConfig
import java.io.ByteArrayOutputStream
import java.net.Socket
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Synthetic call and now-playing frames through the real controller, queue and encrypted HID writer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R44CarPlayCallIntegrationTest {
    @Test fun twoCallsWithBufferedMusicProduceOnePauseAndOneResume() {
        val app = RuntimeEnvironment.getApplication()
        val config = AirPlayConfig("test", "test", "", "1", AirPlayDisplayConfig(800, 480))
        val owner = CarPlayController(
            app, CarPlayRuntimeConfig(
                mfiTarget = MfiTarget.LOCAL, transport = CarPlayTransport.WIRELESS,
                identification = Iap2IdentificationConfig(name = "test", modelIdentifier = "test",
                    manufacturer = "test", serialNumber = "test", firmwareVersion = "1",
                    hardwareVersion = "1", carPlayUsbInterfaceNumber = 3),
            ), config, AirPlayIdentity.generate(), PairingStore(), object : AirPlaySessionListener {},
            object : AirPlayMediaHandler {}, {},
        )
        val session = AirPlaySession(Socket(), config, AirPlayIdentity.generate(), PairingStore(), null,
            object : AirPlaySessionListener {}, object : AirPlayMediaHandler {})
        val wire = ByteArrayOutputStream()
        val socket = object : Socket() { override fun getOutputStream() = wire }
        fun field(o: Any, key: String) = o.javaClass.getDeclaredField(key).apply { isAccessible = true }
        field(session, "eventSocket").set(session, socket)
        field(session, "eventCipher").set(session, ControlCipher(ByteArray(32), ByteArray(32)))
        field(owner, "activeSession").set(owner, session)
        val queue = field(owner, "touchExecutor").get(owner) as ExecutorService
        val receive = owner.javaClass.getDeclaredMethod("onRouteFrame", Iap2Frame::class.java).apply { isAccessible = true }
        fun call(id: String, status: Int) {
            receive.invoke(owner, Iap2Messages.buildRaw(0x4155) { string(4, id); u8(2, status) })
        }
        fun settle(ms: Long): List<Int> {
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(Duration.ofMillis(ms))
            queue.submit {}.get(5, TimeUnit.SECONDS)
            main.idle()
            if (wire.size() == 0) return emptyList()
            val plain = ControlCipher(ByteArray(32), ByteArray(32)).decrypt(wire.toByteArray()).data
            return RtspMessage.parseMessages(plain).messages.map {
                ((BplistCodec.decode(it.body) as Map<*, *>)["hidReport"] as ByteArray).single().toInt()
            }
        }
        val sink = AndroidMediaSink(context = app)
        val events = mutableListOf<String>()
        try {
            bindProjectionAudio(owner, sink, 60) { events.add(it) }
            receive.invoke(owner, Iap2Messages.buildRaw(0x5001) {
                group(0) { string(1, "Song") }
                group(1) { u8(0, 1); string(7, "Music") }
            })
            sink.onCarPlayAudioActivity!!.invoke(AudioStreamId(103, "media"), true)
            assertTrue(settle(500).isEmpty())
            call("first", 4)
            assertEquals(listOf(2, 0), settle(320))
            receive.invoke(owner, Iap2Messages.buildRaw(0x5001) { group(1) { u8(0, 2) } })
            call("second", 2)
            call("first", 0)
            assertEquals(listOf(2, 0), settle(2_000))
            call("second", 0)
            assertEquals(listOf(2, 0, 1, 0), settle(800))
            assertTrue(events.containsAll(listOf("priority_start", "pause_confirmed", "restore", "resume_sent=true")))
        } finally {
            session.close()
            owner.close()
            assertTrue(owner.awaitClosed(5_000))
            shadowOf(Looper.getMainLooper()).idle()
            sink.close()
        }
    }
}
