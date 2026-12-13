package com.shilapi.xcertplay.orchestration

import android.bluetooth.BluetoothManager
import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.iap2.session.Iap2Session
import com.shilapi.xcertplay.transport.BlockingDuplexByteStream
import com.shilapi.xcertplay.transport.Iap2IdentificationConfig
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R41MediaHandoffGateTest {
    @Test fun activationRequestAndRenderedFallbackAllKeepBluetoothMedia() = Run().use { run ->
        run.activate()
        run.assertNoHandoff()
        run.request()
        assertTrue(run.flag("wirelessHandoffRequested").get())
        run.assertNoHandoff()
        run.fallback()
        assertTrue(run.flag("wirelessHandoffFellBack").get())
        run.assertNoHandoff()
        // A real tunnel can still take over after the video-only fallback.
        run.ready()
        run.assertCompleted(expectedIsolations = 1)
    }

    @Test fun tunnelAloneWaitsForTheCurrentPhonesRequestAndDuplicatesDoNotRetrigger() = Run().use { run ->
        run.activate()
        run.ready()
        assertTrue(run.flag("wirelessTunnelReady").get())
        run.assertNoHandoff()
        run.request()
        run.assertCompleted(expectedIsolations = 1)
        run.ready()
        run.request()
        assertEquals(1, run.isolations.get())
    }

    @Test fun disablingIsolationDoesNotPreventTheTransportHandoff() = Run(isolate = false).use { run ->
        run.activate()
        run.request()
        run.ready()
        run.assertCompleted(expectedIsolations = 0)
    }

    @Test fun anotherSessionCannotInheritTheOldDisableBluetoothRequest() = Run().use { run ->
        run.activate()
        run.request()
        run.activateReplacement()
        run.ready()
        run.assertCompleted(expectedIsolations = 0)
    }

    @Test fun closedSessionCannotIsolateEvenIfTheTunnelBecomesReady() = Run().use { run ->
        run.activate()
        run.request()
        run.session.close()
        run.ready()
        run.assertCompleted(expectedIsolations = 0)
    }

    @Test fun readyTunnelClosedBeforeTheRequestCannotIsolateWhileStillReferenced() = Run().use { run ->
        run.activate()
        run.ready()
        run.tunnel.close()
        assertTrue(run.tunnel.isClosed)
        run.request()
        run.assertCompleted(expectedIsolations = 0)
    }

    @Test fun staleGenerationReplacedChannelAndFailedRunCannotArmHandoff() = Run().use { run ->
        run.activate()
        run.request()
        run.ready(generation = run.generation - 1)
        Iap2Session.openTunnel(IdleStream()).use { old -> run.ready(channel = old) }
        assertFalse(run.flag("wirelessTunnelReady").get())
        run.flag("wirelessFailureReported").set(true)
        run.ready()
        assertFalse(run.flag("wirelessActiveReported").get())
        run.assertNoHandoff()
    }

    @Test fun nativeMusicWaitsForTheVisibleFrameEvenAfterWifiTakesOver() =
        Run(isolate = false, preferMusic = true).use { run ->
            run.activate()
            run.reportMainAudio()
            assertTrue(run.session.canReleaseMainAudioForCarPlay)
            run.request()
            run.ready()
            run.assertCompleted(expectedIsolations = 0)
            assertSame(run.session, run.musicOwner)
            run.assertCommands()
            run.render()
            run.assertCommands("changeModes")
        }

    @Test fun inactiveProjectionAndLaterSourceChangesNeverTakeOverAudio() {
        for (background in listOf(true, false)) {
            Run(isolate = false, preferMusic = true).use { run ->
                run.activate()
                run.request()
                run.ready()
                run.assertCompleted(expectedIsolations = 0)
                if (background) run.hide() else run.expire()
                run.render()
                run.reportMainAudio()
                run.assertCommands()
            }
        }
    }

    @Test fun videoOnlyFallbackCannotOfferMusicUntilTheRealTunnelTakesOver() =
        Run(isolate = false, preferMusic = true).use { run ->
            run.activate()
            run.reportMainAudio()
            run.request()
            run.fallback()
            assertTrue(run.flag("wirelessHandoffFellBack").get())
            run.ready(generation = run.generation - 1)
            assertNull(run.musicOwner)
            run.assertCommands()
            run.ready()
            run.assertCompleted(expectedIsolations = 0)
            run.assertCommands("changeModes")
        }

    @Test fun currentSessionCanReportItsMainAudioAfterTheHandoffAndFirstFrame() =
        Run(isolate = false, preferMusic = true).use { run ->
            run.activate()
            run.render()
            run.request()
            run.ready()
            run.assertCompleted(expectedIsolations = 0)
            run.assertCommands()
            run.reportMainAudio()
            run.assertCommands("changeModes")
        }

    @Test fun replacedSessionCannotOfferMusicOrPassItsRequestToTheNewSession() =
        Run(isolate = false, preferMusic = true).use { run ->
            run.activate()
            run.request()
            val replacement = run.activateReplacement()
            run.render(replacement)
            run.ready()
            run.assertCompleted(expectedIsolations = 0)
            run.reportMainAudio(run.session)
            run.reportMainAudio(replacement)
            run.assertCommands()
        }

    @Test fun tunnelLostBeforeTheFrameCannotOfferMusic() =
        Run(isolate = false, preferMusic = true).use { run ->
            run.activate()
            run.reportMainAudio()
            run.request()
            run.ready()
            run.assertCompleted(expectedIsolations = 0)
            run.tunnel.close()
            run.render()
            run.assertCommands()
        }

    @Test fun optingOutOfNativeMusicStillCompletesTheTransportWithoutChangingModes() {
        // The host passes preferMusic=false when the driver selects the car's Bluetooth player.
        for ((prefer, muted) in listOf(false to false, true to true)) {
            Run(isolate = false, preferMusic = prefer, disableAudio = muted).use { run ->
                run.activate()
                run.reportMainAudio()
                run.render()
                run.request()
                run.ready()
                run.assertCompleted(expectedIsolations = 0)
                assertNull(run.musicOwner)
                run.assertCommands()
            }
        }
    }

    /** No radio or socket traffic. Only the real controller's handoff worker closes the bootstrap. */
    private class IdleStream : BlockingDuplexByteStream {
        val closed = CountDownLatch(1)
        override fun send(data: ByteArray) = Unit
        override fun recv(maxBytes: Int, timeoutMillis: Long): ByteArray? =
            if (closed.await(timeoutMillis, TimeUnit.MILLISECONDS)) ByteArray(0) else null
        override fun close() = closed.countDown()
    }

    private class Run(
        isolate: Boolean = true,
        preferMusic: Boolean = false,
        disableAudio: Boolean = false,
    ) : Closeable {
        private val app = RuntimeEnvironment.getApplication()
        private val config = AirPlayConfig("test", "test", "", "1", AirPlayDisplayConfig(800, 480),
            preferWirelessCarPlayMusic = preferMusic, disableAudioOutput = disableAudio)
        private val identity = AirPlayIdentity.generate()
        private val media = object : AirPlayMediaHandler {}
        private val controller = CarPlayController(
            app, CarPlayRuntimeConfig(
                mfiTarget = MfiTarget.LOCAL, transport = CarPlayTransport.WIRELESS,
                isolateWirelessBluetoothMedia = isolate, allowBluetoothRadioSuspend = false,
                identification = Iap2IdentificationConfig("test", "test", "test", "test", "1", "1", 3),
            ), config, identity, PairingStore(), object : AirPlaySessionListener {}, media, {},
        )

        private fun field(name: String) = controller.javaClass.getDeclaredField(name).apply { isAccessible = true }
        private fun method(name: String, vararg arguments: Class<*>) =
            controller.javaClass.getDeclaredMethod(name, *arguments).apply { isAccessible = true }
        fun flag(name: String) = field(name).get(controller) as AtomicBoolean
        val musicOwner get() = field("musicHandoffComplete").get(controller) as AirPlaySession?
        private val events = ByteArrayOutputStream()

        val generation = (field("wirelessGeneration").get(controller) as AtomicInteger).incrementAndGet()
        val isolations = AtomicInteger()
        private val bootstrap = IdleStream()
        val tunnel = Iap2Session.openTunnel(IdleStream())
        private val isolatedBeforeBootstrapClose = AtomicBoolean()
        private val watchdog = FirstTcpWatchdog(AirPlayListenerIdentity(generation),
            schedule = { _, _ -> error("unexpected first TCP timer") }, onTimeout = { fail("unexpected timeout") })
        private val listener = method("wirelessSessionListener", Integer.TYPE, FirstTcpWatchdog::class.java)
            .invoke(controller, generation, watchdog) as AirPlaySessionListener
        private fun newSession() = AirPlaySession(Socket(), config, identity, PairingStore(), null, listener, media)
        val session = newSession()
        private var replacement: AirPlaySession? = null

        init {
            val phase = field("phase")
            phase.set(controller, phase.type.enumConstants!!.single { it.toString() == "WIRELESS" })
            val adapter = app.getSystemService(BluetoothManager::class.java)!!.adapter
            field("wirelessMediaPeer").set(controller, adapter.getRemoteDevice("02:00:00:00:00:01"))
            field("csm").set(controller, Iap2Session.openWireless(bootstrap))
            field("wirelessTunnelChannel").set(controller, tunnel)
            @Suppress("UNCHECKED_CAST")
            val proof = field("wirelessConnectionProof").get(controller) as WirelessConnectionProof<AirPlaySession>
            proof.begin(generation) {}
            controller.mediaIsolationListener = {
                if (it == "handoff") {
                    if (bootstrap.closed.count != 0L) isolatedBeforeBootstrapClose.set(true)
                    isolations.incrementAndGet()
                }
            }
        }

        fun hide() { controller.musicProjectionVisible = false }
        fun expire() {
            field("musicHandoffAt").setLong(controller, android.os.SystemClock.elapsedRealtime() - 12_001L)
        }
        fun activate() = listener.onSessionActive(session)
        fun activateReplacement() = newSession().also {
            replacement = it
            listener.onSessionActive(it)
        }
        fun render(target: AirPlaySession = session) = listener.onVideoFrameRendered(target)

        fun reportMainAudio(target: AirPlaySession = session) {
            val socket = object : Socket() { override fun getOutputStream() = events }
            val cipher = ControlCipher(ByteArray(32), ByteArray(32))
            for ((name, value) in listOf("eventSocket" to socket, "eventCipher" to cipher)) {
                target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
            }
            val resources = listOf(mapOf("resourceID" to 2, "entity" to 2))
            val body = mapOf("type" to "modesChanged", "params" to mapOf("resources" to resources))
            val request = RtspMessage.Request("POST", "/command", "RTSP/1.0", emptyMap(), BplistCodec.encode(body))
            target.javaClass.getDeclaredMethod("handle", RtspMessage.Request::class.java)
                .apply { isAccessible = true }.invoke(target, request)
        }

        fun assertCommands(vararg expected: String) {
            // The handoff worker submits the command to the same queue as screen touches.
            val executor = field("touchExecutor").get(controller) as ExecutorService
            executor.submit {}.get(3, TimeUnit.SECONDS)
            val decoded = ControlCipher(ByteArray(32), ByteArray(32)).decrypt(events.toByteArray())
            assertTrue(decoded.rest.isEmpty())
            val requests = RtspMessage.parseMessages(decoded.data)
            assertTrue(requests.rest.isEmpty())
            assertEquals(expected.toList(), requests.messages.map { (BplistCodec.decode(it.body) as Map<*, *>)["type"] })
        }

        fun request() = listener.onCommand(session, "disableBluetooth", emptyMap())
        fun ready(generation: Int = this.generation, channel: Iap2Session = tunnel) {
            method("onWirelessTunnelReady", Integer.TYPE, Iap2Session::class.java)
                .invoke(controller, generation, channel)
        }
        fun fallback() {
            listener.onVideoFrameRendered(session)
            method("handleWirelessHandoffTimeout", Integer.TYPE).invoke(controller, generation)
        }

        fun assertNoHandoff() {
            assertEquals(1L, bootstrap.closed.count)
            assertEquals(0, isolations.get())
        }

        fun assertCompleted(expectedIsolations: Int) {
            assertTrue("Bluetooth bootstrap still open", bootstrap.closed.await(3, TimeUnit.SECONDS))
            // Bootstrap close and isolation run under this lock. Wait for both, without a timing guess.
            synchronized(requireNotNull(field("wirelessResourceLock").get(controller))) {
                assertTrue(flag("wirelessActiveReported").get())
                assertFalse(flag("wirelessHandoffFellBack").get())
                assertFalse(isolatedBeforeBootstrapClose.get())
                assertEquals(expectedIsolations, isolations.get())
            }
        }

        override fun close() {
            replacement?.close()
            session.close()
            controller.close()
            assertTrue(controller.awaitClosed(3_000))
        }
    }
}
