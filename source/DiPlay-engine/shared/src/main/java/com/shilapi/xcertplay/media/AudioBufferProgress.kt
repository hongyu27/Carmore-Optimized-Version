package com.shilapi.xcertplay.media

/** Tracks the unsigned AudioTrack head across wrap without flushing already queued sound. */
internal class AudioBufferProgress(private val frameBytes: Int) {
    private var writtenBytes = 0L
    private var playedFrames = 0L
    private var lastHead = 0L

    fun written(bytes: Int) { writtenBytes += bytes }

    fun queuedBytes(rawHead: Int): Long {
        val head = rawHead.toLong() and 0xffff_ffffL
        val advance = (head - lastHead) and 0xffff_ffffL
        // A transient zero or stale reading must not consume an entire 32-bit wrap.
        // Accept a real wrap only when we have actually written that much PCM.
        val pending = writtenBytes - playedFrames * frameBytes
        if (advance * frameBytes > pending) return pending
        playedFrames += advance
        lastHead = head
        return pending - advance * frameBytes
    }

    fun shouldRebuffer(isMedia: Boolean, playing: Boolean, underrunSinceStart: Boolean,
        compressedQueueEmpty: Boolean, rawHead: Int, floorBytes: Long): Boolean =
        isMedia && playing && underrunSinceStart && compressedQueueEmpty &&
            queuedBytes(rawHead) <= floorBytes
}
