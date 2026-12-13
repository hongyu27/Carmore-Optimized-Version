package com.carmore.app

/**
 * Installed only for the opt-in wireless route. A playback transition is the only
 * available signal from the phone, not a physical button event. Never replay a
 * cached state on attach. The UI callback must only enqueue work; it can run on a
 * media thread. Re-check the token at the last moment, after both service binds.
 */
internal class CarMusicTrigger {
    private class Play(val startedAt: Long)

    private var observer: ((Any?) -> Unit)? = null
    private var phonePlaying = false
    private var streaming = false
    private var lastStop: Long? = null
    private var suppressEchoUntil = 0L
    private var pending: Play? = null

    @Synchronized fun listen(listener: ((Any?) -> Unit)?) {
        if (listener == null) pending = null
        observer = listener
    }

    @Synchronized fun reset() {
        invalidate()
        observer = null
        phonePlaying = false
        streaming = false
        lastStop = null
        suppressEchoUntil = 0L
    }

    @Synchronized fun update(phone: Boolean, playing: Boolean, now: Long) {
        if (!phone) {
            streaming = playing
            if (playing) invalidate()
            return
        }
        if (phonePlaying == playing) return
        phonePlaying = playing
        if (!playing) {
            lastStop = now
            invalidate()
            return
        }
        val notify = observer ?: return
        if (streaming) return
        // During route handoff iOS can publish a stop and a start just 7–14 ms apart.
        if (lastStop?.let { now - it < 150L } == true) return
        if (now < suppressEchoUntil) return
        val token = Play(now)
        pending = token
        notify(token)
    }

    @Synchronized fun isCurrent(token: Any) = token === pending && phonePlaying && !streaming

    @Synchronized fun finish(token: Any, sent: Boolean, now: Long) {
        val play = pending ?: return
        if (play !== token) return
        pending = null
        // A command may be echoed immediately. Cap that window from the original start
        // so a slow Bluetooth bind cannot mask a new tap after a 1.3 s playback failure.
        if (sent) suppressEchoUntil = minOf(now + 350L, play.startedAt + 750L)
    }

    private fun invalidate() {
        if (pending == null) return
        pending = null
        observer?.invoke(null)
    }
}
