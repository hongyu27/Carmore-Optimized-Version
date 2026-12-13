package com.carmore.app

/** Only emit fixed event names, booleans, numbers and durations. No media metadata or raw errors. */
internal class PlaybackDiagnostics(private val log: (String) -> Unit) {
    /** Installed only for wireless playback. The observer can post a hint, never a playback command. */
    @Volatile var onRepeatedShortPause: (() -> Unit)? = null
    var isolation: IsolatedMusicCheck? = null
    private var phoneStart: Long? = null
    private var streamStart: Long? = null

    private var streamDuringPlay = false
    private var previousShortPause: Long? = null
    private var reportedShortPauses = false

    @Synchronized
    fun changed(phone: Boolean, playing: Boolean, now: Long, sessionEnded: Boolean = false) {
        if (sessionEnded) isolation?.reset() else if (phone) isolation?.phone(playing)
        val start = if (phone) phoneStart else streamStart
        if (playing && start != null) return // repeated metadata must not restart the timer
        if (phone && playing) streamDuringPlay = streamStart != null
        if (!phone && playing && phoneStart != null) streamDuringPlay = true
        val value = now.takeIf { playing }
        if (phone) phoneStart = value else streamStart = value
        val duration = if (playing || start == null) "" else " duration_ms=${(now - start).coerceAtLeast(0)}"
        val overlap = if (phone && !playing && start != null)
            " carplay_stream_seen=$streamDuringPlay" else ""
        val cause = if (sessionEnded) " reason=session_closed" else ""
        log("music source=${if (phone) "iphone" else "stream"} playing=$playing$duration$overlap$cause")

        if (sessionEnded) {
            phoneStart = null
            streamStart = null
            streamDuringPlay = false
            previousShortPause = null
            reportedShortPauses = false
            return
        }
        val notify = onRepeatedShortPause ?: return
        if (reportedShortPauses) return
        if (!phone) {
            if (playing) previousShortPause = null
            return
        }
        if (playing || start == null) return
        if (streamDuringPlay || now - start !in SHORT_PLAY_MS) {
            previousShortPause = null
            return
        }
        val previous = previousShortPause
        previousShortPause = now
        if (previous == null || now - previous !in 1L until PAUSE_WINDOW_MS) return
        reportedShortPauses = true
        log("music repeated_short_pause count=2 carplay_stream_seen=false")
        notify()
    }

    fun audio(line: String) {
        isolation?.audio(line)
        val event = when {
            line.startsWith("Audio: focus requested channel=") -> {
                val match = focus.find(line) ?: return
                "focus channel=${match.groupValues[1]} granted=${match.groupValues[2]}"
            }
            line.startsWith("Audio: focus change=") ->
                "focus change=${change.find(line)?.groupValues?.get(1) ?: return}"
            line.startsWith("Audio: track unavailable ") -> "track_unavailable"
            line.startsWith("Audio: renderer failed ") -> "renderer_failed"
            line.startsWith("Audio: ready audioType=media ") -> "media_ready"
            line.startsWith("Audio: rebuffer paused audioType=media ") -> "rebuffer"
            line.startsWith("Audio: rebuffer recovered audioType=media ") -> "recovered"
            else -> return
        }
        log("audio $event")
    }

    /** Observe existing microphone reports only. A sent packet does not prove receipt at the phone. */
    fun microphone(line: String) {
        if (!line.startsWith("Microphone: ")) return
        val match = micHeader.find(line) ?: return
        val (stage, kind) = match.destructured
        fun field(name: String) = line.substringAfter(" $name=", "").substringBefore(' ')
        val route = when (field("routedDeviceType").toIntOrNull()) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> "builtin"
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "sco"
            null -> "unknown"
            else -> "other"
        }
        val event = when (stage) {
            "start" -> "start route=$route"
            "recording restarted" -> "restart route=$route"
            "failure" -> "failure stage=${field("stage").takeIf { it in micFailureStages } ?: "unknown"}"
            "stats" -> {
                val captured = field("captureBytes").toLongOrNull() ?: return
                val sent = field("udpSent").toLongOrNull() ?: return
                val readErrors = field("readErrors").toLongOrNull() ?: return
                val sendErrors = field("sendErrors").toLongOrNull() ?: return
                val peak = field("peakDbfs")
                if (peak != "silent" && peak.toIntOrNull() == null) return
                val ended = field("ended").toBooleanStrictOrNull() ?: return
                "stats route=$route captured=${captured > 0} signal=${peak != "silent"} sent=${sent > 0} " +
                    "errors=${readErrors > 0 || sendErrors > 0} ended=$ended"
            }
            else -> return
        }
        log("mic kind=$kind event=$event")
    }

    fun video(line: String) {
        if (line.startsWith("output format requested=")) {
            val match = size.find(line) ?: return
            log("video coded=${match.groupValues[1]} crop=${match.groupValues[2]}")
        } else if (line.startsWith("decoder configuration failed ") || line.startsWith("decoder failed ")) {
            log("video decoder_error")
        }
    }

    private companion object {
        val SHORT_PLAY_MS = 800L..2_000L
        const val PAUSE_WINDOW_MS = 45_000L
        val micHeader = Regex("^Microphone: (start|stats|failure|recording restarted) type=(telephony|speechrecognition|other) ")
        val micFailureStages = setOf("MIN_BUFFER", "ENCODER", "RECORDER_CREATION", "RECORDER_INITIALIZATION",
            "SOCKET_CREATION", "RECORDING", "READ", "CAPTURE", "START")
        val focus = Regex("""channel=(MEDIA|PHONE|ASSISTANT) gain=-?\d+ granted=(-?\d+|null) """)
        val change = Regex("""change=(-?\d+) """)
        val size = Regex("""coded=(\d{1,5}x\d{1,5}) crop=([\d,]{1,23}|null,null,null,null) """)
    }
}
