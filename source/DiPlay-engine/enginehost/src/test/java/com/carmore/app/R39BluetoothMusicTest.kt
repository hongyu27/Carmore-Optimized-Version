package com.carmore.app

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.os.Bundle
import android.os.Looper
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [
    R39BluetoothMusicTest.Browser::class, R39BluetoothMusicTest.UseAndroidController::class
])
class R39BluetoothMusicTest {
    private companion object {
        val service = ComponentName("com.android.bluetooth", "com.android.bluetooth.a2dpsink.mbs.A2dpMediaBrowserService")
        var callback: MediaBrowser.ConnectionCallback? = null
        var controllerPackage = service.packageName
        val actions = mutableListOf<String>()
    }
    // Disable Robolectric's default fallback that substitutes the host package.
    @Implements(MediaController::class)
    class UseAndroidController

    @Implements(MediaBrowser::class)
    class Browser {
        @Implementation fun __constructor__(context: Context, component: ComponentName,
            listener: MediaBrowser.ConnectionCallback, hints: Bundle?) {
            assertEquals(service, component)
            callback = listener
        }
        @Implementation fun connect() { actions.add("connect") }
        @Implementation fun getSessionToken(): MediaSession.Token {
            // Keep the Android 8.1 MediaController real, replacing only the remote system binder.
            val binder = Class.forName("android.media.session.ISessionController")
            val remote = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
                when (method.name) {
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args[0]
                    "getPackageName" -> controllerPackage
                    "play" -> { actions.add("play"); null }
                    else -> null
                }
            }
            return MediaSession.Token::class.java.getConstructor(binder).newInstance(remote)
        }
        @Implementation fun disconnect() { actions.add("disconnect") }
    }

    private val app = RuntimeEnvironment.getApplication()
    private val bluetooth = app.getSystemService(BluetoothManager::class.java)!!.adapter!!
    private val phone = bluetooth.getRemoteDevice("02:00:00:00:00:01")
    private val devices = mutableListOf(phone)
    private val loop = shadowOf(Looper.getMainLooper())
    private val results = mutableListOf<BluetoothMusic.Result>()
    private var current = true
    private var pauseOnYield = false
    private val music = BluetoothMusic(app, { current }, { it.singleOrNull() == phone },
        {
            actions.add("yield")
            if (pauseOnYield) current = false
        }) { results.add(it) }

    @Before fun setup() {
        actions.clear()
        callback = null
        controllerPackage = service.packageName
        shadowOf(bluetooth).setProfileProxy(11, object : BluetoothProfile {
            override fun getConnectedDevices() = devices
            override fun getDevicesMatchingConnectionStates(states: IntArray) = devices
            override fun getConnectionState(device: BluetoothDevice) = BluetoothProfile.STATE_CONNECTED
        })
    }

    private fun bind(system: Boolean = true) {
        val pkg = PackageInfo().apply {
            packageName = service.packageName
            applicationInfo = ApplicationInfo().apply {
                packageName = service.packageName
                flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
                enabled = true
            }
        }
        pkg.services = arrayOf(ServiceInfo().apply {
            packageName = service.packageName
            name = service.className
            applicationInfo = pkg.applicationInfo
            enabled = true
            exported = true
        })
        shadowOf(app.packageManager).installPackage(pkg)
        val installed = app.packageManager.getServiceInfo(service, 0)
        assertEquals(system, installed.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0)
        assertTrue(installed.exported && installed.enabled)
        music.start()
        loop.idle()
        if (system) assertTrue("Bluetooth service did not bind: $results", callback != null)
    }

    @Test fun verifiedSystemServiceGetsOnePlayThenReleasesBothConnections() {
        bind()
        assertEquals(listOf("connect"), actions)
        val endpoint = MediaController(app, Browser().getSessionToken())
        assertEquals(service.packageName, endpoint.packageName)
        assertNotNull(endpoint.transportControls)
        callback!!.onConnected()
        callback!!.onConnected()
        loop.idleFor(6, TimeUnit.SECONDS)
        assertEquals(listOf("connect", "yield", "play", "disconnect"), actions)
        assertEquals(listOf(BluetoothMusic.Result.SENT), results)
        assertFalse(shadowOf(bluetooth).hasActiveProfileProxy(11))
    }

    @Test fun missingReceiverIsNotReportedAsTheWrongPhone() {
        bind()
        devices.clear()
        callback!!.onConnected()
        assertEquals(listOf(BluetoothMusic.Result.NOT_CONNECTED), results)
        assertEquals(listOf("connect", "disconnect"), actions)
    }

    @Test fun anotherPhoneConnectingDuringBindBlocksPlayback() {
        bind()
        devices.add(bluetooth.getRemoteDevice("02:00:00:00:00:02"))
        callback!!.onConnected()
        assertEquals(listOf(BluetoothMusic.Result.WRONG_PHONE), results)
        assertEquals(listOf("connect", "disconnect"), actions)
    }

    @Test fun pauseWhileReleasingFocusCancelsWithoutSendingPlay() {
        bind()
        pauseOnYield = true
        callback!!.onConnected()
        callback!!.onConnected()
        loop.idleFor(6, TimeUnit.SECONDS)
        assertEquals(listOf("connect", "yield", "disconnect"), actions)
        assertEquals(listOf(BluetoothMusic.Result.CANCELLED), results)
        assertFalse(shadowOf(bluetooth).hasActiveProfileProxy(11))
    }

    @Test fun unrelatedSessionTokenCannotControlAnotherPlayer() {
        bind()
        controllerPackage = "com.example.another"
        callback!!.onConnected()
        assertEquals(listOf(BluetoothMusic.Result.NO_SERVICE), results)
        assertEquals(listOf("connect", "disconnect"), actions)
    }

    @Test fun nonSystemReceiverIsNotOpened() {
        bind(false)
        assertEquals(listOf(BluetoothMusic.Result.NO_SERVICE), results)
        assertTrue(actions.isEmpty())
    }

    @Test fun timeoutReleasesTheBrowserAndIgnoresLateConnection() {
        bind()
        loop.idleFor(5, TimeUnit.SECONDS)
        callback!!.onConnected()
        assertEquals(listOf(BluetoothMusic.Result.TIMEOUT), results)
        assertEquals(listOf("connect", "disconnect"), actions)
    }

    @Test fun leavingTheProjectionBeforeConnectionNeverPlays() {
        bind()
        current = false
        callback!!.onConnected()
        assertEquals(listOf(BluetoothMusic.Result.CANCELLED), results)
        assertEquals(listOf("connect", "disconnect"), actions)
    }
}
