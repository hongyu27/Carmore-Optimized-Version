package com.shilapi.xcertplay.media

import java.util.concurrent.atomic.AtomicInteger

/**
 * Direct music arrives in bursts roughly 400 ms apart, with gaps up to 825 ms on B9560.
 * Start on a second burst, then use the longer reserve only after a measured underrun.
 * Neither threshold is additive across restarts. The renderer still drains short tails.
 */
internal class DirectMusicRefill private constructor(
    val firstBytes: Int,
    val targetBytes: Int,
    private val waitLimitNs: Long,
) {
    private var waitStartedNs = Long.MIN_VALUE

    fun ready(bufferedBytes: Int, nowNs: Long): Boolean {
        if (bufferedBytes >= targetBytes) return true
        if (waitStartedNs == Long.MIN_VALUE) waitStartedNs = nowNs
        return nowNs - waitStartedNs >= waitLimitNs
    }

    fun reset() { waitStartedNs = Long.MIN_VALUE }

    companion object {
        private const val FIRST_MS = 500
        const val RECOVERY_MS = 900
        private const val MARGIN_MS = 100

        // 100 can also carry prompts and calls. 103 has its own timed feed.
        fun accepts(audioType: String, payloadType: Int) =
            audioType == "media" && (payloadType == 100 || payloadType == 102)

        fun create(
            audioType: String, payloadType: Int, startBytes: Int, capacityBytes: Int,
            bytesPerSecond: Int, chunkBytes: Int,
        ): DirectMusicRefill? {
            if (!accepts(audioType, payloadType)) return null
            if (startBytes <= 0 || chunkBytes <= 0 || capacityBytes <= chunkBytes || bytesPerSecond <= 0)
                return null
            fun bytes(ms: Int) = bytesPerSecond.toLong() * ms / 1000
            // Leave one blocking write free. When a ROM caps the track, use only the
            // available reserve and keep the old 300/400 ms pair on 500 ms tracks.
            val margin = bytes(MARGIN_MS)
            val safe = capacityBytes - chunkBytes
            val reserve = minOf(bytes(RECOVERY_MS), capacityBytes - margin)
            val target = minOf(safe.toLong(), maxOf(startBytes + margin, reserve))
            if (target <= startBytes) return null
            val first = maxOf(startBytes.toLong(), minOf(bytes(FIRST_MS), target - margin))
            val waitMs = if (target > startBytes + margin) FIRST_MS else MARGIN_MS
            return DirectMusicRefill(first.toInt(), target.toInt(), waitMs * 1_000_000L)
        }
    }
}

/** RTP continuity at renderer ingress. A skipped sequence can still arrive late. */
internal class DirectMusicWindow {
    private var expected = -1
    private val skipped = AtomicInteger()
    private val late = AtomicInteger()
    private var minimumBytes = Long.MAX_VALUE

    // Single RTP producer, before the decode queue. No retained headers or per-packet logging.
    fun packet(rtp: ByteArray) {
        if (rtp.size < 12) return
        val sequence = ((rtp[2].toInt() and 255) shl 8) or (rtp[3].toInt() and 255)
        val delta = if (expected < 0) 0 else (sequence - expected) and 0xffff
        if (delta >= 0x8000) {
            late.incrementAndGet()
            return
        }
        if (delta > 0) skipped.addAndGet(delta)
        expected = (sequence + 1) and 0xffff
    }

    // The audio worker owns the minimum and samples it only during playback.
    fun sample(bytes: Long) { minimumBytes = minOf(minimumBytes, bytes) }

    fun report(type: Int, rate: Int, capacityBytes: Int, targetBytes: Int, bytesPerSecond: Int, ended: Boolean): String {
        fun millis(bytes: Long) = if (bytes == Long.MAX_VALUE || bytesPerSecond <= 0) -1L else bytes * 1000 / bytesPerSecond
        val minMs = millis(minimumBytes)
        minimumBytes = Long.MAX_VALUE
        return "Audio: direct music type=$type rate=$rate capacityMs=${millis(capacityBytes.toLong())} " +
            "targetMs=${millis(targetBytes.toLong())} minMs=$minMs seqSkip=${skipped.getAndSet(0)} " +
            "late=${late.getAndSet(0)} ended=$ended"
    }
}
