package com.shilapi.xcertplay.orchestration

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Only the selected phone's A2DP sink is writable. Never change pairing, HFP, SCO or the radio. */
internal object WirelessBluetoothMedia {
    private const val A2DP_SINK = 11
    private const val HEADSET_CLIENT = 16 // read-only, car-wide indication, not proof of a working microphone
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "carmore-bluetooth-media").apply { isDaemon = true }
    }
    private var active: Lease? = null
    private class Restore(val lease: Lease)
    private val pending = mutableMapOf<BluetoothDevice, Restore>()

    fun acquire(
        owner: Any,
        context: Context,
        phone: BluetoothDevice,
        isCurrent: () -> Boolean,
        log: (String) -> Unit,
    ) {
        worker.execute {
            if (!isCurrent() || active?.owner === owner) return@execute
            val adapter = runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()
                ?: return@execute log("adapter_unavailable")
            if (!bonded(phone)) return@execute log("not_bonded")
            active?.let(::finish)
            // Carry the original restore obligation across a rapid reconnect of the same phone.
            // A fresh ticket for every release prevents an expired timer stealing a later one.
            val previous = pending.remove(phone)?.lease
            if (previous?.proxy != null) {
                previous.owner = owner
                previous.log = log
                active = previous
                log("inherited")
                observe(previous)
                return@execute
            }
            val lease = Lease(owner, phone, adapter, log)
            active = lease
            val requested = runCatching {
                adapter.getProfileProxy(context.applicationContext, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        worker.execute bound@{
                            if (active !== lease || !isCurrent() || profile != A2DP_SINK) {
                                runCatching { adapter.closeProfileProxy(profile, proxy) }
                                if (active === lease) finish(lease)
                                return@bound
                            }
                            lease.proxy = proxy
                            val state = observe(lease)
                            if (state == null || !bonded(phone)) {
                                finish(lease)
                                return@bound
                            }
                            if (state != BluetoothProfile.STATE_CONNECTED) return@bound
                            lease.changed = runCatching {
                                // Require both operations before touching the current link.
                                lease.connect = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                                val disconnect = proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java)
                                isCurrent() && disconnect.invoke(proxy, phone) == true
                            }.getOrDefault(false)
                            log(if (lease.changed) "requested" else "unavailable")
                            if (lease.changed) {
                                for (delay in listOf(450L, 2400L)) worker.schedule({
                                    if (active === lease && lease.owner === owner && isCurrent()) observe(lease)
                                }, delay, TimeUnit.MILLISECONDS)
                            }
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        worker.execute {
                            lease.proxy = null
                            if (active === lease) {
                                active = null
                                lease.log("service_lost")
                            }
                        }
                    }
                }, A2DP_SINK)
            }.getOrDefault(false)
            if (!requested) {
                log("profile_unavailable")
                finish(lease)
            } else {
                worker.schedule({
                    if (active === lease && lease.proxy == null) {
                        log("profile_timeout")
                        finish(lease)
                    }
                }, 5, TimeUnit.SECONDS)
            }
        }
    }

    private fun bonded(phone: BluetoothDevice) =
        runCatching { phone.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)

    private fun stateName(state: Int?) = when (state) {
        BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
        BluetoothProfile.STATE_CONNECTED -> "connected"
        BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
        BluetoothProfile.STATE_CONNECTING -> "connecting"
        else -> "unknown"
    }

    private fun observe(lease: Lease): Int? {
        val state = runCatching { lease.proxy?.getConnectionState(lease.phone) }.getOrNull()
        val calls = runCatching { lease.adapter.getProfileConnectionState(HEADSET_CLIENT) }.getOrNull()
        lease.log("check phone_media=${stateName(state)} car_hfp=${stateName(calls)}")
        return state
    }

    fun sample(owner: Any, after: ((Boolean) -> Unit)? = null) {
        worker.execute {
            val current = active?.takeIf { it.owner === owner && it.proxy != null }
            val observed = current?.let(::observe)
            after?.invoke(observed == BluetoothProfile.STATE_DISCONNECTED)
        }
    }

    fun release(owner: Any) {
        worker.execute { active?.takeIf { it.owner === owner }?.let(::finish) }
    }

    private fun finish(lease: Lease) {
        if (active === lease) active = null
        if (!lease.changed || lease.proxy == null) return close(lease)
        val ticket = Restore(lease)
        pending[lease.phone] = ticket
        scheduleRestore(ticket, retries = 2)
    }

    private fun scheduleRestore(ticket: Restore, retries: Int) {
        worker.schedule({
            val lease = ticket.lease
            if (pending[lease.phone] !== ticket) return@schedule
            val state = observe(lease)
            // A slow head unit may still be releasing A2DP when the user exits immediately.
            // Recheck only, never repeat disconnect or fight a concurrent reconnection.
            if (state == BluetoothProfile.STATE_DISCONNECTING && retries > 0 && bonded(lease.phone)) {
                scheduleRestore(ticket, retries - 1)
                return@schedule
            }
            pending.remove(lease.phone)
            val proxy = lease.proxy ?: return@schedule
            if (state == BluetoothProfile.STATE_DISCONNECTING) lease.log("restore_timeout")
            val restoring = if (state == BluetoothProfile.STATE_DISCONNECTED && bonded(lease.phone)) {
                runCatching { lease.connect?.invoke(proxy, lease.phone) == true }.getOrDefault(false)
                    .also { lease.log(if (it) "restore_requested" else "restore_unavailable") }
            } else false
            if (restoring) {
                worker.schedule({
                    if (active?.phone != lease.phone) observe(lease)
                    close(lease)
                }, 1200L, TimeUnit.MILLISECONDS)
            } else close(lease)
        }, 1200L, TimeUnit.MILLISECONDS)
    }

    private fun close(lease: Lease) {
        val proxy = lease.proxy ?: return
        lease.proxy = null
        runCatching { lease.adapter.closeProfileProxy(A2DP_SINK, proxy) }
    }

    private class Lease(
        var owner: Any,
        val phone: BluetoothDevice,
        val adapter: BluetoothAdapter,
        var log: (String) -> Unit,
    ) {
        var proxy: BluetoothProfile? = null
        var connect: java.lang.reflect.Method? = null
        var changed = false
    }
}
