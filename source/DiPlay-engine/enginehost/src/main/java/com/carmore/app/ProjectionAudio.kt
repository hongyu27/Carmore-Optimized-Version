package com.carmore.app

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.shilapi.xcertplay.airplay.AirPlaySession
import com.shilapi.xcertplay.airplay.AudioStreamId
import com.shilapi.xcertplay.airplay.CarPlayAudioSignal
import com.shilapi.xcertplay.airplay.CarPlayMediaButton
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import com.shilapi.xcertplay.orchestration.CarPlayController

/** One instance per live projection. All decisions run on the main looper, never on an audio writer. */
internal class ProjectionAudio(
    reduction: Int,
    private val clock: () -> Long,
    private val mix: (Float, Boolean, Long) -> Unit,
    private val send: (Key) -> Unit,
    private val event: (String) -> Unit,
    private val muteShared: (Boolean) -> Unit = {},
) {
    private val duckedGain = (100 - reduction.coerceIn(0, 100)) / 100f
    private val songs = mutableSetOf<AudioStreamId>()
    private val voices = mutableMapOf<AudioStreamId, Long>()
    private var playing = CarPlayNowPlaying()
    private var call = false
    private var callMode = false
    private var reconcileAt = 0L
    private var speechUntil = 0L
    private var promptUntil = 0L
    private var promptTail = 0L
    private var voiceTail = 0L
    private var sharedStart: Long? = null
    private var sharedLast = 0L
    private var sharedPrompt = false
    private var sharedVoice = false
    private var sharedMuted = false
    private var priority = false
    private var messageOnMedia = false
    private var messengerUntil = 0L
    private var blocked = false
    private var ducked = false
    private var pauseAt = 0L
    private var resumeAt = 0L
    private var candidate: CarPlayNowPlaying? = null
    private var confirmed = false
    private var sent = false
    private var command: Key? = null
    private var closed = false

    /** Only distinct keys. Never toggle a player whose state may have changed while queued. */
    internal class Key(val button: Int, private val song: CarPlayNowPlaying, val until: Long) {
        private var cancelled = false
        @Volatile var dispatched = false
            private set
        @Synchronized fun begin(current: CarPlayNowPlaying, explicitlyPaused: Boolean, now: Long): Boolean {
            if (cancelled || dispatched || now > until || !song.sameRecording(current)) return false
            if (button == CarPlayMediaButton.PAUSE && !current.playing) return false
            if (button == CarPlayMediaButton.PLAY && (current.playing || !explicitlyPaused)) return false
            dispatched = true
            return true
        }
        @Synchronized fun cancel() { cancelled = true }
    }

    fun signal(signal: CarPlayAudioSignal, active: Boolean) {
        if (closed) return
        val now = clock()
        when (signal) {
            CarPlayAudioSignal.CALL, CarPlayAudioSignal.CALL_MODE -> {
                val fromPhone = signal == CarPlayAudioSignal.CALL
                val wasActive = if (fromPhone) call else callMode
                if (fromPhone) call = active else callMode = active
                // Only an explicit falling edge of a previously active source can release its
                // stale counterpart. Never time out an ongoing call on elapsed time alone.
                if (active) reconcileAt = 0
                else if (wasActive) reconcileAt = if (call || callMode) now + 1_500 else 0
            }
            CarPlayAudioSignal.SPEECH -> speechUntil = if (active) now + 30_000 else 0
            CarPlayAudioSignal.PROMPT -> {
                if (active) promptUntil = now + 30_000
                else if (promptUntil != 0L) {
                    promptUntil = 0
                    promptTail = now + 200
                }
            }
            CarPlayAudioSignal.USER_MEDIA_KEY -> cancelPlayback()
            CarPlayAudioSignal.SESSION -> return
        }
        tick()
    }

    fun activity(id: AudioStreamId, active: Boolean) {
        if (closed) return
        if (id.audioType == "media") {
            if (active) songs.add(id) else songs.remove(id)
        } else {
            val now = clock()
            if (active) {
                val lifetime = when {
                    id.isGuidance() -> 420L
                    id.isPhone() || id.audioType == "speechrecognition" -> 1_800L
                    id.isShared() -> {
                        // A timer cannot turn a short sound into a message. Require continuing PCM.
                        if (sharedStart == null || now - sharedLast > 520) {
                            sharedStart = now
                            sharedVoice = false
                            sharedPrompt = false
                        }
                        sharedLast = now
                        if (!sharedPrompt && now >= promptUntil && now >= promptTail &&
                            now - checkNotNull(sharedStart) >= 300) sharedVoice = true
                        520L
                    }
                    id.isMessage() -> 900L
                    else -> return // alerts and unclassified sounds are never a reason to press PAUSE
                }
                voices[id] = now + lifetime
            } else if (voices.remove(id) != null) {
                if (id.isGuidance() || (id.isShared() && !sharedVoice)) promptTail = now + 180
                else if (blocked) voiceTail = now + 180
            }
        }
        tick()
    }

    fun metadata(current: CarPlayNowPlaying, explicitlyPaused: Boolean) {
        if (closed) return
        val prior = playing
        playing = current
        // Source application is incremental metadata. A stale chat label must never suppress
        // guidance for the next song, or for an unlimited time if the phone stops updating it.
        if (current.sourceApp != prior.sourceApp && current.isMessenger()) {
            messengerUntil = clock() + 65_000
        } else if (!current.sameRecording(prior) || (prior.playing && !current.playing)) {
            messengerUntil = 0
        }
        val song = candidate
        if (song == null) {
            tick()
            return
        }
        if (!song.sameRecording(current)) {
            cancelPlayback()
        } else if (prior.playing && !current.playing) {
            val key = command
            // An iPhone pause that preceded our own request belongs to the phone, not to us.
            if (explicitlyPaused && key?.button == CarPlayMediaButton.PAUSE && key.dispatched && clock() <= key.until) {
                confirmed = true
                event("pause_confirmed")
            } else cancelPlayback()
        } else if (!prior.playing && current.playing) {
            cancelPlayback() // user or iOS already resumed
        }
        tick()
    }

    fun completed(key: Key, success: Boolean) {
        if (key !== command || closed) return
        event((if (key.button == CarPlayMediaButton.PAUSE) "pause" else "resume") + "_sent=$success")
        if (!success || key.button == CarPlayMediaButton.PLAY) cancelPlayback()
        else sent = true
    }

    // A watchdog runs only during an interruption or its tail. Playback is never restarted by a timer alone.
    fun tick(): Boolean {
        if (closed) return false
        val now = clock()
        voices.entries.removeAll { it.value <= now }
        val separateGuidance = voices.keys.any { it.isGuidance() }
        val guidance = now < promptUntil || now < promptTail || separateGuidance
        val shared = voices.keys.any { it.isShared() }
        // Remember a navigation burst even after unduck. No reclassification on the trailing
        // frames. An already established voice note survives a separate prompt starting on 101.
        if (!shared) {
            sharedStart = null
            sharedVoice = false
            sharedPrompt = false
        } else if (!sharedVoice && !separateGuidance && (now < promptUntil || now < promptTail)) {
            sharedPrompt = true
        }
        val phoneAudio = voices.keys.any { it.isPhone() }
        if (reconcileAt > 0 && now >= reconcileAt && !phoneAudio) {
            call = false
            callMode = false
            reconcileAt = 0
        }
        val inCall = call || callMode || phoneAudio
        val identified = inCall || voices.keys.any { it.isMessage() }
        val assistant = now < speechUntil || voices.keys.any { it.audioType == "speechrecognition" }
        // If a chat app is the music source, muting that same track would silence the message.
        val messageMedia = !inCall && songs.isNotEmpty() && playing.playing && now < messengerUntil
        val interrupt = identified || assistant || sharedVoice || messageMedia || now < voiceTail
        val prompt = guidance || (shared && !sharedVoice)
        if (interrupt != blocked || messageMedia != messageOnMedia || (!interrupt && prompt != ducked)) {
            if (interrupt) {
                mix(if (messageMedia) 1f else 0f, true, 0L)
                event("priority_start")
                val key = command
                if (key?.button == CarPlayMediaButton.PLAY) {
                    key.cancel()
                    if (key.dispatched) cancelPlayback() else command = null
                }
                resumeAt = 0
            } else {
                mix(if (prompt) duckedGain else 1f, false, if (prompt && !blocked) 160L else 360L)
                event(if (prompt) "guidance" else "restore")
                if (blocked && candidate != null) resumeAt = now + 550
            }
            blocked = interrupt
            messageOnMedia = messageMedia
            ducked = prompt
        }
        // A separate navigation track owns the duck request. Never erase a parallel main call
        // or message in that case. Only mute shared PCM for the duration of an explicit duck.
        val muteMain = interrupt && !separateGuidance && !sharedVoice && now < promptUntil
        if (muteMain != sharedMuted) {
            sharedMuted = muteMain
            muteShared(muteMain)
        }
        // Only send a key to an independent, identified music player. Ambiguous main/default
        // audio receives local priority only, so we cannot pause the message or the navigation.
        if (identified && !priority && candidate == null && playing.playing && songs.isNotEmpty() &&
            !playing.title.isNullOrBlank() && !playing.sourceApp.isNullOrBlank() && !playing.isMessenger()) {
            candidate = playing
            pauseAt = now + 180
        }
        priority = identified
        val pending = command
        if (!priority && candidate != null && !sent && pending?.dispatched != true) {
            cancelPlayback()
        } else if (pending != null && now > pending.until &&
            !(pending.button == CarPlayMediaButton.PAUSE && confirmed && sent)) cancelPlayback()
        val song = candidate
        if (song != null) {
            if (blocked && priority && now >= pauseAt && command == null && !sent) {
                if (songs.isNotEmpty() && playing.playing && now - pauseAt < 600) {
                    request(CarPlayMediaButton.PAUSE, song, now)
                } else cancelPlayback()
            } else if (!blocked && resumeAt > 0 && now >= resumeAt && command?.button != CarPlayMediaButton.PLAY) {
                if (confirmed && sent && !playing.playing && now - resumeAt < 1_000) {
                    request(CarPlayMediaButton.PLAY, song, now)
                } else if (now - resumeAt >= 1_000) cancelPlayback()
            }
        }
        return blocked || ducked || voices.isNotEmpty() || candidate != null
    }

    private fun request(button: Int, song: CarPlayNowPlaying, now: Long) {
        command?.cancel()
        val key = Key(button, song, now + 1_500)
        command = key
        send(key)
    }

    private fun cancelPlayback() {
        command?.cancel()
        command = null
        candidate = null
        confirmed = false
        sent = false
        resumeAt = 0
    }

    fun close() {
        if (closed) return
        closed = true
        cancelPlayback()
        muteShared(false)
        mix(1f, false, 0L)
    }

    private fun AudioStreamId.isGuidance() = audioType == "navigation" || audioType == "guidance" ||
        (type == 101 && (audioType == "default" || audioType == "compatibility"))
    private fun AudioStreamId.isShared() = type == 100 && (audioType == "default" || audioType == "compatibility")
    private fun AudioStreamId.isPhone() = audioType == "telephony"
    private fun AudioStreamId.isMessage() = audioType == "voicemessage" || audioType == "voicenote" || audioType == "voicemail"
    private fun CarPlayNowPlaying.isMessenger(): Boolean {
        val app = sourceApp?.lowercase() ?: return false
        return listOf("wechat", "weixin", "微信", "whatsapp", "telegram", "messenger", "messages",
            "imobileqq", "voicemail").any(app::contains)
    }
}

