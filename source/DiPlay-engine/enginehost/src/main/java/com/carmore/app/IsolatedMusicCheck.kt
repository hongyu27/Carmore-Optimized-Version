package com.carmore.app

/**
 * Diagnostic only. The iPhone's play state doesn't identify its speaker. A running Android
 * playback head doesn't prove the physical speakers are audible either.
 */
internal class IsolatedMusicCheck(
    private val afterTwoWindows: ((Boolean) -> Unit) -> Unit,
    private val log: (String) -> Unit,
) {
    @Volatile var onHint: (() -> Boolean)? = null
    private var play: Any? = null
    private var notified = false
    private var evidence = Evidence.UNCONFIRMED
    private enum class Evidence { UNCONFIRMED, UNKNOWN_STREAM, RECEIVED, ADVANCING }

    @Synchronized fun reset() {
        play = null
        notified = false
        evidence = Evidence.UNCONFIRMED
    }

    @Synchronized fun phone(playing: Boolean) {
        if (playing == (play != null)) return
        evidence = Evidence.UNCONFIRMED
        play = if (playing) Any() else null
        val current = play ?: return
        afterTwoWindows { disconnected -> evaluate(current, disconnected) }
    }

    @Synchronized fun audio(line: String) {
        if (play == null || !line.startsWith("audio stats audioType=") || " ended=false" !in line) return
        val kind = line.substringAfter("audioType=").substringBefore(' ')
        if (kind != "media" && kind != "default") return
        fun field(name: String) = line.substringAfter(" $name=", "").substringBefore(' ').toLongOrNull() ?: -1L
        val written = field("writtenFrames") > 0
        val packets = field("rx") > 0
        val delta = field("playbackAdvanceFrames")
        val moving = field("playState") == 3L &&
            (delta > 0 || (delta == -1L && field("playbackHeadFrames") > 0))
        val sample = when {
            !packets && !written -> Evidence.UNCONFIRMED
            kind != "media" -> Evidence.UNKNOWN_STREAM
            written && moving -> Evidence.ADVANCING
            else -> Evidence.RECEIVED
        }
        if (sample > evidence) evidence = sample
        log("music local_stats kind=$kind packets=$packets written=$written advancing=$moving")
    }

    @Synchronized private fun evaluate(current: Any, disconnected: Boolean) {
        if (play !== current) return
        log("music route_check output=${evidence.name.lowercase()} media_disconnect_confirmed=$disconnected")
        if (disconnected && evidence == Evidence.UNCONFIRMED && !notified) {
            notified = onHint?.invoke() == true
        }
    }
}
