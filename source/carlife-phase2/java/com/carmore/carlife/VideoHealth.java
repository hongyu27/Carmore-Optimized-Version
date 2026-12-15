package com.carmore.carlife;

import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Observes CarLife MediaCodec operations, never frames or surfaces. The original
 * stream has a constant presentation timestamp. These are counts, not frame
 * matches, render latency, queue depth, or proof of a visible black screen.
 */
public final class VideoHealth {
    private static final long REPORT_MS = 30000;
    private static volatile VideoHealth current;
    private static long nextStall, nextGrowth, nextBusy;
    private final Object codec;
    private final AtomicInteger releases = new AtomicInteger();
    private long last = -1, window, lastProgress;
    private int lastReleased, windowReleased, queued, consecutive;
    private int previousIn, previousOut;
    private long previousMs;

    private VideoHealth(Object codec) { this.codec = codec; }

    public static synchronized void start(Object codec, Object surface) {
        current = codec == null || surface == null ? null : new VideoHealth(codec);
    }

    public static synchronized void stop(Object codec) {
        if (current != null && current.codec == codec) current = null;
    }

    public static synchronized void pause() {
        if (current != null) current.last = -1;
    }

    // Two release paths. Never wait for the input thread from a decoder drain.
    public static void released(Object codec, boolean render, int flags) {
        VideoHealth active = current;
        if (active != null && active.codec == codec && render && (flags & (2 | 4)) == 0)
            active.releases.incrementAndGet(); // exclude codec config and end-of-stream
    }

    // On the input thread only, after a non-empty queue operation or at the
    // original repeated input-buffer failure branch. No logging inside this lock.
    public static synchronized String sample(Object codec, boolean accepted) {
        VideoHealth active = current;
        if (active == null || active.codec != codec) return null;
        long now = SystemClock.elapsedRealtime();
        if (accepted) return active.queued(now);
        active.last = -1;
        if (now < nextBusy) return null;
        nextBusy = now + REPORT_MS;
        return "video121 input-unavailable consecutive>10";
    }

    private String queued(long now) {
        int out = releases.get();
        if (last < 0 || now < last || now-last > 650) {
            window = lastProgress = now;
            lastReleased = windowReleased = out;
            queued = consecutive = previousIn = 0;
        }
        last = now;
        if (out != lastReleased) {
            lastReleased = out;
            lastProgress = now;
            consecutive = 0;
        }
        consecutive++;
        queued++;
        if (now-lastProgress >= 2000 && consecutive >= 8 && now >= nextStall) {
            nextStall = now + REPORT_MS;
            return "video121 no-output queued=" + consecutive + " gapMs=" + (now-lastProgress);
        }
        long ms = now-window;
        if (ms < 1000) return null;
        int produced = out-windowReleased;
        // Two successive active intervals. Zero output is a different symptom.
        boolean growing = queued >= 8 && produced > 0 && queued-produced >= 4;
        String result = null;
        if (growing && previousIn > 0 && now >= nextGrowth) {
            nextGrowth = now + REPORT_MS;
            result = "video121 growing-gap queued=" + (previousIn+queued) +
                    " released=" + (previousOut+produced) + " spanMs=" + (previousMs+ms);
        }
        previousIn = growing ? queued : 0;
        previousOut = produced;
        previousMs = ms;
        window = now;
        windowReleased = out;
        queued = 0;
        return result;
    }
}
