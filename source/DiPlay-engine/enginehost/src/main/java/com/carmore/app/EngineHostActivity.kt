package com.carmore.app

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import com.shilapi.xcertplay.EngineBootstrap
import com.shilapi.xcertplay.EnginePersistence
import com.shilapi.xcertplay.airplay.ConnectionStep
import com.shilapi.xcertplay.airplay.WirelessNetworkEvent
import com.shilapi.xcertplay.airplay.AirPlayConfig
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig
import com.shilapi.xcertplay.airplay.AirPlayIdentity
import com.shilapi.xcertplay.airplay.PairingStore
import com.shilapi.xcertplay.airplay.AirPlaySession
import com.shilapi.xcertplay.airplay.AirPlaySessionListener
import com.shilapi.xcertplay.airplay.AirPlayTcpAccepted
import com.shilapi.xcertplay.airplay.CarPlayMediaEngine
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.network.CarHotspotTethering
import com.shilapi.xcertplay.network.WirelessStartupFailure
import com.shilapi.xcertplay.network.WirelessStartupPolicy
import com.shilapi.xcertplay.network.CarMoreCarPlayVpnService
import com.shilapi.xcertplay.orchestration.CarPlayController
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import com.shilapi.xcertplay.orchestration.ManualHotspotBand
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode
import com.shilapi.xcertplay.orchestration.CarPlayRuntimeConfig
import com.shilapi.xcertplay.orchestration.CarPlayStatus
import com.shilapi.xcertplay.orchestration.ConnectionFailureCause
import com.shilapi.xcertplay.orchestration.CarPlayTransport
import com.shilapi.xcertplay.orchestration.MfiTarget
import com.shilapi.xcertplay.transport.BluetoothRadioCheck
import com.shilapi.xcertplay.transport.Iap2IdentificationConfig
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger

/**
 * CarPlay host with USB priority and bounded reconnect for both transports.
 *
 * Disconnect policy:
 *  - manual disconnect (button / Back): stop at once, cancel all retries, never auto-reconnect;
 *  - short link loss (USB re-plug within 3 s): reconnect immediately with a small retry budget;
 *  - long loss: stop the session, keep waiting for the next USB attach (no busy retry loop);
 *  - bounded automatic retries (3) then a manual "retry" button instead of long waiting.
 */
class EngineHostActivity : Activity() {

    private enum class State { IDLE, STARTING, CONNECTED, LINK_LOST, FAILED }

    private lateinit var fullscreen: ProjectionFullscreen
    private lateinit var textureView: TextureView
    private lateinit var touchLayer: View
    private lateinit var statusView: ProjectionStatus
    private val logView get() = statusView.log

    private var videoSurface: Surface? = null
    private val viewport = ProjectionViewport()
    private val pictureTransform = Matrix()
    private var sink: AndroidMediaSink? = null
        set(value) {
            field?.onMainPictureChanged = null
            field = value
            if (value == null) return
            value.onMainPictureChanged = {
                mainHandler.post {
                    if (sink === value && !destroyRequested && !backgroundHold) fitPicture()
                }
            }
            fitPicture()
        }
    private var controller: CarPlayController? = null

    private var state = State.IDLE
    private var manualDisconnect = false
    private var destroyRequested = false
    private var receiverRegistered = false
    private var backgroundHold = false
    private var retryAttempts = 0
    private var diagnosticsEnabled = false
    private var activeTransport: CarPlayTransport? = null
    private var attemptId = 0
    private var permissionTransport: CarPlayTransport? = null
    private val startupExecutor = Executors.newSingleThreadExecutor()
    private var startupWork: Future<*>? = null
    private var wirelessRetry = false
    private var wirelessProgress = WirelessProgress()
    private var wirelessSessions = WirelessSessions<AirPlaySession>()
    private var connectedSettings: WirelessCarPlaySettings? = null
    private var startupTimeout: Runnable? = null
    private var joinTip: Runnable? = null
    private var directAttempt = false
    private var waitingForRadio = false
    private var reenumerating = false
    private var reopeningUsb = false
    private var holdAudioFocus = false
    private var lastPhase = "preparing"
    private var usbStep: ConnectionStep? = null
    private var wirelessFirstFrame = 0L
    private var identityCache: AirPlayIdentity? = null
    private var connectStartElapsed = 0L

    private val logLines = ArrayDeque<String>()
    private var airplayWaitStart = 0L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var reconnectRunnable: Runnable? = null
    private var graceRunnable: Runnable? = null

