package com.carmore.app

import com.shilapi.xcertplay.airplay.ConnectionStep
import com.shilapi.xcertplay.orchestration.CarPlayStatus

/** A USB error after a grant may be recoverable without a physical attach. Never retry consent. */
internal object WiredRecovery {
    const val RESCAN_MS = 11_000L
    const val STABLE_MS = 15_000L
    const val MANUAL_RETRY_MS = 20_000L
    private const val SETTLE_MS = 1_500L

    fun settleMillis(closedAt: Long, now: Long): Long =
        if (closedAt <= 0L || now < closedAt) 0 else (SETTLE_MS - (now - closedAt)).coerceAtLeast(0)

    fun noUsbData(failure: CarPlayStatus.Failed) =
        failure.message == "The iPhone did not open CarPlay over USB in time"

    fun retryable(failure: CarPlayStatus.Failed, usb: ConnectionStep?, phase: String): Boolean {
        if (noUsbData(failure)) return false
        if (usb != ConnectionStep.USB_GRANTED && usb != ConnectionStep.USB_REENUMERATING) return false
        if (failure.failureKind == "permission" || failure.message.contains("permission", true) ||
            failure.message.contains("denied", true) || failure.message.contains("trust", true) ||
            failure.message.contains("locked", true)) return false
        if (phase !in setOf("usb_configuration", "usb_reenumeration", "usb_open_data",
                "connecting_control", "attaching_network", "control_ready", "control_ended")) return false
        return failure.failureKind in setOf("io", "timeout", "service_unavailable", "transport")
    }
}