private fun CarPlayNowPlaying.sameRecording(other: CarPlayNowPlaying): Boolean =
    title == other.title && artist == other.artist && sourceApp == other.sourceApp &&
        durationMillis == other.durationMillis

/** Held projections keep this binding. Replacement sessions cannot inherit an old PLAY or a faded track. */
internal fun bindProjectionAudio(
    owner: CarPlayController, sink: AndroidMediaSink, reduction: Int, event: (String) -> Unit,
) {
    val handler = Handler(Looper.getMainLooper())
    var bound: AirPlaySession? = null
    var policy: ProjectionAudio? = null
    var scheduled = false
    val watchdog = object : Runnable {
        override fun run() {
            scheduled = false
            if (bound == null || owner.activeAirPlaySession() !== bound) return
            if (policy?.tick() == true) scheduled = handler.postDelayed(this, 80)
        }
    }
    fun update(session: AirPlaySession, action: (ProjectionAudio) -> Unit) {
        handler.post {
            if (owner.activeAirPlaySession() !== session) return@post
            if (bound !== session) {
                policy?.close()
                bound = session
                lateinit var current: ProjectionAudio
                current = ProjectionAudio(reduction, SystemClock::uptimeMillis, sink::setCarPlayMix, { key ->
                    owner.sendInterruptionKey(session, key.button, {
                        key.begin(owner.nowPlayingSnapshot(), owner.isPlaybackPaused(), SystemClock.uptimeMillis())
                    }) { ok -> handler.post { current.completed(key, ok) } }
                }, event, sink::setSharedGuidanceMuted)
                policy = current
                current.metadata(owner.nowPlayingSnapshot(), owner.isPlaybackPaused())
            }
            val current = policy ?: return@post
            action(current)
            if (!scheduled && current.tick()) scheduled = handler.postDelayed(watchdog, 80)
        }
    }
    sink.setCarPlayMix(1f, false, 0)
    sink.onCarPlayAudioActivity = { id, active ->
        owner.activeAirPlaySession()?.let { session -> update(session) { it.activity(id, active) } }
    }
    owner.nowPlayingListener = { info ->
        val paused = owner.isPlaybackPaused()
        owner.activeAirPlaySession()?.let { session -> update(session) { it.metadata(info, paused) } }
    }
    owner.audioSignalListener = { session, signal, active ->
        if (signal == CarPlayAudioSignal.SESSION && !active) {
            handler.post {
                if (bound === session) {
                    handler.removeCallbacks(watchdog)
                    scheduled = false
                    policy?.close()
                    policy = null
                    bound = null
                }
            }
        } else update(session) { it.signal(signal, active) }
    }
}