    private val wirelessSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WirelessCarPlaySettings.ACTION_CHANGED -> applyWirelessSetting()
                CarPlayDiagnostics.ACTION_SETTINGS_CHANGED -> {
                    diagnosticsEnabled = CarPlayDiagnostics.enabled(this@EngineHostActivity)
                    if (!diagnosticsEnabled) logView.visibility = View.GONE
                }
            }
        }
    }

    private val radioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED ||
                intent.action == android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED ||
                intent.action == android.bluetooth.BluetoothDevice.ACTION_BOND_STATE_CHANGED ||
                intent.action == android.net.wifi.WifiManager.WIFI_STATE_CHANGED_ACTION) retryWhenRadioReady()
        }
    }
    private var radioRegistered = false

    private fun retryWhenRadioReady() {
        if (!waitingForRadio || state != State.FAILED || manualDisconnect || destroyRequested ||
            !hasWindowFocus() || hasAppleUsbDevice()) return
        val settings = WirelessCarPlaySettings.read(this)
        if (!settings.enabled || missingWirelessPermissions(settings).isNotEmpty()) return
        val ready = try {
            val bt = getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
            bt?.isEnabled == true && bt.bondedDevices.orEmpty().any {
                settings.preferredPhone == null || settings.preferredPhone == it.address
            } && (!settings.useWifiDirect ||
                applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.isWifiEnabled == true)
        } catch (_: SecurityException) {
            waitingForRadio = false
            fail(SetupIssue.ACCESS_DENIED.hint, "radio_permission_revoked")
            return
        } catch (_: RuntimeException) {
            false
        }
        if (ready) {
            waitingForRadio = false
            CarPlayDiagnostics.event(this, "wireless radio_ready")
            beginConnection()
        }
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || manualDisconnect || destroyRequested) return
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
            if (device.vendorId != APPLE_VENDOR_ID) return
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> onUsbAttached()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> onUsbDetached()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The system USB alias enters this process directly, without visiting the home screen.
        // Decline before touching a held session, asking for permissions or preparing either radio.
        if (AppleHandoff.blockUsbEntry(this, intent)) {
            destroyRequested = true
            finish()
            return
        }
        val restoreOnly = intent.action == CarPlayReturn.ACTION
        val expected = if (restoreOnly) {
            CarPlayReturn.accept(this, intent, creating = true) { returnableSession(this, it) }
        } else null
        if (restoreOnly && expected == null) {
            // The engine or the session died after the home received its reply.
            // Do not clear a newer marker or fall back to a fresh connection.
            destroyRequested = true
            finish()
            return
        }
        if (!restoreOnly) StartupRouter.clearReturn(this)
        CarPlayDiagnostics.event(this, "activity created")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        textureView = TextureView(this).apply {
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitPicture() }
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                    attachTexture(texture)
                }

                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                    detachSurface()
                    return true
                }

                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
            }
        }
        root.addView(
            textureView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        touchLayer = View(this).apply {
            isClickable = true
            setOnTouchListener { _, event ->
                forwardTouch(event)
                true
            }
        }
        root.addView(
            touchLayer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        statusView = ProjectionStatus(this)
        statusView.setRetryAction {
            if (canRetryWired()) {
                recoverWired("manual_retry")
            } else if (state == State.FAILED) {
                retryAttempts = 0
                beginConnection()
            }
        }
        statusView.message.setOnLongClickListener {
            showDiagnosticLog()
            true
        }
        root.addView(statusView)
        setContentView(root)

        fullscreen = ProjectionFullscreen(window)
        fullscreen.install()

        appContextRef = applicationContext
        diagnosticsEnabled = getSharedPreferences("carmore_settings", MODE_PRIVATE).getBoolean("diagnostic_log", false)
        logView.visibility = if (diagnosticsEnabled) View.VISIBLE else View.GONE
        registerUsbReceiver()
        val radioEvents = IntentFilter().apply {
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(android.net.wifi.WifiManager.WIFI_STATE_CHANGED_ACTION)
        }
        radioRegistered = runCatching {
            // Bluetooth broadcasts can come from a separate system UID. Treat all as hints,
            // checking the actual adapter state and our saved preference before retrying.
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(radioReceiver, radioEvents, Context.RECEIVER_EXPORTED)
            else registerReceiver(radioReceiver, radioEvents)
        }.isSuccess
        WirelessCarPlaySettings.register(this, wirelessSettingsReceiver)
        if (adoptHeldSession(expected)) {
            if (restoreOnly) StartupRouter.clearReturn(this)
        } else if (restoreOnly) {
            backgroundHold = heldController != null
            destroyRequested = true
            finish()
        } else {
            prewarm()
            beginConnection()
        }
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onBackPressed() {
        if (manualDisconnect || destroyRequested || isFinishing) return
        showProjectionMenu(state == State.CONNECTED, ::manualDisconnectAndFinish, ::holdSessionAndFinish,
            { if (!isFinishing && !destroyRequested) fullscreen.restore() })
    }

    private var musicRequest: BluetoothMusic? = null
    private var musicDiagnostics: PlaybackDiagnostics? = null
    private var musicTrigger: CarMusicTrigger? = null
    private var resumedForMusic = false

    private fun stopListeningForMusic() {
        musicTrigger?.listen(null)
        musicRequest?.cancel()
    }

    // Only subscribe after the live session has rendered in the foreground. Binding
    // never reads or replays the phone's existing state on connection or return.
    private fun listenForMusic() {
        val trigger = musicTrigger ?: return
        val owner = controller ?: return
        val session = owner.activeAirPlaySession() ?: return
        val id = attemptId
        fun visible() = isCurrent(id) && !isFinishing && resumedForMusic && hasWindowFocus() &&
            state == State.CONNECTED && activeTransport == CarPlayTransport.WIRELESS &&
            controller === owner && wirelessProgress.rendered &&
            wirelessSessions.ownsFrame(session, owner.activeAirPlaySession())
        if (!visible()) return
        trigger.listen { token ->
            mainHandler.post {
                if (musicTrigger !== trigger || !visible()) return@post
                if (token == null) {
                    musicRequest?.cancel()
                } else if (trigger.isCurrent(token)) {
                    playViaCar(owner, session, trigger, token, ::visible)
                }
            }
        }
    }

    private fun playViaCar(owner: CarPlayController, session: AirPlaySession, trigger: CarMusicTrigger,
                           token: Any, visible: () -> Boolean) {
        fun current() = visible() && musicTrigger === trigger && trigger.isCurrent(token) &&
            owner.nowPlayingSnapshot().playing
        if (!current() || musicRequest != null) return
        val app = applicationContext
        val wasHolding = holdAudioFocus
        val music = BluetoothMusic(app, ::current, { owner.matchesMusicPhone(session, it) }, {
            // Preserve the R39 handoff, including the standard mode's focus release.
            if (wasHolding) {
                sink?.keepMediaFocus(false)
                holdAudioFocus = false
            }
        }) { result ->
            musicRequest = null
            val sent = result == BluetoothMusic.Result.SENT
            trigger.finish(token, sent, SystemClock.elapsedRealtime())
            CarPlayDiagnostics.event(app, "bluetooth_play result=$result")
            if (!sent && visible()) {
                if (wasHolding && !holdAudioFocus) {
                    holdAudioFocus = true
                    sink?.keepMediaFocus(true)
                }
                val message = when (result) {
                    BluetoothMusic.Result.CANCELLED -> null
                    BluetoothMusic.Result.NOT_CONNECTED -> "蓝牙音乐尚未连接。请在原车蓝牙设置里连接这台 iPhone。"
                    BluetoothMusic.Result.WRONG_PHONE -> "未能确认只连着这台 iPhone。请切到原车「蓝牙音乐」播放。"
                    else -> "无法直接控制车机蓝牙。请先在原车「蓝牙音乐」里播放，再回 CarPlay。"
                }
                if (message != null) android.widget.Toast.makeText(app, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
        musicRequest = music
        music.start()
    }

    private fun observeMusic(playback: PlaybackDiagnostics, id: Int) {
        musicDiagnostics = playback
        playback.isolation?.let { check ->
            check.onHint = {
                val visible = isCurrent(id) && state == State.CONNECTED && hasWindowFocus() && !isFinishing
                if (visible) {
                    android.widget.Toast.makeText(this,
                        "未确认车机收到音乐。停车后请检查 iPhone 声音输出，有 CarPlay 时选择它。",
                        android.widget.Toast.LENGTH_LONG).show()
                }
                visible
            }
        }
        playback.onRepeatedShortPause = {
            mainHandler.post {
                if (isCurrent(id) && state == State.CONNECTED && hasWindowFocus() && !isFinishing &&
                    CarPlayDiagnostics.bluetoothReceiverConnected(applicationContext)) {
                    val hint = if (musicTrigger == null)
                        "音乐连续暂停。停车后请检查 iPhone 声音输出，优先选择 CarPlay。"
                    else "音乐连续暂停。请在原车「蓝牙音乐」里按播放，再回 CarPlay。"
                    android.widget.Toast.makeText(this, hint, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onPause() {
        releaseTouch()
        staleReturn = false
        resumedForMusic = false
        controller?.musicProjectionVisible = false
        stopListeningForMusic()
        if (canReturnToProjection()) pausedHost = WeakReference(this)
        super.onPause()
    }

    private fun canReturnToProjection() = !resumedForMusic && !isFinishing && !isDestroyed &&
        !manualDisconnect && !backgroundHold && !destroyRequested && state == State.CONNECTED

    private var staleReturn = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == CarPlayReturn.ACTION) {
            // Only unpause the existing host. Never route this through the normal
            // launcher logic, which can retry a failed or disconnected session.
            staleReturn = CarPlayReturn.accept(this, intent, creating = false) {
                if (pausedHost.get() === this) returnableSession(this, it) else null
            } == null
            CarPlayDiagnostics.event(this, "home restore existing accepted=${!staleReturn}")
            return
        }
        staleReturn = false
        if (manualDisconnect || backgroundHold || destroyRequested || AppleHandoff.blockUsbEntry(this, intent)) return
        applyWirelessSetting()
        if (activeTransport == CarPlayTransport.WIRELESS && hasAppleUsbDevice()) {
            onUsbAttached()
            return
        }
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED && hasAppleUsbDevice()) {
            onUsbAttached()
            return
        }
        val next = requestedTransport()
        if (activeTransport != null && activeTransport != next && state != State.CONNECTED) closeSessionOnly()
        if (state != State.CONNECTED && state != State.STARTING) {
            retryAttempts = 0
            beginConnection()
        }
    }

    override fun onResume() {
        super.onResume()
        if (pausedHost.get() === this) pausedHost.clear()
        resumedForMusic = true
        if (manualDisconnect || backgroundHold || isFinishing) return
        controller?.musicProjectionVisible = true
        fullscreen.restore()
        if (staleReturn) return
        applyWirelessSetting()
        listenForMusic()
        if (hasAppleUsbDevice() && (activeTransport == CarPlayTransport.WIRELESS || usbWait != null))
            onUsbAttached()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) releaseTouch()
        if (hasFocus) listenForMusic() else stopListeningForMusic()
        if (hasFocus && ::fullscreen.isInitialized && !isFinishing && !destroyRequested) {
            fullscreen.restore()
            if (!staleReturn) retryWhenRadioReady()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::fullscreen.isInitialized) return
        fullscreen.restore()
        CarPlayDiagnostics.event(this, "activity configuration_changed")
    }

    private fun applyWirelessSetting() {
        if (manualDisconnect || destroyRequested) return
        val updated = WirelessCarPlaySettings.read(this)
        if (!updated.useCarBluetooth && musicTrigger != null) {
            stopListeningForMusic()
            musicTrigger = null
        }
        if (updated.enabled) {
            if (usbWait != null && state != State.CONNECTED && state != State.STARTING && hasWindowFocus())
                beginConnection()
            return
        }
        if (activeTransport == CarPlayTransport.WIRELESS || wirelessRetry || waitingForRadio) {
            waitingForRadio = false
            closeSessionOnly()
            retryAttempts = 0
            showWirelessDisabled()
            if (hasAppleUsbDevice()) beginConnection()
        }
    }

    private fun showWirelessDisabled() {
        state = State.IDLE
        statusView.visibility = View.VISIBLE
        setStatus("无线 CarPlay 已关闭。请通过 USB 连接 iPhone。")
        stopKeepAliveService()
        if (!hasAppleUsbDevice()) waitForAppleDevice()
    }

    override fun onDestroy() {
        if (pausedHost.get() === this) pausedHost.clear()
        if (!::fullscreen.isInitialized) {
            // A rejected USB entry never installed receivers and owns no controller or service.
            startupExecutor.shutdownNow()
            super.onDestroy()
            return
        }
        CarPlayDiagnostics.event(this, "activity destroyed held=$backgroundHold")
        destroyRequested = true
        fullscreen.dispose()
        if (radioRegistered) unregisterReceiver(radioReceiver)
        startupExecutor.shutdownNow()
        cancelTimers()
        unregisterReceiver(wirelessSettingsReceiver)
        if (backgroundHold) {
            if (receiverRegistered) {
                runCatching { unregisterReceiver(usbReceiver) }
                receiverRegistered = false
            }
            super.onDestroy()
            return
        }
        if (receiverRegistered) {
            runCatching { unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
        if (!manualDisconnect) stopKeepAliveService()
        closeSessionOnly()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- launch

    private fun requestedTransport(): CarPlayTransport =
        if (hasAppleUsbDevice() || !WirelessCarPlaySettings.read(this).enabled) CarPlayTransport.WIRED
        else CarPlayTransport.WIRELESS

    private fun beginConnection() {
        if (manualDisconnect || destroyRequested || permissionTransport != null ||
            state == State.STARTING || state == State.CONNECTED) return
        cancelTimers()
        val missing = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        val transport = requestedTransport()
        waitingForRadio = false
        CarPlayDiagnostics.event(this, "begin transport=$transport apple_present=${hasAppleUsbDevice()}")
        if (transport == CarPlayTransport.WIRELESS) {
            missing.addAll(missingWirelessPermissions(WirelessCarPlaySettings.read(this)))
            if (Manifest.permission.ACCESS_FINE_LOCATION in missing &&
                Manifest.permission.ACCESS_COARSE_LOCATION !in missing) {
                missing.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (missing.isNotEmpty()) {
            CarPlayDiagnostics.event(this, "runtime_permissions requested count=${missing.size}")
            permissionTransport = transport
            requestPermissions(missing.toTypedArray(), REQUEST_AUDIO)
        } else {
            continueConnection()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_AUDIO) return
        if (grantResults.any { it != PackageManager.PERMISSION_GRANTED }) {
            CarPlayDiagnostics.event(applicationContext, "permissions denied")
        }
        val wasWireless = permissionTransport == CarPlayTransport.WIRELESS
        permissionTransport = null
        if (manualDisconnect || destroyRequested) return
        if (wasWireless && !WirelessCarPlaySettings.read(this).enabled && !hasAppleUsbDevice()) {
            showWirelessDisabled()
            return
        }
        continueConnection()
    }

    private fun continueConnection() {
        if (manualDisconnect || destroyRequested || permissionTransport != null ||
            state == State.STARTING || state == State.CONNECTED) return
        if (requestedTransport() == CarPlayTransport.WIRELESS) {
            val settings = WirelessCarPlaySettings.read(this)
            if (missingWirelessPermissions(settings).isNotEmpty()) {
                fail("请在系统应用权限中允许无线 CarPlay 所需的蓝牙或定位权限，再重新进入苹果手机页面。", "wireless_permissions")
                return
            }
            startSession(CarPlayTransport.WIRELESS, settings)
            return
        }
        if (!hasAppleUsbDevice()) {
            state = State.IDLE
            statusView.visibility = View.VISIBLE
            setStatus("请用数据线连接 iPhone 并解锁。车机识别设备后才会请求 USB 授权。")
            CarPlayDiagnostics.event(this, "usb waiting_for_device")
            stopKeepAliveService()
            waitForAppleDevice()
            return
        }
        val consent = try {
            CarMoreCarPlayVpnService.prepare(this)
        } catch (error: Exception) {
            fail("无法请求有线 CarPlay 的 VPN 授权：${error.javaClass.simpleName}")
            return
        }
        if (consent == null) {
            startSession(CarPlayTransport.WIRED, WirelessCarPlaySettings.read(this))
        } else {
            permissionTransport = CarPlayTransport.WIRED
            setStatus("正在请求有线 CarPlay 的 VPN 授权…")
            CarPlayDiagnostics.event(this, "vpn consent_requested")
            runCatching { startActivityForResult(consent, REQUEST_VPN) }.onFailure {
                permissionTransport = null
                fail("车机无法打开 VPN 授权窗口。请检查系统设置。", "vpn_dialog_unavailable")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_VPN) return
        permissionTransport = null
        if (manualDisconnect || destroyRequested) return
        CarPlayDiagnostics.event(this, "vpn consent_granted=${resultCode == RESULT_OK}")
        if (requestedTransport() == CarPlayTransport.WIRELESS || resultCode == RESULT_OK) {
            continueConnection()
        } else {
            CarPlayDiagnostics.event(applicationContext, "wired VPN permission denied")
            fail("有线 CarPlay 的 VPN 授权被拒绝", "vpn_denied")
        }
    }

    // ---------------------------------------------------------------- session

    /** Runs on the same worker as startup so a fast USB approval reuses the prepared identity. */
    private fun prewarm() {
        startupExecutor.execute { runCatching { loadEngineIdentity() } }
    }

    private fun loadEngineIdentity(): AirPlayIdentity {
        identityCache?.let { return it }
        val app = applicationContext
        val identity = EnginePersistence.loadIdentity(app)
        runCatching { EngineBootstrap.ensure(app, MfiTarget.LOCAL) }.onFailure {
            CarPlayDiagnostics.event(app, "MFi preparation ${it.javaClass.simpleName}")
        }
        identityCache = identity
        return identity
    }

    private fun startSession(transport: CarPlayTransport, settings: WirelessCarPlaySettings) {
        if (manualDisconnect || destroyRequested || state == State.STARTING || state == State.CONNECTED) return
        closeSessionOnly()
        val id = attemptId
        wirelessProgress = WirelessProgress()
        directAttempt = settings.useWifiDirect
        lastPhase = "preparing"
        usbStep = null
        activeTransport = transport
        state = State.STARTING
        diagnosticsEnabled = CarPlayDiagnostics.enabled(this)
        connectStartElapsed = SystemClock.elapsedRealtime()
        CarPlayDiagnostics.event(applicationContext, "attempt transport=$transport retry=$retryAttempts")
        statusView.visibility = View.VISIBLE
        val enteringWireless = transport == CarPlayTransport.WIRELESS && retryAttempts == 0
        setStatus(when {
            transport == CarPlayTransport.WIRED -> "正在启动有线 CarPlay…"
            !enteringWireless -> "正在准备无线 CarPlay…"
            settings.useWifiDirect -> "正在准备车机 Wi-Fi 直连…"
            else -> "正在准备车机热点…"
        })

        val previous = lastController
        val closedAt = lastManualUsbClose
        reopeningUsb = transport == CarPlayTransport.WIRED && (closedAt > 0L || retryAttempts > 0)
        val reopen = reopeningUsb
        val refresh = usbReopen.take(transport == CarPlayTransport.WIRED)
        connectedNode = null
        if (reopen) {
            setStatus("正在重新识别 iPhone，请保持 USB 连接…")
            CarPlayDiagnostics.event(this, "usb reopen retry=$retryAttempts")
        }
        val lowRam = getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        startupWork = startupExecutor.submit {
            val released = previous == null || previous.awaitClosed(if (reopen) 20_000 else 10_000)
            if (released && reopen) {
                // Closing the old socket is asynchronous on the phone. Never block the UI
                // and never issue a new USB request until the previous controller has detached.
                val delay = WiredRecovery.settleMillis(closedAt, SystemClock.elapsedRealtime())
                if (delay > 0) try { Thread.sleep(delay) } catch (_: InterruptedException) { return@submit }
                CarPlayDiagnostics.event(applicationContext, "usb previous_released wait_ms=$delay")
                if (refresh != null) try {
                    getSystemService(UsbManager::class.java)?.let { manager ->
                        refresh.refresh(manager) { CarPlayDiagnostics.event(applicationContext, it) }
                    }
                } catch (_: InterruptedException) { return@submit }
            }
            val setup = if (released && transport == CarPlayTransport.WIRELESS) {
                try {
                    WirelessSetup.prepare(applicationContext, settings, entering = enteringWireless)
                } catch (_: InterruptedException) {
                    return@submit
                } catch (_: SecurityException) {
                    WirelessSetup(issue = SetupIssue.ACCESS_DENIED)
                } catch (_: Exception) {
                    WirelessSetup(issue = SetupIssue.NETWORK_UNAVAILABLE)
                }
            } else WirelessSetup()
            val canStart = released && setup.issue == null
            val quality = CarPlayQuality.read(applicationContext)
            val scale = CarPlayDisplayScale.read(applicationContext)
            val fps = CarPlayFrameRate.read(applicationContext)
            val light = if (quality == CarPlayQuality.AUTO && fps == CarPlayFrameRate.HIGH)
                CarPlayFrameRate.lightMode(applicationContext, lowRam) else lowRam
            val supports = if (canStart) quality.avcSupport(fps) else null
            val prepared = if (!canStart || Thread.currentThread().isInterrupted) null else runCatching {
                val identity = loadEngineIdentity()
                EnginePersistence.applyPendingPairingReset(applicationContext)
                val audio = settings.audioPlan(transport == CarPlayTransport.WIRELESS).prepareVoice()
                Triple(identity, EnginePersistence.loadPairings(applicationContext), audio)
            }
            // Recheck settings, transport and USB presence after the last layout sample.
            CarPlayStartSize.post(mainHandler, textureView, prepared?.isSuccess == true,
                active = { isCurrent(id) && state == State.STARTING && !isFinishing && !isDestroyed }
            ) { width, height, layoutMs ->
                startupWork = null
                if (transport == CarPlayTransport.WIRELESS && WirelessCarPlaySettings.read(this) != settings) {
                    if (!WirelessCarPlaySettings.read(this).enabled) applyWirelessSetting()
                    else {
                        closeSessionOnly()
                        beginConnection()
                    }
                    return@post
                }
                if (refresh != null && !hasAppleUsbDevice()) {
                    closeSessionOnly()
                    state = State.IDLE
                    setStatus("车机暂时找不到 iPhone，正在等待 USB 连接…")
                    waitForAppleDevice()
                    return@post
                }
                if (transport != requestedTransport()) {
                    closeSessionOnly()
                    beginConnection()
                    return@post
                }
                if (!released) {
                    fail("上一次 CarPlay 连接仍在释放，请稍后重新进入。")
                    return@post
                }
                if (transport == CarPlayTransport.WIRELESS) {
                    val mode = if (settings.useWifiDirect) "direct" else "hotspot"
                    CarPlayDiagnostics.event(this, "wireless_setup mode=$mode auto=${settings.autoHotspot} " +
                        "manual=${settings.manualHotspot != null} selected=${settings.preferredPhone != null} " +
                        "home_auto=${settings.launchOnBluetooth} " +
                        "result=${setup.issue ?: "ready"}")
                }
                setup.issue?.let {
                    waitingForRadio = it == SetupIssue.BLUETOOTH_OFF || it == SetupIssue.NO_PHONE ||
                        it == SetupIssue.SELECTED_PHONE_MISSING || it == SetupIssue.WIFI_OFF ||
                        it == SetupIssue.WIFI_STARTING || it == SetupIssue.WIFI_STOPPING || it == SetupIssue.WIFI_UNKNOWN
                    fail(it.hint, it.name)
                    // The readiness broadcast may have arrived before this worker result.
                    if (waitingForRadio) retryWhenRadioReady()
                    return@post
                }
                val (identity, pairings, audio) = prepared?.getOrElse {
                    fail("CarPlay 身份或配对记录初始化失败：${it.javaClass.simpleName}")
                    return@post
                } ?: return@post
                val plan = quality.plan(width, height, light, scale, fps, supports ?: return@post)
                val display = plan.display
                CarPlayDiagnostics.event(this, "display pixels=${display.widthPixels}x${display.heightPixels} scale=$scale " +
                    "physical_mm=${display.widthPhysicalMm}x${display.heightPhysicalMm} quality=$quality " +
                    "panel=${width}x$height low_ram=$lowRam light=$light fps=${display.fps} " +
                    "layout_ms=$layoutMs reason=${plan.reason}")
                createController(id, transport, settings, setup.credentials, identity, pairings, display, refresh, audio)
            }
        }
    }

    private fun isCurrent(id: Int): Boolean = id == attemptId && !destroyRequested && !manualDisconnect && !backgroundHold

    private fun createController(
        id: Int,
        transport: CarPlayTransport,
        settings: WirelessCarPlaySettings,
        credentials: CarHotspotSavedCredentials?,
        identity: AirPlayIdentity,
        pairings: PairingStore,
        mainDisplay: AirPlayDisplayConfig,
        previousPhone: UsbNode?,
        audio: AudioPlan,
    ) {
        startKeepAliveService()
        appendLog("startSession transport=$transport attempts=$retryAttempts")
        airplayWaitStart = 0L
        wirelessFirstFrame = 0L
        val target = MfiTarget.LOCAL
        val deviceId = EngineBootstrap.deviceId(identity)
        val app = applicationContext
        val musicPath = audio.musicPath(settings.useWifiDirect)
        val wireless = transport == CarPlayTransport.WIRELESS
        val link = when {
            !wireless -> "usb"
            settings.useWifiDirect -> "direct"
            else -> "hotspot"
        }
        // Retain the negotiated mode in a bounded log tail, even after hours of playback.
        val videoContext = " target=${mainDisplay.fps} link=$link"
        val playback = PlaybackDiagnostics({ event ->
            CarPlayDiagnostics.event(app, if (event.startsWith("video health ")) event + videoContext else event)
        }, musicPath)
        connectedSettings = settings.takeIf { wireless }
        holdAudioFocus = audio.holdFocus
        val trigger = if (audio.useCarBluetooth) CarMusicTrigger() else null
        musicTrigger = trigger
        val runtimeConfig = CarPlayRuntimeConfig(
            mfiTarget = target,
            identification = Iap2IdentificationConfig(
                name = "CarMore",
                modelIdentifier = (Build.MODEL ?: "HeadUnit").uppercase(),
                manufacturer = (Build.MANUFACTURER ?: "CarMore").uppercase(),
                serialNumber = "CarMore-" + deviceId.replace(":", ""),
                firmwareVersion = "1.0",
                hardwareVersion = "1.0",
                carPlayUsbInterfaceNumber = 3,
            ),
            label = "CarMore",
            hostName = "carmore-" + deviceId.replace(":", "").lowercase(),
            hostMac = deviceId.split(":").map { it.toInt(16).toByte() }.toByteArray(),
            transport = transport,
            wirelessHotspotMode = if (settings.useWifiDirect) WirelessHotspotMode.WIFI_P2P else WirelessHotspotMode.MANUAL,
            autoStartCarHotspot = settings.autoHotspot,
            wirelessBluetoothDeviceAddress = settings.preferredPhone,
            isolateWirelessBluetoothMedia = audio.isolate,
            // The persistent log uses structured events. Never enable raw transport traces.
            debugTransportLogging = false,
            useSystemUsbDialogOnly = true,
            allowBluetoothRadioSuspend = false,
            manualHotspotSsid = credentials?.ssid,
            manualHotspotPassphrase = credentials?.passphrase,
            manualHotspotBand = ManualHotspotBand.AUTO,
            manualHotspotSecurity = credentials?.security ?: ManualHotspotSecurity.WPA2,
        )
        val airPlayConfig = audio.applyTo(AirPlayConfig(
            deviceName = "CarMore",
            deviceId = deviceId,
            btMac = deviceId,
            sourceVersion = "950.7.1",
            main = mainDisplay,
            hevc = false,
            microphone = true,
            microphoneOpus = false,
            manufacturer = "CarMore",
            model = "CarMore",
            oemLabel = "CarMore",
            icons = emptyList(),
        ))

        @Suppress("DEPRECATION")
        val build = runCatching { packageManager.getPackageInfo(packageName, 0).versionCode }.getOrDefault(0)
        CarPlayDiagnostics.event(app, "audio route=${audio.choice?.name ?: "USB"} isolate=${audio.isolate} " +
            "car_bluetooth=${audio.useCarBluetooth} prefer_carplay=${audio.preferCarPlay} " +
            "build=$build mic_opus=${airPlayConfig.microphoneOpus}")
        val mediaSink = AndroidMediaSink(
            surface = videoSurface,
            videoWidth = mainDisplay.widthPixels,
            videoHeight = mainDisplay.heightPixels,
            context = this,
            mainVideoFrameRate = mainDisplay.fps,
            audioFocusEnabled = audio.focus,
            directMusicRecovery = musicPath == WirelessMusicPath.DIRECT,
            onAudioDiagnostic = { message ->
                playback.audio(message)
                if (wireless) playback.microphone(message)
                runOnUiThread { if (isCurrent(id)) appendLog("audio: $message") }
            },
            onMediaAudioChanged = { playing ->
                val now = SystemClock.elapsedRealtime()
                trigger?.update(false, playing, now)
                playback.changed(false, playing, now)
                if (playing) CarPlayDiagnostics.sampleStreamVolume(app)
            },
        ).also { sink = it }
        // The media engine installs its own protocol callbacks when the screen opens.
        mediaSink.onMainVideoDiagnostic = playback::video
        val mediaEngine = CarPlayMediaEngine(sink = mediaSink, microphoneEnabled = true)

        val listener = createListener(id)

        val carPlay = try {
            CarPlayController(
                context = this,
                config = runtimeConfig,
                retryUnansweredUsb = { device ->
                    val manager = app.getSystemService(UsbManager::class.java)
                    val retry = previousPhone != null && manager != null &&
                        previousPhone.name == device.deviceName &&
                        previousPhone.matches(manager.currentAppleNode(), manager.hasPermission(device))
                    CarPlayDiagnostics.event(app, "usb transition unanswered retry=$retry")
                    retry
                },
                airPlayConfig = airPlayConfig,
                identity = identity,
                pairings = pairings,
                listener = listener,
                media = CarMoreAudioHandler(mediaEngine, audio.choice) {
                    CarPlayDiagnostics.event(app, it)
                },
                reportStatus = { status -> reportStatus(id, status) },
                loadPairRecord = { EnginePersistence.loadLockdownRecord(this) },
                savePairRecord = { record -> EnginePersistence.saveLockdownRecord(this, record) },
                clearPairRecord = { EnginePersistence.clearLockdownRecord(this) },
            )
        } catch (error: Throwable) {
            fail("引擎启动失败：${error.javaClass.simpleName}")
            return
        }
        if (wireless && !audio.useCarBluetooth && audio.choice != WirelessSound.BLUETOOTH) {
            // Observe the actual music renderer without opening or disconnecting Bluetooth.
            val handler = mainHandler
            playback.isolation = IsolatedMusicCheck(
                { check ->
                    handler.postDelayed({
                        CarPlayDiagnostics.checkReceiverDisconnected(app) { disconnected ->
                            handler.post { check(disconnected) }
                        }
                    }, 12_000L)
                },
                { event -> CarPlayDiagnostics.event(app, event) },
            )
        }
        if (!audio.useCarBluetooth && audio.choice != WirelessSound.BLUETOOTH) {
            bindProjectionAudio(carPlay, mediaSink, NavigationDucking.read(app)) { event ->
                CarPlayDiagnostics.event(app, "audio mix=$event")
            }
        }
        if (wireless && settings.useWifiDirect) {
            carPlay.directScanPauseListener = { paused, reason ->
                CarPlayDiagnostics.event(app, "direct_scan paused=$paused reason=$reason")
            }
        }
        if (wireless) observeMusic(playback, id)
        carPlay.musicProjectionVisible = resumedForMusic
        carPlay.playbackListener = { playing ->
            val now = SystemClock.elapsedRealtime()
            trigger?.update(true, playing, now)
            playback.changed(true, playing, now)
            if (wireless) CarPlayDiagnostics.sampleMusicLink(app, playing)
        }
        carPlay.playbackResetListener = {
            trigger?.reset()
            playback.changed(true, false, SystemClock.elapsedRealtime(), sessionEnded = true)
        }
        controller = carPlay
        lastController = carPlay
        try {
            carPlay.start()
        } catch (error: Throwable) {
            fail("启动失败：${error.javaClass.simpleName}")
            return
        }
    }

    private fun reportStatus(id: Int, status: CarPlayStatus) {
        // The engine may report while holding its lifecycle lock. Queue teardown on the UI thread.
        mainHandler.post {
            if (!isCurrent(id)) return@post
            if (activeTransport == CarPlayTransport.WIRELESS &&
                !WirelessCarPlaySettings.read(this).enabled) {
                applyWirelessSetting()
                return@post
            }
            onPhase(status)
            if (status is CarPlayStatus.HotspotReady && directAttempt &&
                activeTransport == CarPlayTransport.WIRELESS)
                CarPlayDiagnostics.event(applicationContext, "direct_ready channel=${status.channel}")
            if (status == CarPlayStatus.ConnectingBluetooth) advanceWireless(WirelessStage.BLUETOOTH)
            if (status == CarPlayStatus.RunningWireless) advanceWireless(WirelessStage.AUTHENTICATING)
            if (status == CarPlayStatus.OpeningDataPaths) reenumerating = false
            if (status is CarPlayStatus.Failed) {
                val cause = status.knownCause?.name ?: status.startupFailure?.name ?: status.failureKind
                CarPlayDiagnostics.event(applicationContext,
                    "failure transport=$activeTransport phase=$lastPhase code=$cause " +
                        "usb=${usbStep?.name ?: "none"} reset=${status.wifiResetRequired}")
            }
            if (status !is CarPlayStatus.Failed) setStatus(
                if (activeTransport == CarPlayTransport.WIRELESS && wirelessProgress.rendered) "CarPlay 已连接（画面已显示）"
                else if (activeTransport == CarPlayTransport.WIRELESS) wirelessProgress.status(directAttempt) ?: statusText(status)
                else statusText(status))
            if (activeTransport == CarPlayTransport.WIRED && status == CarPlayStatus.ControlEnded &&
                (reopeningUsb || state == State.CONNECTED || state == State.LINK_LOST)) {
                recoverWired("control_ended")
                return@post
            }
            if (activeTransport == CarPlayTransport.WIRELESS && status is CarPlayStatus.Failed) {
                val correction = when (status.knownCause) {
                    ConnectionFailureCause.CAR_HOTSPOT_OFF -> "车机热点已关闭，请打开后重试。"
                    ConnectionFailureCause.CAR_HOTSPOT_DETAILS_DIFFER -> SetupIssue.HOTSPOT_MISMATCH.hint
                    ConnectionFailureCause.HOTSPOT_INTERFACE_NOT_FOUND -> "找不到车机热点网络，请在系统设置中确认热点已启动。"
                    ConnectionFailureCause.CAR_HOTSPOT_START_FAILED, ConnectionFailureCause.CAR_HOTSPOT_START_TIMED_OUT ->
                        SetupIssue.HOTSPOT_START_FAILED.hint
                    ConnectionFailureCause.WIFI_DIRECT_CHANNEL_UNAVAILABLE -> "车机 Wi-Fi 直连不可用，请开启 Wi-Fi 或使用车机热点。"
                    ConnectionFailureCause.NO_PAIRED_IPHONE, ConnectionFailureCause.CHOSEN_IPHONE_NOT_PAIRED ->
                        "未找到已配对的 iPhone，请在车机蓝牙设置中配对后重试。"
                    ConnectionFailureCause.IPHONE_NOT_CHOSEN ->
                        "请在「无线 CarPlay」设置中选择已配对的 iPhone。"
                    else -> null
                }
                when {
                    status.wifiResetRequired -> fail("车机的直连网络还在占用中，请在系统设置中重新开关 Wi-Fi 后重试。")
                    status.failureKind == "p2p_unsupported" -> fail(SetupIssue.DIRECT_UNAVAILABLE.hint, "p2p_unsupported")
                    correction != null -> fail(correction)
                    status.message.contains(BluetoothRadioCheck.RADIO_OFF_MARK) ->
                        fail("请开启车机蓝牙并配对 iPhone，再重新连接。")
                    status.startupFailure == WirelessStartupFailure.HOTSPOT_CONFIGURATION &&
                        WirelessCarPlaySettings.read(this).autoHotspot && !CarHotspotTethering.permitted(this) ->
                        fail("车机热点未能自动开启。请授权修改系统设置，或在系统中手动打开热点。")
                    status.startupFailure == WirelessStartupFailure.BLUETOOTH_UNUSABLE ->
                        fail(SetupIssue.BLUETOOTH_UNAVAILABLE.hint)
                    status.startupFailure == WirelessStartupFailure.WIFI_DIRECT_BESIDE_HOTSPOT ->
                        fail("车机热点与 Wi-Fi 直连冲突，请关闭热点后重试。")
                    status.startupFailure?.retryable == false -> fail("请检查车机热点名称、密码和加密方式后重试。")
                    status.startupFailure == WirelessStartupFailure.FIRST_TCP_TIMEOUT ->
                        wirelessTimeout(wirelessProgress.stage ?: WirelessStage.START_SENT)
                    status.failureKind == "permission" -> fail(SetupIssue.ACCESS_DENIED.hint)
                    status.failureKind == "p2p_busy" ->
                        recoverWireless("车机 Wi-Fi 直连正忙，请检查是否有热点或其他投屏正在使用。")
                    else -> recoverWireless(wirelessHint())
                }
            } else if (activeTransport == CarPlayTransport.WIRED && status is CarPlayStatus.Failed) {
                if ((reopeningUsb || state == State.CONNECTED || state == State.LINK_LOST) &&
                    WiredRecovery.retryable(status, usbStep, lastPhase)) {
                    recoverWired("bringup_error")
                    return@post
                }
                val text = when {
                    WiredRecovery.noUsbData(status) -> "iPhone 没有重新开始投屏。请解锁手机，拔插一次数据线。"
                    usbStep == ConnectionStep.USB_TIMEOUT -> "车机未返回 USB 授权结果。请解锁手机、检查系统 USB 提示，或重新插线。"
                    usbStep == ConnectionStep.USB_DENIED -> "已拒绝车机 USB 授权。请点击重试并选择允许。"
                    status.message.contains("permission", true) -> "未获得 USB 访问授权，请检查车机和 iPhone 提示。"
                    else -> "请解锁 iPhone，检查数据线、CarPlay 及 VPN 授权。"
                }
                fail(text, "wired_${status.failureKind}")
            }
        }
    }

    private fun wirelessHint(): String {
        val direct = WirelessCarPlaySettings.read(this).useWifiDirect
        return when {
            wirelessProgress.rendered -> "无线连接中断"
            wirelessProgress.stage != null -> wirelessProgress.timeout(wirelessProgress.stage!!, directAttempt)
            lastPhase == "hotspot_start" && direct -> "直连组创建失败，请检查车机 Wi-Fi、定位和热点冲突。"
            lastPhase == "hotspot_start" -> "车机热点启动失败，请手动开启并核对配置。"
            else -> "无线连接未完成，请确认手机已配对且 Wi-Fi 已开启。"
        }
    }

    private fun wirelessTimeout(stage: WirelessStage) {
        if (wirelessProgress.rendered || activeTransport != CarPlayTransport.WIRELESS) return
        val settings = WirelessCarPlaySettings.read(this)
        val hint = wirelessProgress.timeout(stage, directAttempt)
        CarPlayDiagnostics.event(this, "wireless_timeout stage=$stage")
        if (!directAttempt && settings.manualHotspot != null && wirelessProgress.stopManualRetry(stage, retryAttempts)) {
            fail(hint, "check_manual_hotspot")
        } else recoverWireless(hint)
    }

    private fun advanceWireless(stage: WirelessStage) {
        if (activeTransport != CarPlayTransport.WIRELESS || !wirelessProgress.advance(stage)) return
        val id = attemptId
        startupTimeout?.let { mainHandler.removeCallbacks(it) }
        statusView.visibility = View.VISIBLE
        setStatus(wirelessProgress.status(directAttempt) ?: stage.text)
        if (wirelessProgress.waitingForNetwork && joinTip == null) {
            joinTip = Runnable {
                if (isCurrent(id) && wirelessProgress.waitingForNetwork) {
                    wirelessProgress.revealJoinTip()
                    wirelessProgress.status(directAttempt)?.let(::setStatus)
                }
            }.also { mainHandler.postDelayed(it, 9_000L) }
        }
        CarPlayDiagnostics.event(this, "wireless_stage=$stage elapsed_ms=${elapsedSinceConnect()}")
        startupTimeout = Runnable {
            if (isCurrent(id) && wirelessProgress.stage == stage && !wirelessProgress.rendered)
                wirelessTimeout(stage)
        }.also { mainHandler.postDelayed(it, stage.timeoutMs) }
    }

    // ---------------------------------------------------------------- reconnect policy

    private fun recoverWired(reason: String) {
        if (activeTransport != CarPlayTransport.WIRED || manualDisconnect || destroyRequested ||
            reconnectRunnable != null || graceRunnable != null) return
        val present = hasAppleUsbDevice()
        CarPlayDiagnostics.event(this, "usb recovery reason=$reason present=$present retry=$retryAttempts")
        if (!present) {
            state = State.LINK_LOST
            startGraceTimer("usb absent")
            return
        }
        // Retire this generation before scheduling. Closing the link can deliver session-ended,
        // transport-error and failed callbacks in any order; none may cancel the new attempt.
        closeSessionOnly()
        scheduleReconnect("请解锁 iPhone，保持 USB 连接并点击重试。", 1_500L shl retryAttempts)
    }

    private fun recoverWireless(reason: String) {
        if (activeTransport != CarPlayTransport.WIRELESS || reconnectRunnable != null) return
        if (!WirelessCarPlaySettings.read(this).enabled) {
            applyWirelessSetting()
            return
        }
        if (wirelessFirstFrame != 0L &&
            SystemClock.elapsedRealtime() - wirelessFirstFrame >= WirelessStartupPolicy.STABLE_SESSION_MILLIS) {
            retryAttempts = 0
        }
        closeSessionOnly()
        scheduleReconnect(reason, 2_000L shl retryAttempts, wireless = true)
    }

    private fun scheduleReconnect(reason: String, delayMillis: Long, wireless: Boolean = false) {
        if (manualDisconnect || destroyRequested || reconnectRunnable != null) return
        if (retryAttempts >= MAX_AUTO_RETRIES) {
            fail("自动重连未成功。$reason")
            return
        }
        retryAttempts++
        cancelTimers()
        wirelessRetry = wireless
        state = State.LINK_LOST
        appendLog("reconnect #$retryAttempts in ${delayMillis}ms: $reason")
        CarPlayDiagnostics.event(applicationContext, "reconnect wireless=$wireless attempt=$retryAttempts delay_ms=$delayMillis")
        if (wireless) {
            statusView.visibility = View.VISIBLE
            setStatus("无线 CarPlay 将重连（$retryAttempts/$MAX_AUTO_RETRIES）：$reason")
        } else {
            statusView.visibility = View.VISIBLE
            setStatus("正在重新连接 iPhone（$retryAttempts/$MAX_AUTO_RETRIES），请保持 USB 连接…")
        }
        val runnable = Runnable {
            reconnectRunnable = null
            wirelessRetry = false
            if (!manualDisconnect && !destroyRequested && state != State.CONNECTED) {
                closeSessionOnly()
                if (!wireless || WirelessCarPlaySettings.read(this).enabled || hasAppleUsbDevice()) {
                    continueConnection()
                } else {
                    showWirelessDisabled()
                }
            }
        }
        reconnectRunnable = runnable
        mainHandler.postDelayed(runnable, delayMillis)
    }

    private fun startGraceTimer(reason: String) {
        cancelTimers()
        appendLog("grace timer: $reason")
        statusView.visibility = View.VISIBLE
        setStatus("USB 已断开，等待重新插入…")
        val runnable = Runnable {
            graceRunnable = null
            if (!manualDisconnect && !destroyRequested && state != State.CONNECTED) {
                closeSessionOnly()
                state = State.LINK_LOST
                if (hasAppleUsbDevice() || WirelessCarPlaySettings.read(this).enabled) beginConnection()
                else {
                    stopKeepAliveService()
                    setStatus("USB 已断开，请重新插入")
                    waitForAppleDevice()
                }
            }
        }
        graceRunnable = runnable
        mainHandler.postDelayed(runnable, SHORT_LOSS_GRACE_MILLIS)
    }

    private fun cancelTimers() {
        usbWait?.let { mainHandler.removeCallbacks(it) }
        usbWait = null
        reconnectRunnable?.let { mainHandler.removeCallbacks(it) }
        graceRunnable?.let { mainHandler.removeCallbacks(it) }
        reconnectRunnable = null
        graceRunnable = null
        wirelessRetry = false
    }

    private fun fail(message: String, code: String = lastPhase) {
        if (manualDisconnect || destroyRequested) return
        state = State.FAILED
        cancelTimers()
        closeSessionOnly()
        appendLog("failed: $code")
        CarPlayDiagnostics.event(applicationContext, "connection stopped state=failed reason=$code")
        runOnUiThread {
            statusView.visibility = View.VISIBLE
            logView.visibility = View.GONE
            setStatus(message)
            stopKeepAliveService()
        }
    }

    private fun manualDisconnectAndFinish() {
        if (manualDisconnect) return
        manualDisconnect = true
        CarPlayDiagnostics.event(this, "disconnect manual transport=$activeTransport")
        val wired = activeTransport == CarPlayTransport.WIRED && controller != null
        usbReopen.disconnected(connectedNode.takeIf { wired && state == State.CONNECTED })
        state = State.IDLE
        val previous = controller
        closeSessionOnly()
        if (previous != null && !previous.awaitClosed(0)) watchTeardown(applicationContext, previous)
        // The controller unbinds and detaches its own VPN. A delayed stop from this
        // activity must never touch a later connection that is using the same service.
        if (wired) lastManualUsbClose = SystemClock.elapsedRealtime()
        stopKeepAliveService()
        StartupRouter.returnHome(this, held = false)
    }

    private fun closeSessionOnly() {
        releaseTouch()
        stopListeningForMusic()
        musicTrigger = null
        musicDiagnostics?.onRepeatedShortPause = null
        musicDiagnostics?.isolation?.onHint = null
        musicDiagnostics = null
        cancelTimers()
        attemptId++
        reenumerating = false
        startupTimeout?.let { mainHandler.removeCallbacks(it) }
        startupTimeout = null
        joinTip?.let { mainHandler.removeCallbacks(it) }
        joinTip = null
        startupWork?.cancel(true)
        startupWork = null
        airplayWaitStart = 0L
        activeTransport = null
        connectedSettings = null
        wirelessSessions = WirelessSessions()
        val closing = controller
        controller = null
        if (closing != null) {
            lastController = closing
            // Tell the iPhone the AirPlay session is over before the controller tears the
            // iAP2/NCM links down; otherwise iOS can keep the old session and NAK the next
            // USB/NCM link for 15-30 s (slow reconnect).
            runCatching { closing.activeAirPlaySession()?.close() }
        }
        runCatching { closing?.close() }
        runCatching { sink?.close() }
        sink = null
        if (state == State.CONNECTED || state == State.STARTING) state = State.IDLE
    }

    // ---------------------------------------------------------------- USB

    private var usbWait: Runnable? = null

    // Some head units do not broadcast an attach to the live activity. Wait for Android
    // to list the phone without starting the VPN or requesting duplicate dialogs.
    private fun waitForAppleDevice() {
        if (usbWait != null) return
        var polls = 0
        usbWait = object : Runnable {
            override fun run() {
                if (usbWait !== this || manualDisconnect || destroyRequested) return
                if (hasAppleUsbDevice()) {
                    usbWait = null
                    onUsbAttached()
                    return
                }
                if (++polls == 10) {
                    setStatus("系统尚未识别 iPhone，请检查数据线和车机 USB 数据接口。")
                    CarPlayDiagnostics.event(applicationContext, "usb not_listed")
                }
                mainHandler.postDelayed(this, if (polls < 10) 1_000 else 3_000)
            }
        }.also { mainHandler.postDelayed(it, 1_000) }
    }

    private var usbScanGeneration = 0

    private fun onUsbAttached() {
        if (manualDisconnect || destroyRequested || StartupRouter.androidOwnsConnection(this)) return
        CarPlayDiagnostics.event(this, "usb attached")
        appendLog("Apple USB attached")
        if (reconnectRunnable != null && !wirelessRetry) return
        if (activeTransport == CarPlayTransport.WIRED && state == State.STARTING) {
            controller?.checkUsbAttachment()
            return
        }
        if (activeTransport == CarPlayTransport.WIRELESS) closeSessionOnly()
        if (state != State.CONNECTED && state != State.STARTING) {
            retryAttempts = 0
            cancelTimers()
            beginConnection()
        }
    }

    private fun onUsbDetached() {
        if (manualDisconnect || destroyRequested || activeTransport != CarPlayTransport.WIRED) return
        CarPlayDiagnostics.event(this, "usb detached")
        appendLog("Apple USB detached")
        // The preflight worker owns any temporary detach here and rechecks presence before starting.
        if (reopeningUsb && state == State.STARTING && controller == null && startupWork != null) return
        if (state == State.STARTING && (reenumerating || controller?.isUsbTransitionPending() == true)) {
            reenumerating = true
            val id = attemptId
            mainHandler.postDelayed({
                if (isCurrent(id) && reenumerating && state == State.STARTING && !hasAppleUsbDevice()) {
                    reenumerating = false
                    state = State.LINK_LOST
                    startGraceTimer("usb did not return")
                }
            }, 10_000)
            return
        }
        if (state == State.CONNECTED || state == State.STARTING) {
            state = State.LINK_LOST
            startGraceTimer("usb detached")
        }
    }

    private fun hasAppleUsbDevice(): Boolean {
        val manager = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        return runCatching { manager.deviceList.values.any { it.vendorId == APPLE_VENDOR_ID } }.getOrDefault(false)
    }

    private fun registerUsbReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(usbReceiver, filter)
            receiverRegistered = true
        }
    }

    // ---------------------------------------------------------------- UI

    private fun attachTexture(texture: SurfaceTexture) {
        val surface = Surface(texture)
        videoSurface = surface
        appendLog("texture available")
        sink?.setSurface(SCREEN_TYPE_MAIN, surface)
        if (controller != null) runCatching { sink?.refreshPicture(SCREEN_TYPE_MAIN) }
    }

    private fun detachSurface() {
        releaseTouch()
        val surface = videoSurface ?: return
        videoSurface = null
        appendLog("texture destroyed")
        runCatching { sink?.clearSurface(SCREEN_TYPE_MAIN, surface) }
        runCatching { surface.release() }
    }

    // Change how the existing texture is drawn. Never recreate the Surface or
    // negotiate another video session in response to layout or output changes.
    private fun fitPicture() {
        val picture = sink?.mainPicture ?: return
        val width = textureView.width
        val height = textureView.height
        if (!viewport.update(width, height, picture.width, picture.height, pictureTransform)) return
        releaseTouch()
        val rect = viewport.content ?: return
        textureView.isOpaque = pictureTransform.isIdentity
        textureView.setTransform(pictureTransform)
        CarPlayDiagnostics.event(this, "fit window=${width}x$height video=${picture.width}x${picture.height} " +
            "content=${rect.width}x${rect.height} offset=${rect.left},${rect.top}")
    }

    private fun releaseTouch() {
        if (viewport.release()) runCatching { controller?.sendTouch(emptyList()) }
    }

    private fun forwardTouch(event: MotionEvent) {
        val session = controller ?: return
        if (state != State.CONNECTED || videoSurface == null || backgroundHold || destroyRequested) return
        viewport.dispatch(event) { contacts ->
            runCatching { session.sendTouch(contacts) }
        }
    }

    private fun elapsedSinceConnect(): Long =
        if (connectStartElapsed == 0L) 0L else SystemClock.elapsedRealtime() - connectStartElapsed

    private fun createListener(id: Int): AirPlaySessionListener =
        object : AirPlaySessionListener {
            override val wantsTrace: Boolean get() = false
            private val wireless = activeTransport == CarPlayTransport.WIRELESS
            private val initialFrames = AtomicInteger()

            override fun onAudioRouteDiagnostic(session: AirPlaySession, event: String) {
                if (wireless && isCurrent(id)) CarPlayDiagnostics.event(applicationContext, "audio_route $event")
            }

            override fun onConnectionStep(step: ConnectionStep) {
                mainHandler.post {
                    if (!isCurrent(id)) return@post
                    CarPlayDiagnostics.event(applicationContext, "step=$step elapsed_ms=${elapsedSinceConnect()}")
                    when (step) {
                        ConnectionStep.BT_CONNECTED -> advanceWireless(WirelessStage.AUTHENTICATING)
                        ConnectionStep.BT_AUTHENTICATED -> advanceWireless(WirelessStage.AUTHENTICATED)
                        ConnectionStep.WIFI_CONFIG_SENT -> advanceWireless(WirelessStage.WIFI_SENT)
                        ConnectionStep.START_SESSION_SENT -> advanceWireless(WirelessStage.START_SENT)
                        else -> {
                            usbStep = step
                            when (step) {
                                ConnectionStep.USB_ALREADY_GRANTED -> setStatus("车机已授权 USB，无需再次确认。")
                                ConnectionStep.USB_GRANTED -> setStatus("USB 已授权，正在连接 iPhone…")
                                ConnectionStep.USB_REENUMERATING -> {
                                    reenumerating = true
                                    val scan = ++usbScanGeneration
                                    // Some Android 8 head units replace the device node without
                                    // forwarding ATTACHED. Rescan after the engine's same-node check.
                                    mainHandler.postDelayed({
                                        if (scan == usbScanGeneration && isCurrent(id) && state == State.STARTING && reenumerating &&
                                            usbStep == ConnectionStep.USB_REENUMERATING &&
                                            controller?.isUsbTransitionPending() == true) {
                                            val present = hasAppleUsbDevice()
                                            CarPlayDiagnostics.event(applicationContext, "usb rescan present=$present")
                                            if (present) controller?.checkUsbAttachment()
                                            else recoverWired("reenumeration_missing")
                                        }
                                    }, WiredRecovery.RESCAN_MS)
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            }

            override fun onWirelessNetwork(event: WirelessNetworkEvent) {
                mainHandler.post {
                    if (!isCurrent(id) || activeTransport != CarPlayTransport.WIRELESS ||
                        !wirelessProgress.observe(event)) return@post
                    CarPlayDiagnostics.event(applicationContext, "wireless_network=$event elapsed_ms=${elapsedSinceConnect()}")
                    if (wirelessProgress.waitingForNetwork) wirelessProgress.status(directAttempt)?.let(::setStatus)
                }
            }

            override fun onTcpAccepted(event: AirPlayTcpAccepted) {
                mainHandler.post {
                    if (isCurrent(id)) {
                        CarPlayDiagnostics.event(this@EngineHostActivity, "tcp_accepted elapsed_ms=${elapsedSinceConnect()}")
                        appendLog("tcp accepted +${elapsedSinceConnect()}ms")
                        advanceWireless(WirelessStage.TCP)
                    }
                }
            }

            override fun onSessionActive(session: AirPlaySession) {
                mainHandler.post {
                    if (!isCurrent(id)) return@post
                    if (wireless) {
                        val live = controller?.activeAirPlaySession()
                        if (live == null) {
                            // The projection was accepted and lost before this UI callback ran.
                            recoverWireless("无线会话已结束")
                            return@post
                        }
                        if (!wirelessSessions.activate(session, live)) return@post
                        viewport.release() // Never forward an old drag or its release to a replacement phone.
                        stopListeningForMusic()
                        // A replacement requires its own first picture and deadline.
                        if (wirelessProgress.rendered || wirelessProgress.stage == WirelessStage.VIDEO)
                            wirelessProgress = WirelessProgress()
                        wirelessFirstFrame = 0L
                    }
                    state = State.CONNECTED
                    if (holdAudioFocus) sink?.keepMediaFocus(true)
                    reenumerating = false
                    if (activeTransport == CarPlayTransport.WIRED) {
                        connectedNode = getSystemService(UsbManager::class.java).currentAppleNode()
                        lastManualUsbClose = 0L
                        mainHandler.postDelayed({
                            if (isCurrent(id) && state == State.CONNECTED) retryAttempts = 0
                        }, WiredRecovery.STABLE_MS)
                    }
                    airplayWaitStart = 0L
                    cancelTimers()
                    logView.visibility = View.GONE
                    appendLog("session active +${elapsedSinceConnect()}ms; surface=${videoSurface != null}")
                    CarPlayDiagnostics.event(applicationContext, "session_active transport=$activeTransport elapsed_ms=${elapsedSinceConnect()}")
                    videoSurface?.let { surface ->
                        sink?.setSurface(SCREEN_TYPE_MAIN, surface)
                        runCatching { sink?.refreshPicture(SCREEN_TYPE_MAIN) }
                    }
                    setStatus("CarPlay 已连接，等待画面…")
                    advanceWireless(WirelessStage.VIDEO)
                    // Decoder callbacks can beat the active notification. The controller sends
                    // only one first-frame event per wireless session, so replay the latched state.
                    if (wireless && session.hasRenderedMainFrame) onVideoFrameRendered(session)
                    if (!wireless && initialFrames.get() > 0) statusView.pictureReady()
                }
            }

            override fun onSessionEnded(session: AirPlaySession) {
                mainHandler.post {
                    if (!isCurrent(id)) return@post
                    if (wireless && !wirelessSessions.lost(session, controller?.activeAirPlaySession())) {
                        CarPlayDiagnostics.event(applicationContext, "wireless ignored_inactive_end")
                        return@post
                    }
                    releaseTouch()
                    stopListeningForMusic()
                    state = State.LINK_LOST
                    sink?.keepMediaFocus(false)
                    CarPlayDiagnostics.event(this@EngineHostActivity, "session ended transport=$activeTransport")
                    appendLog("session ended")
                    if (activeTransport == CarPlayTransport.WIRELESS) recoverWireless("无线会话已结束")
                    else recoverWired("session_ended")
                }
            }

            override fun onVideoFrameRendered(session: AirPlaySession) {
                // Wireless emits just the first frame of each session, wired emits every frame.
                if (!wireless && initialFrames.get() >= 3) return
                val ordinal = if (wireless) 1 else initialFrames.incrementAndGet()
                if (ordinal > 3) return
                mainHandler.post {
                    if (!isCurrent(id)) return@post
                    if (ordinal == 1) {
                        if (wireless) {
                            if (wirelessProgress.rendered ||
                                !wirelessSessions.ownsFrame(session, controller?.activeAirPlaySession())) return@post
                            wirelessFirstFrame = SystemClock.elapsedRealtime()
                            wirelessProgress.firstFrame()
                            listenForMusic()
                            startupTimeout?.let { mainHandler.removeCallbacks(it) }
                            startupTimeout = null
                        }
                        logView.visibility = View.GONE
                        appendLog("first frame rendered +${elapsedSinceConnect()}ms")
                        CarPlayDiagnostics.event(applicationContext, "first_frame elapsed_ms=${elapsedSinceConnect()}")
                        fullscreen.restore()
                        // No click target should cover a map control once the picture is visible.
                        if (state == State.CONNECTED) statusView.pictureReady()
                    }
                    if (ordinal == 3) logView.visibility = View.GONE
                }
            }

            override fun onTransportError(message: String) {
                mainHandler.post {
                    if (!isCurrent(id)) return@post
                    CarPlayDiagnostics.event(this@EngineHostActivity, "transport error transport=$activeTransport state=$state")
                    appendLog("transport error")
                    statusView.visibility = View.VISIBLE
                    logView.visibility = View.GONE
                    setStatus("连接中断，正在检查连接…")
                    if (activeTransport == CarPlayTransport.WIRELESS) {
                        recoverWireless(wirelessHint())
                    } else {
                        recoverWired("transport_error")
                    }
                }
            }

            // Structured events above are the only source of connection diagnostics.
        }

    private val holdHandler: Handler
        get() = holdHandlerInstance

    private fun adoptHeldSession(expected: AirPlaySession?): Boolean {
        val held = heldController ?: return false
        val transport = heldTransport
        val wireless = transport == CarPlayTransport.WIRELESS
        val changed = wireless && heldSettings?.canResumeWith(WirelessCarPlaySettings.read(this)) != true
        if (expected != null && (held.activeAirPlaySession() !== expected ||
                !CarPlayReturn.stillHeld(this, intent))) return false
        if (changed) CarPlayDiagnostics.event(this, "hold restart reason=wireless_settings_changed")
        if (changed || held.isClosed() || held.activeAirPlaySession() == null ||
            EnginePersistence.pairingResetRequested(this) ||
            wireless && requestedTransport() != CarPlayTransport.WIRELESS) {
            if (expected == null) releaseHeldSession()
            return false
        }
        holdHandler.removeCallbacks(releaseHeldRunnable)
        holdHandler.removeCallbacks(retryHeldRunnable)
        heldRetryQueued = false
        controller = held
        sink = heldSink
        activeTransport = transport
        holdAudioFocus = heldAudioFocus
        connectedSettings = heldSettings
        directAttempt = connectedSettings?.useWifiDirect == true
        heldSettings = null
        heldController = null
        heldSink = null
        heldTransport = null
        state = State.CONNECTED
        connectStartElapsed = SystemClock.elapsedRealtime()
        val id = ++attemptId
        val listener = createListener(id)
        musicTrigger = heldMusicTrigger
        heldMusicTrigger = null
        heldMusic?.let { observeMusic(it, id) }
        heldMusic = null
        held.musicProjectionVisible = resumedForMusic
        held.attachUi(listener) { status -> reportStatus(id, status) }
        // Recheck after the listener swap. The background listener may have seen the last event.
        val live = held.activeAirPlaySession()
        if (live == null || expected != null && live !== expected) {
            closeSessionOnly()
            return false
        }
        if (wireless) {
            wirelessSessions.activate(live, live)
            if (holdAudioFocus) sink?.keepMediaFocus(true)
            if (live.hasRenderedMainFrame) {
                wirelessProgress.firstFrame()
                wirelessFirstFrame = SystemClock.elapsedRealtime()
            } else advanceWireless(WirelessStage.VIDEO)
        }
        videoSurface?.let { surface ->
            sink?.setSurface(SCREEN_TYPE_MAIN, surface)
            runCatching { sink?.refreshPicture(SCREEN_TYPE_MAIN) }
        }
        startKeepAliveService()
        if (!wireless || wirelessProgress.rendered) statusView.pictureReady()
        fullscreen.restore()
        listenForMusic()
        CarPlayDiagnostics.event(this, "hold resumed transport=$transport")
        appendLog("adopted background session")
        runOnUiThread { logView.visibility = View.GONE }
        return true
    }

    private fun holdSessionAndFinish() {
        if (manualDisconnect || backgroundHold || state != State.CONNECTED || controller == null) return
        backgroundHold = true
        releaseTouch()
        controller?.musicProjectionVisible = false
        stopListeningForMusic()
        heldMusicTrigger = musicTrigger
        musicTrigger = null
        musicDiagnostics?.onRepeatedShortPause = null
        musicDiagnostics?.isolation?.onHint = null
        heldMusic = musicDiagnostics
        musicDiagnostics = null
        cancelTimers()
        videoSurface?.let { surface -> runCatching { sink?.clearSurface(SCREEN_TYPE_MAIN, surface) } }
        val owner = controller ?: return
        heldController = owner
        heldSink = sink
        heldTransport = activeTransport
        heldAudioFocus = holdAudioFocus
        heldSettings = connectedSettings
        heldRetries = 0
        heldRetryQueued = false
        owner.attachUi(object : AirPlaySessionListener {
            override fun onSessionActive(session: AirPlaySession) {
                holdHandlerInstance.post {
                    if (heldController === owner && heldAudioFocus &&
                        owner.activeAirPlaySession() === session) heldSink?.keepMediaFocus(true)
                }
            }
            override fun onAudioRouteDiagnostic(session: AirPlaySession, event: String) {
                if (heldController === owner && heldTransport == CarPlayTransport.WIRELESS) {
                    appContextRef?.let { CarPlayDiagnostics.event(it, "audio_route $event") }
                }
            }
            override fun onSessionEnded(session: AirPlaySession) = queueHeldRetry(owner)
        }) { status ->
            if (status is CarPlayStatus.Failed) queueHeldRetry(owner)
        }
        // Cover a disconnect between the button tap and installation of the new listener.
        if (heldTransport == CarPlayTransport.WIRELESS && owner.activeAirPlaySession() == null) queueHeldRetry(owner)
        controller = null
        sink = null
        holdHandler.postDelayed(releaseHeldRunnable, HOLD_SESSION_MILLIS)
        CarPlayDiagnostics.event(this, "hold started transport=$heldTransport")
        appendLog("session held in background")
        StartupRouter.returnHome(this, held = true)
    }

    private fun statusText(status: CarPlayStatus): String = when (status) {
        is CarPlayStatus.Failed -> "连接失败：" + status.message
        is CarPlayStatus.HotspotReady -> "无线网络已就绪，等待蓝牙连接…"
        CarPlayStatus.DiscoveringMfi -> "正在发现 MFi…"
        CarPlayStatus.WaitingForMfi -> "等待 MFi 响应…"
        CarPlayStatus.MfiReady -> "MFi 就绪"
        CarPlayStatus.DiscoveringIphone -> "正在发现 iPhone…"
        CarPlayStatus.WaitingForIphone -> "等待 iPhone…"
        is CarPlayStatus.IphoneNotListed -> "未识别到 iPhone，请检查数据线和车机 USB 接口。"
        CarPlayStatus.RequestingIphonePermission -> "请在车机上允许 USB 访问，并在 iPhone 上确认 CarPlay。"
        CarPlayStatus.WaitingForReenumeration -> "正在等待车机重新识别 iPhone…"
        CarPlayStatus.SelectingConfiguration -> "正在切换到有线 CarPlay…"
        CarPlayStatus.OpeningDataPaths -> "正在打开数据通道…"
        CarPlayStatus.Pairing -> "正在配对…"
        CarPlayStatus.ConnectingControl -> "正在建立控制连接…"
        CarPlayStatus.AttachingNetwork -> "正在建立网络连接…"
        CarPlayStatus.RunningControl -> "控制通道已连接，准备 AirPlay…"
        CarPlayStatus.ControlEnded -> "控制连接已结束"
        CarPlayStatus.WaitingForPairedIphone -> "等待已配对 iPhone…"
        CarPlayStatus.ConnectingBluetooth -> "正在连接蓝牙…"
        CarPlayStatus.RunningWireless -> "蓝牙已连接，等待 iPhone 响应…"
        CarPlayStatus.WirelessActive -> "无线 CarPlay 已连接"
        CarPlayStatus.WirelessActiveFallback -> "无线 CarPlay 已连接（回退模式）"
        CarPlayStatus.StartingHotspot -> if (WirelessCarPlaySettings.read(this).useWifiDirect)
            "正在建立 Wi-Fi 直连网络…" else "正在启动热点…"
        CarPlayStatus.RequestingMfiPermission -> "等待 MFi 权限…"
        else -> status.javaClass.simpleName
    }

    private fun canRetryWired(): Boolean =
        activeTransport == CarPlayTransport.WIRED && state == State.STARTING &&
            airplayWaitStart > 0 && SystemClock.elapsedRealtime() - airplayWaitStart >= WiredRecovery.MANUAL_RETRY_MS

    private fun setStatus(message: String) {
        val heading = when {
            state == State.FAILED -> "CarPlay · 连接失败"
            activeTransport == CarPlayTransport.WIRED -> "CarPlay · USB"
            activeTransport != CarPlayTransport.WIRELESS -> "CarPlay"
            directAttempt -> "CarPlay · Wi-Fi 直连"
            else -> "CarPlay · 车机热点"
        }
        statusView.present(heading, message, state == State.FAILED || canRetryWired())
    }

    private fun appendLog(message: String) {
        if (!diagnosticsEnabled) return
        runOnUiThread {
            val line = "[%d] %s".format((SystemClock.elapsedRealtime() / 1000) % 10000, message.take(60).replace("\n", " "))
            logLines.addLast(line)
            while (logLines.size > 20) logLines.removeFirst()
            if (statusView.visibility == View.VISIBLE && logView.visibility == View.VISIBLE)
                logView.text = logLines.takeLast(3).joinToString("\n")
        }
    }

    private fun showDiagnosticLog() {
        if (!diagnosticsEnabled || statusView.visibility != View.VISIBLE) return
        val tail = logLines.takeLast(3)
        if (tail.isEmpty()) return
        logView.text = tail.joinToString("\n")
        logView.visibility = View.VISIBLE
    }

    private fun onPhase(status: CarPlayStatus) {
        val phase = when (status) {
            CarPlayStatus.DiscoveringMfi -> "mfi_discovery"
            CarPlayStatus.WaitingForMfi -> "mfi_waiting"
            CarPlayStatus.RequestingMfiPermission -> "mfi_permission"
            CarPlayStatus.MfiReady -> "mfi_ready"
            CarPlayStatus.StartingHotspot -> "hotspot_start"
            is CarPlayStatus.HotspotReady -> "hotspot_ready"
            CarPlayStatus.WaitingForPairedIphone -> "paired_iphone_waiting"
            CarPlayStatus.ConnectingBluetooth -> "bluetooth_connecting"
            CarPlayStatus.RunningWireless -> "wireless_discovery"
            CarPlayStatus.WirelessActive -> "wireless_active"
            CarPlayStatus.WirelessActiveFallback -> "wireless_active_fallback"
            CarPlayStatus.DiscoveringIphone -> "iphone_discovery"
            CarPlayStatus.WaitingForIphone -> "iphone_waiting"
            is CarPlayStatus.IphoneNotListed -> "iphone_not_listed"
            CarPlayStatus.RequestingIphonePermission -> "usb_permission"
            CarPlayStatus.WaitingForReenumeration -> "usb_reenumeration"
            CarPlayStatus.SelectingConfiguration -> "usb_configuration"
            CarPlayStatus.OpeningDataPaths -> "usb_open_data"
            CarPlayStatus.Pairing -> "pairing"
            CarPlayStatus.ConnectingControl -> "connecting_control"
            CarPlayStatus.AttachingNetwork -> "attaching_network"
            CarPlayStatus.RunningControl -> "control_ready"
            CarPlayStatus.ControlEnded -> "control_ended"
            is CarPlayStatus.Failed -> return
        }
        lastPhase = phase
        appendLog("phase $phase +${elapsedSinceConnect()}ms")
        CarPlayDiagnostics.event(applicationContext, "phase=$phase elapsed_ms=${elapsedSinceConnect()}")
        if (status == CarPlayStatus.RunningControl) noteAirplayWaitStart()
    }

    private fun noteAirplayWaitStart() {
        if (airplayWaitStart != 0L) return
        airplayWaitStart = SystemClock.elapsedRealtime()
        val id = attemptId
        mainHandler.postDelayed({ waitingProgress(id) }, 4_000)
    }

    private fun waitingProgress(id: Int) {
        if (!isCurrent(id) || airplayWaitStart == 0L || state == State.CONNECTED) return
        val waited = (SystemClock.elapsedRealtime() - airplayWaitStart) / 1000
        runOnUiThread {
            showDiagnosticLog()
            statusView.visibility = View.VISIBLE
            setStatus("等待 iPhone 打开 CarPlay（已 ${waited} 秒）…")
        }
        mainHandler.postDelayed({ waitingProgress(id) }, 2_000)
    }

    // ---------------------------------------------------------------- keepalive

    private fun startKeepAliveService() {
        val intent = Intent(this, EngineKeepAliveService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
        }
    }

    private fun stopKeepAliveService() {
        runCatching { stopService(Intent(this, EngineKeepAliveService::class.java)) }
    }

    companion object {
        private var pausedHost = WeakReference<EngineHostActivity>(null)

        // Service requests and activity lifecycle events are serialized on the main thread.
        internal fun returnableSession(context: Context, hold: String?): AirPlaySession? {
            val host = if (hold != null) null else {
                pausedHost.get()?.takeIf { it.canReturnToProjection() } ?: return null
            }
            val owner = (if (host != null) host.controller else heldController) ?: return null
            if (owner.isClosed() || EnginePersistence.pairingResetRequested(context)) return null
            val transport = if (host != null) host.activeTransport else heldTransport
            if (transport == CarPlayTransport.WIRELESS) {
                val settings = if (host != null) host.connectedSettings else heldSettings
                if (settings?.canResumeWith(WirelessCarPlaySettings.read(context)) != true) return null
                val usb = context.getSystemService(UsbManager::class.java)
                if (runCatching { usb?.deviceList?.values?.any { it.vendorId == APPLE_VENDOR_ID } }
                        .getOrNull() != false) return null
            } else if (transport != CarPlayTransport.WIRED) return null
            return owner.activeAirPlaySession()
        }

        private val usbReopen = UsbReopen()
        private var connectedNode: UsbNode? = null
        @Volatile private var lastManualUsbClose = 0L
        @Volatile private var lastController: CarPlayController? = null
        internal fun musicBroadcastPeer(device: android.bluetooth.BluetoothDevice?): String {
            val current = lastController ?: return "unknown"
            if (device == null) return "unknown"
            val same = runCatching { current.isMusicBroadcastFromCurrentPhone(device) }.getOrNull()
            if (current !== lastController) return "unknown"
            return when (same) { true -> "current"; false -> "other"; null -> "unknown" }
        }
        @Volatile private var heldController: CarPlayController? = null
        @Volatile private var heldSink: AndroidMediaSink? = null
        private var heldTransport: CarPlayTransport? = null
        private var heldAudioFocus = false
        private var heldMusic: PlaybackDiagnostics? = null
        private var heldMusicTrigger: CarMusicTrigger? = null
        private var heldSettings: WirelessCarPlaySettings? = null
        @Volatile private var appContextRef: Context? = null
        private val holdHandlerInstance = Handler(Looper.getMainLooper())
        private val releaseHeldRunnable = Runnable { releaseHeldSession() }
        private var heldRetries = 0
        private var heldRetryQueued = false
        private val retryHeldRunnable = Runnable {
            heldRetryQueued = false
            val held = heldController
            val context = appContextRef
            if (held != null && context != null && held.activeAirPlaySession() == null) {
                val usb = context.getSystemService(UsbManager::class.java)
                val applePresent = usb?.deviceList?.values?.any { it.vendorId == APPLE_VENDOR_ID } == true
                if (heldTransport == CarPlayTransport.WIRED) {
                    if (applePresent) {
                        CarPlayDiagnostics.event(context, "held_wired_retry attempt=$heldRetries")
                        held.reconnectIphone()
                    }
                } else if (applePresent || EnginePersistence.pairingResetRequested(context) ||
                    heldSettings?.canResumeWith(WirelessCarPlaySettings.read(context)) != true) {
                    releaseHeldSession()
                } else {
                    CarPlayDiagnostics.event(context, "held_wireless_retry attempt=$heldRetries")
                    held.reconnectIphone()
                }
            }
        }
        private const val HOLD_SESSION_MILLIS = StartupRouter.HOLD_MS

        internal fun heldAppleUsbAttached() {
            val owner = heldController ?: return
            if (heldTransport != CarPlayTransport.WIRED || heldRetryQueued || heldRetries >= MAX_AUTO_RETRIES) return
            if (owner.isClosed()) return
            heldRetryQueued = true
            heldRetries++
            holdHandlerInstance.postDelayed(retryHeldRunnable, 2_000)
        }

        private fun queueHeldRetry(owner: CarPlayController) {
            holdHandlerInstance.post {
                if (heldController !== owner || heldTransport != CarPlayTransport.WIRELESS ||
                    owner.activeAirPlaySession() != null || heldRetryQueued) return@post
                heldSink?.keepMediaFocus(false)
                if (heldRetries >= MAX_AUTO_RETRIES) {
                    releaseHeldSession()
                } else {
                    heldRetryQueued = true
                    holdHandlerInstance.postDelayed(retryHeldRunnable, 2_000L shl heldRetries)
                    heldRetries++
                }
            }
        }

        internal fun stopHeldWirelessIfDisabled(context: Context) {
            if (heldTransport == CarPlayTransport.WIRELESS && !WirelessCarPlaySettings.read(context).enabled) {
                releaseHeldSession()
            }
        }

        // close() returns before the phone, USB and VPN have finished releasing.
        // Gate a fast manual switch without sleeping or binding a stopped service.
        private fun watchTeardown(app: Context, previous: CarPlayController) {
            val token = StartupRouter.markClosing(app)
            Thread({
                if (previous.awaitClosed(Long.MAX_VALUE))
                    holdHandlerInstance.post { StartupRouter.closed(app, token) }
            }, "CarMore-wait-for-close").apply { isDaemon = true }.start()
        }

        /** Called only on the main thread after the private service has checked the hold token. */
        internal fun releaseHeldForAndroid(done: (Boolean) -> Unit) {
            val app = appContextRef ?: return done(false)
            val closing = heldController ?: return done(false)
            val token = StartupRouter.heldToken(app) ?: return done(false)
            val requested = releaseHeldSession(forAndroid = true)
            // close() starts asynchronous USB, VPN and wireless teardown. Keep the service alive
            // until it has reported the result, and never stop a newer controller on a late reply.
            Thread({
                val closed = closing.awaitClosed(8_000L)
                holdHandlerInstance.post {
                    val same = lastController === closing && heldController == null
                    val ours = same && token == StartupRouter.heldToken(app)
                    val ok = ours && requested && closed
                    if (ours) {
                        if (!closed) watchTeardown(app, closing)
                        StartupRouter.clearReturn(app)
                    }
                    done(ok && StartupRouter.heldToken(app) == null)
                    if (same) runCatching { app.stopService(Intent(app, EngineKeepAliveService::class.java)) }
                }
            }, "CarMore-apple-handoff").start()
        }

        private fun releaseHeldSession(forAndroid: Boolean = false): Boolean {
            holdHandlerInstance.removeCallbacks(retryHeldRunnable)
            heldRetryQueued = false
            holdHandlerInstance.removeCallbacks(releaseHeldRunnable)
            val closing = heldController
            val media = heldSink
            if (closing != null) appContextRef?.let {
                if (!forAndroid) StartupRouter.clearReturn(it)
                CarPlayDiagnostics.event(it, "hold released transport=$heldTransport")
            }
            heldController = null
            heldSink = null
            heldTransport = null
            heldSettings = null
            heldMusic = null
            heldMusicTrigger = null
            if (closing != null) {
                lastController = closing
                runCatching { closing.activeAirPlaySession()?.close() }
            }
            val controllerClosed = runCatching { closing?.close() }.isSuccess
            val mediaClosed = runCatching { media?.close() }.isSuccess
            if (!forAndroid) appContextRef?.let { context ->
                runCatching { context.stopService(Intent(context, EngineKeepAliveService::class.java)) }
            }
            return controllerClosed && mediaClosed
        }

        internal const val APPLE_VENDOR_ID = 0x05ac
        private const val SCREEN_TYPE_MAIN = 110
        private const val REQUEST_AUDIO = 41
        private const val REQUEST_VPN = 42
        private const val SHORT_LOSS_GRACE_MILLIS = 3_000L
        private const val MAX_AUTO_RETRIES = 3
    }
}
