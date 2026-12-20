package com.carmore.app

import android.Manifest
import android.content.pm.PackageManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import com.shilapi.xcertplay.airplay.WirelessNetworkEvent
import com.shilapi.xcertplay.network.CarHotspotConfigRead
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.network.CarHotspotStatus
import com.shilapi.xcertplay.network.CarHotspotTethering

/** Used by connection startup and the read-only hardware check. Never requests permissions. */
internal fun Context.missingWirelessPermissions(settings: WirelessCarPlaySettings): List<String> = buildList {
    if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
    if (settings.useWifiDirect) {
        if (Build.VERSION.SDK_INT >= 33 && applicationInfo.targetSdkVersion >= 33) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    if (Build.VERSION.SDK_INT >= 37 && applicationInfo.targetSdkVersion >= 37) {
        add(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
}.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

/** Driver actions are terminal for an attempt. Repeating them blindly cannot fix a setting. */
internal enum class SetupIssue(val hint: String) {
    BLUETOOTH_UNAVAILABLE("车机未向应用提供蓝牙连接。请检查系统蓝牙，或使用有线连接。"),
    BLUETOOTH_OFF("请开启车机蓝牙，再连接已配对的 iPhone。"),
    NO_PHONE("请先在车机蓝牙设置中配对 iPhone。"),
    SELECTED_PHONE_MISSING("首选 iPhone 已不在配对列表中。请重新配对或重新选择。"),
    DIRECT_UNAVAILABLE("车机未提供 Wi-Fi 直连服务，请改用车机热点。"),
    WIFI_UNAVAILABLE("无法使用车机的 Wi-Fi 服务，请检查系统设置或改用有线连接。"),
    WIFI_STARTING("车机 Wi-Fi 仍在开启，请稍等，开启后会继续连接。"),
    WIFI_STOPPING("车机 Wi-Fi 正在关闭，请等关闭后重新打开。"),
    WIFI_UNKNOWN("暂时读不到车机 Wi-Fi 状态，请检查系统 Wi-Fi 开关后重试。"),
    WIFI_OFF("请打开车机 Wi-Fi 后重试。若与车机热点冲突，请先关闭热点。"),
    SWITCH_CANCELLED("本次网络切换已取消，请重新连接。"),
    HOTSPOT_OFF("请打开车机热点，或在无线 CarPlay 设置中启用「连接过程中自动补开热点」。"),
    DIRECT_PERMISSION("请允许 CarMore 修改系统设置，或手动关闭热点并打开 Wi-Fi。"),
    DIRECT_START_FAILED("车机未能切换到直连，请关闭热点并打开 Wi-Fi 后重试。"),
    HOTSPOT_PERMISSION("请允许 CarMore 修改系统设置，或手动打开车机热点。"),
    HOTSPOT_START_FAILED("车机热点未能自动开启。请在系统中手动打开后重试。"),
    HOTSPOT_UNREADABLE("车机未提供可用的热点配置，请手填名称、密码或改用 Wi-Fi 直连。"),
    HOTSPOT_MISMATCH("手填热点名称或密码与车机设置不符，请核对或恢复自动读取。"),
    ACCESS_DENIED("车机拒绝访问蓝牙或 Wi-Fi，请检查应用权限后重试。"),
    NETWORK_UNAVAILABLE("车机无线服务未就绪，请检查蓝牙和 Wi-Fi 后重试。"),
}

internal class WirelessSetup(
    val credentials: CarHotspotSavedCredentials? = null,
    val issue: SetupIssue? = null,
) {
    companion object {
        // A settings tap can still be turning Wi-Fi on when the projection activity opens.
        // Only wait for a transition already in progress. Sleeping is interruptible on the startup worker.
        internal fun awaitDirectWifi(readState: () -> Int?, sleep: (Long) -> Unit): SetupIssue? {
            var state = readState()
            var polls = 0
            while (state == WifiManager.WIFI_STATE_ENABLING && polls < 30) {
                sleep(100L)
                polls++
                state = readState()
            }
            return when (state) {
                WifiManager.WIFI_STATE_ENABLED -> null
                WifiManager.WIFI_STATE_ENABLING -> SetupIssue.WIFI_STARTING
                WifiManager.WIFI_STATE_DISABLED -> SetupIssue.WIFI_OFF
                WifiManager.WIFI_STATE_DISABLING -> SetupIssue.WIFI_STOPPING
                null -> SetupIssue.WIFI_UNAVAILABLE
                else -> SetupIssue.WIFI_UNKNOWN
            }
        }

        internal fun entryIssue(context: Context, direct: Boolean, result: CarHotspotTethering.Result): SetupIssue? {
            // A stale selection must not reach the fallback that can start the old hotspot.
            if (result == CarHotspotTethering.Result.CANCELLED) return SetupIssue.SWITCH_CANCELLED
            // Some head units finish enabling Wi-Fi after our wait expires. Only an
            // actual pending start should arm the existing radio-ready listener.
            if (direct && result == CarHotspotTethering.Result.TIMED_OUT &&
                context.applicationContext.getSystemService(WifiManager::class.java)?.wifiState ==
                    WifiManager.WIFI_STATE_ENABLING) return SetupIssue.WIFI_STARTING
            if (!direct && result == CarHotspotTethering.Result.UNSUPPORTED &&
                CarHotspotStatus.isEnabled(context) == null) return null
            return WirelessModeSwitch.problem(direct, result)
        }

        // Called only on the startup worker. Never log the configuration or any device identifiers.
        fun prepare(context: Context, settings: WirelessCarPlaySettings, entering: Boolean = true): WirelessSetup {
            // A cold launch can go directly to the projection process, bypassing home.
            // Restore the saved mode once, before checking for the phone. Ordinary
            // reconnection keeps the existing policy for automatic hotspot recovery.
            if (entering && settings.enabled) {
                val direct = settings.useWifiDirect
                val result = WirelessModeSwitch.match(context.applicationContext, direct,
                    WirelessModeSwitch.Source.PROJECTION) { Thread.currentThread().isInterrupted }
                entryIssue(context, direct, result)?.let { return WirelessSetup(issue = it) }
            } else if (settings.enabled && StartupRouter.androidOwnsConnection(context.applicationContext)) {
                // Automatic retries bypass match(). Never restart a stale wireless attempt.
                return WirelessSetup(issue = SetupIssue.SWITCH_CANCELLED)
            }
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: return WirelessSetup(issue = SetupIssue.BLUETOOTH_UNAVAILABLE)
            if (adapter.state == android.bluetooth.BluetoothAdapter.STATE_TURNING_ON) {
                val until = android.os.SystemClock.elapsedRealtime() + 3_000
                while (!adapter.isEnabled && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(100)
            }
            if (!adapter.isEnabled) return WirelessSetup(issue = SetupIssue.BLUETOOTH_OFF)
            val paired = try {
                adapter.bondedDevices.orEmpty()
            } catch (_: SecurityException) {
                return WirelessSetup(issue = SetupIssue.ACCESS_DENIED)
            }
            if (paired.isEmpty()) return WirelessSetup(issue = SetupIssue.NO_PHONE)
            if (settings.preferredPhone != null && paired.none { it.address == settings.preferredPhone })
                return WirelessSetup(issue = SetupIssue.SELECTED_PHONE_MISSING)
            val app = context.applicationContext
            if (settings.useWifiDirect) {
                if (app.getSystemService(WifiP2pManager::class.java) == null)
                    return WirelessSetup(issue = SetupIssue.DIRECT_UNAVAILABLE)
                val wifi = app.getSystemService(WifiManager::class.java)
                return WirelessSetup(issue = awaitDirectWifi({ wifi?.wifiState }, Thread::sleep))
            }
            val enabled = CarHotspotStatus.isEnabled(app)
            if (enabled == false && !settings.autoHotspot) return WirelessSetup(issue = SetupIssue.HOTSPOT_OFF)
            val manual = settings.manualHotspot
            fun read() = if (manual != null && Build.VERSION.SDK_INT >= 30) null else
                CarHotspotConfigRead.read(app, mayAsk = false, log = {}).credentials?.takeIf(CarHotspotConfigRead::usable)
            var actual = read()
            // Some Android 8 head units expose the saved configuration only while tethering.
            // Do not reject auto-start before it has had a chance to create that interface.
            if (manual == null && actual == null && settings.autoHotspot && enabled != true) {
                if (StartupRouter.androidOwnsConnection(app)) return WirelessSetup(issue = SetupIssue.SWITCH_CANCELLED)
                val result = CarHotspotTethering.enable(app,
                    isCancelled = { Thread.currentThread().isInterrupted }, log = {})
                CarPlayDiagnostics.event(app, "hotspot_enable result=$result")
                if (result != CarHotspotTethering.Result.READY) return WirelessSetup(issue =
                    if (result == CarHotspotTethering.Result.PERMISSION_REQUIRED) SetupIssue.HOTSPOT_PERMISSION
                    else SetupIssue.HOTSPOT_START_FAILED)
                actual = read()
            }
            return resolve(manual, actual)
        }

        fun resolve(manual: CarHotspotSavedCredentials?, actual: CarHotspotSavedCredentials?): WirelessSetup =
            when {
                CarHotspotConfigRead.mismatch(manual, actual) -> WirelessSetup(issue = SetupIssue.HOTSPOT_MISMATCH)
                manual != null || actual != null -> WirelessSetup(manual ?: actual)
                else -> WirelessSetup(issue = SetupIssue.HOTSPOT_UNREADABLE)
            }
    }
}

/** The transport watchdog starts only after StartSession. Cover earlier stalls and the first picture too. */
internal enum class WirelessStage(val timeoutMs: Long, val text: String, val timeoutText: String) {
    BLUETOOTH(35_000, "正在建立蓝牙控制连接…", "车机蓝牙没有收到手机响应，请检查配对或选择首选 iPhone。"),
    AUTHENTICATING(40_000, "蓝牙已连接，等待 iPhone 确认 CarPlay…", "蓝牙握手超时，请解锁 iPhone 并允许 CarPlay。"),
    AUTHENTICATED(35_000, "蓝牙验证完成，等待 iPhone 请求网络…", "手机未请求无线网络，请确认 iPhone 的 Wi-Fi 和 CarPlay 已开启。"),
    WIFI_SENT(35_000, "已发送 Wi-Fi 配置，等待 iPhone 回应…", "还没收到投屏连接，请在 iPhone 的 Wi-Fi 里选择车机热点，打开“自动加入”。"),
    START_SENT(35_000, "已请求投屏，等待 iPhone 连接…", "投屏请求已发出，仍未收到连接。请在 iPhone 的 Wi-Fi 里选择车机热点，打开“自动加入”。"),
    TCP(30_000, "手机已连入，正在建立投屏会话…", "手机已连入，但投屏协商超时。"),
    VIDEO(25_000, "已连接，正在等待画面…", "会话已建立，但没有收到首帧画面。"),
}

internal class WirelessProgress {
    var stage: WirelessStage? = null
        private set
    var rendered = false
        private set

    fun advance(next: WirelessStage): Boolean {
        if (rendered || (stage?.ordinal ?: -1) >= next.ordinal) return false
        stage = next
        return true
    }

    private val network = mutableSetOf<WirelessNetworkEvent>()
    private var showJoinTip = false
    val waitingForNetwork get() = !rendered && (stage == WirelessStage.WIFI_SENT || stage == WirelessStage.START_SENT)
    val reachedControl get() = WirelessNetworkEvent.CONTROL_REACHED in network ||
        WirelessNetworkEvent.CONTROL_ACCEPTED in network || WirelessNetworkEvent.CONTROL_REFUSED in network

    // These events may precede StartSession and may repeat for each address family.
    // They must never extend the attempt or stand in for a real incoming session.
    fun observe(event: WirelessNetworkEvent): Boolean = !rendered && network.add(event)

    fun revealJoinTip() { if (waitingForNetwork) showJoinTip = true }

    fun stopManualRetry(at: WirelessStage, retries: Int): Boolean {
        if (at != WirelessStage.WIFI_SENT && at != WirelessStage.START_SENT) return false
        if (reachedControl) return false
        // Only one automatic retry after losing the Bluetooth bootstrap, never an endless loop.
        return retries > 0 || WirelessNetworkEvent.WIFI_WAIT_CONTINUES !in network
    }

    fun status(direct: Boolean): String? {
        if (!waitingForNetwork) return stage?.text
        return when {
            WirelessNetworkEvent.CONTROL_ACCEPTED in network -> "手机已回应，等待投屏连接…"
            WirelessNetworkEvent.CONTROL_REFUSED in network -> "手机未接受投屏请求，请查看 iPhone 上的提示。"
            reachedControl -> "已与手机建立网络联系，等待投屏连接…"
            WirelessNetworkEvent.CONTROL_FOUND in network -> "已发现投屏服务，正在联系手机…"
            showJoinTip && direct -> "等待手机回应，请确认 iPhone 的 Wi-Fi 和蓝牙已开启…"
            showJoinTip -> "仍在等待手机。请在 iPhone 的 Wi-Fi 里点车机热点，打开“自动加入”。"
            else -> stage?.text
        }
    }

    fun timeout(at: WirelessStage, direct: Boolean): String {
        if (at != WirelessStage.WIFI_SENT && at != WirelessStage.START_SENT) return at.timeoutText
        return when {
            WirelessNetworkEvent.CONTROL_ACCEPTED in network -> "手机已回应，但未开始投屏。请解锁 iPhone，查看 CarPlay 提示。"
            WirelessNetworkEvent.CONTROL_REFUSED in network -> "手机未接受投屏请求，请解锁 iPhone，检查 CarPlay 设置。"
            reachedControl -> "已与手机建立网络联系，但投屏没有开始。请查看 iPhone 上的提示。"
            WirelessNetworkEvent.CONTROL_FOUND in network -> "已发现投屏服务，联系手机超时。请检查手机和车机的 Wi-Fi 连接。"
            direct -> "未收到直连投屏连接，请检查 iPhone 的 Wi-Fi 或改用车机热点。"
            else -> at.timeoutText
        }
    }

    fun firstFrame() { rendered = true }
}

/** One wireless controller can accept several sockets. Only the active projection owns the UI. */
internal class WirelessSessions<T : Any> {
    private var owner: T? = null

    fun activate(session: T, live: T?): Boolean {
        if (live !== session || owner === session) return false
        owner = session
        return true
    }

    fun ownsFrame(session: T, live: T?) = owner === session && live === session

    // TCP probes and superseded sessions also emit "ended". Keep the startup timeout for probes.
    fun lost(session: T, live: T?) = owner === session && live == null
}
