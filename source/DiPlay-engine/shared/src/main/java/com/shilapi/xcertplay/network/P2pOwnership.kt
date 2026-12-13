package com.shilapi.xcertplay.network

import android.net.wifi.p2p.WifiP2pManager
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Reinstall-stable namespace; never treats a generic DIRECT-* name as ours. */
internal object P2pOwnership {
    fun prefix(packageName: String, scopedId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$packageName:$scopedId".toByteArray(Charsets.UTF_8))
        return "DIRECT-dp" + digest.take(6).joinToString("") { "%02x".format(it.toInt() and 255) } + "-"
    }

    fun canReclaim(isOwner: Boolean, ssid: String?, recorded: String?, prefix: String): Boolean =
        isOwner && !ssid.isNullOrBlank() &&
            (ssid == recorded || (ssid.startsWith(prefix) &&
                ssid.removePrefix(prefix).matches(Regex("[A-Za-z0-9]{4}"))))

    fun matches(isOwner: Boolean, ssid: String?, expected: String?): Boolean =
        isOwner && !expected.isNullOrBlank() && ssid == expected

    /**
     * One deadline covers both identity checks and both removal requests. Callbacks only
     * deliver a result, so a late or duplicate callback cannot start work on an old channel.
     * A null removal result means success. An unanswered request may still succeed.
     */
    fun removeMatching(
        expectedName: String?,
        allowRetry: Boolean,
        timeoutMillis: Long,
        query: (reply: (owner: Boolean, ssid: String?) -> Unit) -> Unit,
        remove: (reply: (failure: Int?) -> Unit) -> Unit,
        cancelled: () -> Boolean = { false },
        diagnostic: (String) -> Unit = {},
    ) {
        if (expectedName.isNullOrBlank()) return
        val started = System.nanoTime()
        val budget = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        fun remaining() = budget - (System.nanoTime() - started)
        fun stopped() = Thread.currentThread().isInterrupted || cancelled() || remaining() <= 0
        try {
            repeat(2) { index ->
                if (stopped()) return
                val ours = CompletableFuture<Boolean>()
                query { owner, name -> ours.complete(matches(owner, name, expectedName)) }
                if (!ours.get(remaining(), TimeUnit.NANOSECONDS)) {
                    diagnostic("Wi-Fi P2P cleanup skipped=another_app_owns_group")
                    return
                }
                if (stopped()) return
                val result = CompletableFuture<Int?>()
                remove { result.complete(it) }
                val reason = result.get(remaining(), TimeUnit.NANOSECONDS) ?: return
                diagnostic("Wi-Fi P2P remove rejected code=$reason")
                if (!allowRetry || index != 0 || stopped() ||
                    (reason != WifiP2pManager.BUSY && reason != WifiP2pManager.ERROR)) return
                // Let the radio settle, then ask again who owns the group before any retry.
                if (remaining() <= TimeUnit.MILLISECONDS.toNanos(100)) return
                Thread.sleep(100)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: TimeoutException) {
            diagnostic("Wi-Fi P2P cleanup stopped=timeout")
        } catch (failure: RuntimeException) {
            diagnostic("Wi-Fi P2P cleanup failed failureClass=${failure.javaClass.simpleName}")
        }
    }
}

class P2pResetRequiredException : IOException("An existing Wi-Fi Direct connection needs a reset")
