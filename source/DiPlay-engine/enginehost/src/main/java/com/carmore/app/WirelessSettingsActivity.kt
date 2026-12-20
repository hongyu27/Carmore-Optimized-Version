package com.carmore.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.shilapi.xcertplay.EnginePersistence
import com.shilapi.xcertplay.network.CarHotspotConfigRead
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import com.shilapi.xcertplay.orchestration.ManualHotspotValidation
import com.shilapi.xcertplay.network.CarHotspotStatus
import com.shilapi.xcertplay.network.CarHotspotTethering.Result as RadioResult
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.Future

class WirelessSettingsActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var theme: Palette
    private lateinit var enableSwitch: Switch
    private lateinit var modeRow: TextView
    private lateinit var detected: TextView
    private lateinit var hotspotCard: LinearLayout
    private lateinit var autoHotspotRow: TextView
    private lateinit var manualHotspotRow: TextView
    private lateinit var phoneAudio: PhoneAudioPanel
    private lateinit var selection: WirelessCarPlaySettings
    private val probeExecutor = Executors.newSingleThreadExecutor()
    private var probe: Future<*>? = null
    private var probeId = 0
    private var foreground = false
    private var manualAction = false
    private var switching = false
    private var switchId = 0
    private var pendingPermission: Boolean? = null
    private var switchHint: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        theme = palette()
        window.statusBarColor = theme.background
        window.navigationBarColor = theme.background
        window.decorView.systemUiVisibility =
            if (SettingsTheme.isDark(this)) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        selection = WirelessCarPlaySettings.read(this)
        pendingPermission = savedInstanceState?.takeIf { it.containsKey("pending_radio") }?.getBoolean("pending_radio")

        val root = FrameLayout(this).apply { setBackgroundColor(theme.background) }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(40))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        content.addView(TextView(this).apply {
            text = "无线 CarPlay"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(theme.text)
        })
        content.addView(TextView(this).apply {
            text = "启用后，进入首页或无线投屏时会按所选方式打开热点或 Wi-Fi。关闭后停止无线连接，不影响有线。"
            textSize = 13f
            setTextColor(theme.secondary)
            setPadding(0, dp(4), 0, dp(16))
        })

        val enableCard = card()
        enableSwitch = Switch(this).apply {
            isChecked = selection.enabled
            contentDescription = "启用无线 CarPlay"
        }
        enableCard.addView(labelRow("启用无线 CarPlay", enableSwitch))
        content.addView(enableCard)

        val modeCard = card()
        modeCard.addView(sectionTitle("连接方式"))
        modeRow = TextView(this).apply {
            textSize = 16f
            setTextColor(theme.accent)
            setPadding(0, dp(10), 0, 0)
            isClickable = true
            setOnClickListener {
                AlertDialog.Builder(this@WirelessSettingsActivity, SettingsTheme.dialogTheme(this@WirelessSettingsActivity))
                    .setTitle("无线连接方式")
                    .setSingleChoiceItems(arrayOf("车机热点", "Wi-Fi 直连"), if (selection.useWifiDirect) 1 else 0) { dialog, index ->
                        dialog.dismiss()
                        if (applySelection(selection.copy(useWifiDirect = index == 1), switchingMode = true))
                            startModeSwitch()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
        modeCard.addView(modeRow)
        detected = TextView(this).apply {
            textSize = 12f
            setTextColor(theme.secondary)
            setPadding(0, dp(8), 0, 0)
        }
        modeCard.addView(detected)
        content.addView(modeCard)

        hotspotCard = card()
        hotspotCard.addView(sectionTitle("车机热点"))
        autoHotspotRow = action { toggleAutomaticHotspot() }
        manualHotspotRow = action { editHotspot() }
        hotspotCard.addView(autoHotspotRow)
        hotspotCard.addView(manualHotspotRow)
        hotspotCard.addView(action { openSettings("android.settings.TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS) }
            .apply { text = "打开系统热点设置" })
        content.addView(hotspotCard)

        phoneAudio = PhoneAudioPanel(this, theme, ::card,
            selectPhone = { choosePhone() },
            toggleLaunch = ::toggleBluetoothLaunch,
            pair = { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) },
            selectSound = ::chooseSound,
            toggleMusic = { applySelection(selection.copy(useCarBluetooth = !selection.useCarBluetooth)) },
        )
        content.addView(phoneAudio.view)
        content.addView(action { confirmPairingReset() }.apply {
            text = "清除 CarPlay 配对记录…"
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(if (SettingsTheme.isDark(this@WirelessSettingsActivity)) 0xFFFFA69A.toInt() else 0xFFAC3934.toInt())
        })

        content.addView(TextView(this).apply {
            text = "切换可能断开原有无线网络，请先断开投屏。车机重启后，打开 CarMore 即可恢复所选方式。"
            textSize = 12f
            setTextColor(theme.secondary)
            setPadding(dp(6), dp(8), dp(6), dp(16))
        })

        enableSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked != selection.enabled) applySelection(selection.copy(enabled = checked))
        }
        renderSelection()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        renderSelection()
        if (!switching && pendingPermission == null && switchHint == null) probeHotspot()
    }

    override fun onPause() {
        foreground = false
        super.onPause()
    }

    override fun onDestroy() {
        probeId++
        probe?.cancel(true)
        probeExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        pendingPermission?.let { out.putBoolean("pending_radio", it) }
        super.onSaveInstanceState(out)
    }

    private fun startModeSwitch(askPermission: Boolean = true) {
        val id = ++switchId
        val direct = selection.useWifiDirect
        manualAction = false
        switching = true
        switchHint = if (direct) "正在打开车机 Wi-Fi…" else "正在打开车机热点…"
        probeId++
        probe?.cancel(true)
        renderSelection()
        WirelessModeSwitch.request(this, direct) { result ->
            runOnUiThread {
                if (isFinishing || isDestroyed || id != switchId || !selection.enabled || direct != selection.useWifiDirect)
                    return@runOnUiThread
                switching = false
                if (result == RadioResult.PERMISSION_REQUIRED && askPermission &&
                    !Settings.System.canWrite(this) && foreground) {
                    pendingPermission = direct
                    val grant = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", packageName, null))
                    switchHint = "请允许修改系统设置，返回后会继续切换。"
                    renderSelection()
                    if (runCatching { startActivityForResult(grant, REQUEST_MODE_PERMISSION) }.isSuccess) {
                        Toast.makeText(this, switchHint, Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    pendingPermission = null
                }
                switchHint = when {
                    result == RadioResult.CANCELLED -> "已取消本次网络切换。如正在使用 CarLife，请先切换手机，再试一次。"
                    result == RadioResult.READY && direct -> "车机 Wi-Fi 已开启，可以使用 Wi-Fi 直连。"
                    result == RadioResult.READY -> null
                    result == RadioResult.UNSUPPORTED && direct -> SetupIssue.DIRECT_UNAVAILABLE.hint
                    direct -> "未能打开 Wi-Fi。点这里进入系统设置，关闭热点后打开 Wi-Fi。"
                    else -> "未能打开热点。点这里进入系统设置，手动打开车机热点。"
                }
                manualAction = result != RadioResult.READY && result != RadioResult.CANCELLED &&
                    !(direct && result == RadioResult.UNSUPPORTED)
                renderSelection()
                if (result == RadioResult.READY && !direct) probeHotspot()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_MODE_PERMISSION) return
        val direct = pendingPermission ?: return
        pendingPermission = null
        if (selection.enabled && selection.useWifiDirect == direct) startModeSwitch(askPermission = false)
    }

    private fun applySelection(next: WirelessCarPlaySettings, switchingMode: Boolean = false): Boolean {
        try {
            next.save(this)
            selection = next
        } catch (_: IOException) {
            enableSwitch.isChecked = selection.enabled
            Toast.makeText(this, "无线 CarPlay 设置保存失败，请重试", Toast.LENGTH_SHORT).show()
            return false
        }
        if (!selection.enabled) {
            switchId++
            WirelessModeSwitch.cancel()
            switching = false
            pendingPermission = null
        }
        if (!switching) {
            switchHint = null
            manualAction = false
        }
        renderSelection()
        if (!switchingMode && !switching) probeHotspot()
        return true
    }

    private fun renderSelection() {
        modeRow.text = if (selection.useWifiDirect) {
            "Wi-Fi 直连（Wi-Fi Direct） · 点击切换"
        } else {
            "车机热点 · 点击切换"
        }
        modeRow.isEnabled = selection.enabled && !switching && pendingPermission == null
        modeRow.alpha = if (selection.enabled) 1f else 0.5f
        hotspotCard.visibility = if (selection.enabled && !selection.useWifiDirect) View.VISIBLE else View.GONE
        autoHotspotRow.text = when {
            !selection.autoHotspot -> "连接过程中自动补开热点 · 已关闭"
            !Settings.System.canWrite(this) -> "连接过程中自动补开热点 · 等待授权"
            else -> "连接过程中自动补开热点 · 已开启"
        }
        manualHotspotRow.text = if (selection.manualHotspot == null) "手动热点配置…"
            else "手动热点配置 · 已设置"
        val selected = selection.preferredPhone?.let { PairedPhones.read(this).selectedLabel(it) }
        phoneAudio.render(selection, selected ?: "自动选择")
        detected.setOnClickListener(null)
        detected.isClickable = false
        if (manualAction) detected.setOnClickListener {
            switchHint = null
            manualAction = false
            openSettings(if (selection.useWifiDirect) Settings.ACTION_WIFI_SETTINGS else "android.settings.TETHER_SETTINGS",
                Settings.ACTION_WIRELESS_SETTINGS)
        }
        detected.text = switchHint ?: when {
            !selection.enabled -> "开启后可选择连接方式。"
            selection.useWifiDirect -> "进入应用时会检查车机 Wi-Fi，需要时关闭热点并打开 Wi-Fi。"
            else -> "正在检查车机热点…"
        }
    }

    private fun probeHotspot() {
        val id = ++probeId
        probe?.cancel(true)
        if (!selection.enabled || selection.useWifiDirect) return
        detected.text = "正在检查车机热点…"
        val configured = selection.manualHotspot
        val automatic = selection.autoHotspot
        probe = probeExecutor.submit {
            val app = applicationContext
            val hotspotEnabled = runCatching { CarHotspotStatus.isEnabled(app) }.getOrNull()
            val credentials = if (hotspotEnabled == false) null else runCatching {
                CarHotspotConfigRead.read(app, mayAsk = false, log = {}).credentials?.takeIf(CarHotspotConfigRead::usable)
            }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed || id != probeId) return@runOnUiThread
                val prefix = if (hotspotEnabled == true) "车机热点已开启。" else ""
                detected.text = prefix + when {
                    hotspotEnabled == false && automatic -> "热点未开启。进入首页或无线投屏时会尝试打开，连接中关闭也会尝试恢复。"
                    hotspotEnabled == false -> "热点未开启。进入首页或无线投屏时会尝试打开，也可以点上方重新选择。"
                    CarHotspotConfigRead.mismatch(configured, credentials) -> "热点名称或密码与系统设置不符，请修改手动配置。"
                    configured != null && credentials == null -> "使用手填配置。车机不允许核对密码，请确认与系统热点一致。"
                    configured != null -> "连接时使用手动热点配置。"
                    credentials != null -> "已读取车机热点：${credentials.ssid}"
                    else -> "无法读取热点配置。请手动填写车机热点信息，或改用 Wi-Fi 直连。"
                }
            }
        }
    }

    private fun toggleAutomaticHotspot() {
        if (selection.autoHotspot && Settings.System.canWrite(this)) {
            applySelection(selection.copy(autoHotspot = false))
            return
        }
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("连接过程中自动补开热点")
            .setMessage("如果连接或自动重试时热点被关掉，再尝试打开。进首页和首次进入无线投屏都会按所选方式准备网络，不受此项影响。")
            .setPositiveButton(if (Settings.System.canWrite(this)) "启用" else "启用并授权") { _, _ ->
                if (applySelection(selection.copy(autoHotspot = true)) && !Settings.System.canWrite(this)) {
                    openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri = true)
                }
            }
            .setNeutralButton("关闭自动补开") { _, _ -> applySelection(selection.copy(autoHotspot = false)) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun editHotspot() {
        val existing = selection.manualHotspot
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val ssid = EditText(this).apply {
            hint = "车机热点名称（SSID）"
            isSingleLine = true
            setText(existing?.ssid)
        }
        val passphrase = EditText(this).apply {
            hint = "车机热点密码"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            setText(existing?.passphrase)
            isSaveEnabled = false
        }
        val security = Spinner(this).apply {
            adapter = ArrayAdapter(this@WirelessSettingsActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("开放热点", "WPA2", "WPA2/WPA3", "WPA3"))
            setSelection((existing?.security ?: ManualHotspotSecurity.WPA2).ordinal)
        }
        fields.addView(ssid)
        fields.addView(passphrase)
        fields.addView(security)
        val dialog = AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("手动热点配置")
            .setView(ScrollView(this).apply { addView(fields) })
            .setPositiveButton("使用手动配置", null)
            .setNeutralButton("恢复自动读取") { _, _ -> applySelection(selection.copy(manualHotspot = null)) }
            .setNegativeButton("取消", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = ssid.text.toString()
            val selected = ManualHotspotSecurity.entries[security.selectedItemPosition]
            val password = if (selected == ManualHotspotSecurity.OPEN) "" else passphrase.text.toString()
            when (ManualHotspotValidation.error(name, password)) {
                ManualHotspotValidation.Error.EMPTY_NAME -> ssid.error = "请输入热点名称"
                ManualHotspotValidation.Error.LONG_NAME -> ssid.error = "热点名称最多 32 个 UTF-8 字节"
                ManualHotspotValidation.Error.INVALID_CHARACTER -> ssid.error = "热点名称或密码含有无效字符"
                ManualHotspotValidation.Error.PASSWORD_LENGTH -> passphrase.error = "密码需要 8–63 个字符"
                null -> {
                    if (selected != ManualHotspotSecurity.OPEN && password.isEmpty()) {
                        passphrase.error = "加密热点需要密码"
                    } else if (applySelection(selection.copy(manualHotspot = CarHotspotSavedCredentials(name, password, selected)))) {
                        dialog.dismiss()
                    }
                }
            }
        }
    }

    private fun toggleBluetoothLaunch() {
        if (!selection.enabled) return
        if (selection.launchOnBluetooth) {
            applySelection(selection.copy(launchOnBluetooth = false))
            return
        }
        val phone = selection.preferredPhone
        if (phone == null || PairedPhones.read(this).checkedIndex(phone, includeAuto = false) < 0)
            choosePhone(forAutoLaunch = true)
        else confirmBluetoothLaunch(phone)
    }

    private fun chooseSound() {
        val modes = WirelessSound.entries
        val dialog = AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
        val choices = SoundChoiceAdapter(theme, selection.useCarBluetooth)
        dialog.setTitle("声音输出 · 下次连接生效")
            .setSingleChoiceItems(choices, selection.sound.ordinal) { shown, index ->
                if (modes[index] == selection.sound || applySelection(selection.copy(sound = modes[index])))
                    shown.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmBluetoothLaunch(phone: String) {
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("蓝牙连上后自动进入 CarPlay")
            .setMessage("开启后，请回到 CarMore 首页，让这台 iPhone 断开蓝牙再连一次。仅在首页、无线开启且没插 iPhone 时生效。")
            .setNegativeButton("取消", null)
            .setPositiveButton("开启") { _, _ ->
                applySelection(selection.copy(preferredPhone = phone, launchOnBluetooth = true))
            }.show()
    }

    private fun choosePhone(forAutoLaunch: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                if (forAutoLaunch) REQUEST_AUTO_PHONE else REQUEST_BLUETOOTH)
            return
        }
        val paired = PairedPhones.read(this)
        val devices = paired.phones
        val wasAuto = selection.launchOnBluetooth
        val options = if (forAutoLaunch) emptyList() else listOf("自动选择")
        val items = (options + devices.map { it.first }).toTypedArray()
        val checked = paired.checkedIndex(selection.preferredPhone, includeAuto = !forAutoLaunch)
        val builder = AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle(when {
                devices.isEmpty() -> paired.emptyHint
                forAutoLaunch -> "选择要自动连接的 iPhone"
                else -> "首选 iPhone"
            })
            .setNeutralButton("系统蓝牙配对") { _, _ -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
            .setNegativeButton("取消", null)
        if (items.isNotEmpty()) {
            builder.setSingleChoiceItems(items, checked) { dialog, index ->
                val phone = devices.getOrNull(index - options.size)?.second
                if (forAutoLaunch && phone != null) {
                    dialog.dismiss()
                    confirmBluetoothLaunch(phone)
                } else if (applySelection(selection.copy(preferredPhone = phone,
                        launchOnBluetooth = phone != null && selection.launchOnBluetooth))) {
                    dialog.dismiss()
                    if (phone == null && wasAuto) Toast.makeText(this, "已关闭指定手机的自动连接", Toast.LENGTH_SHORT).show()
                }
            }
        }
        builder.show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_BLUETOOTH && requestCode != REQUEST_AUTO_PHONE) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) choosePhone(requestCode == REQUEST_AUTO_PHONE)
        else Toast.makeText(this, "请在应用权限中允许访问附近设备，再选择 iPhone。", Toast.LENGTH_LONG).show()
    }

    private fun confirmPairingReset() {
        AlertDialog.Builder(this, SettingsTheme.dialogTheme(this))
            .setTitle("清除 CarPlay 配对记录？")
            .setMessage("下次彻底断开并重连时清除本应用的 CarPlay 配对记录，需重新允许 CarPlay。系统蓝牙配对可在车机系统中管理。")
            .setPositiveButton("确认清除") { _, _ ->
                val queued = runCatching { EnginePersistence.requestPairingReset(this) }.isSuccess
                Toast.makeText(this, if (queued) "已安排在下次重连前清除" else "无法安排清除，请重试", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun openSettings(action: String, fallback: String? = null, packageUri: Boolean = false) {
        val intent = Intent(action).apply {
            if (packageUri) data = Uri.fromParts("package", packageName, null)
        }
        if (runCatching { startActivity(intent) }.isSuccess) return
        if (fallback != null && runCatching { startActivity(Intent(fallback)) }.isSuccess) return
        Toast.makeText(this, "请从车机系统设置打开相应页面。", Toast.LENGTH_SHORT).show()
    }

    private fun action(click: () -> Unit) = TextView(this).apply {
        textSize = 16f
        setTextColor(theme.accent)
        minimumHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL
        setOnClickListener { click() }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(theme.surface)
            setStroke(dp(1), theme.outline)
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        params.bottomMargin = dp(12)
        layoutParams = params
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 17f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(theme.text)
    }

    private fun labelRow(title: String, control: View): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(theme.text)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(control)
        return row
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun palette(): Palette {
        return if (SettingsTheme.isDark(this)) {
            Palette(0xFF12151A.toInt(), 0xFF1B2029.toInt(), 0xFF5B8FD6.toInt(), 0xFFE9EEF5.toInt(), 0xFF9AA8BA.toInt(), 0xFF3A4452.toInt())
        } else {
            Palette(0xFFE9EEF6.toInt(), 0xFFF8FAFD.toInt(), 0xFF245A9C.toInt(), 0xFF1C1C1E.toInt(), 0xFF5A6474.toInt(), 0xFFA7B5C7.toInt())
        }
    }

    private companion object {
        const val REQUEST_BLUETOOTH = 81
        const val REQUEST_AUTO_PHONE = 82
        const val REQUEST_MODE_PERMISSION = 83
    }

    internal data class Palette(val background: Int, val surface: Int, val accent: Int, val text: Int, val secondary: Int, val outline: Int)
}
