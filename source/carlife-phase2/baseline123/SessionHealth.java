package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Debug;
import android.os.SystemClock;
import java.io.File;

/** Passive snapshot on the existing diagnostics worker. No retained app objects. */
public final class SessionHealth {
    private static long epoch, since, next;
    private static int mode;
    private static boolean active, pending;
    private final long ticket, age;
    private final int transport;
    private final boolean live;
    private boolean consumed;
    private int initialized, playing, unknown, codec, workers, sender, page, channels;

    private SessionHealth(long now) {
        ticket = epoch;
        age = now - since;
        transport = mode;
        live = active;
    }

    public static synchronized void open(int type) {
        ++epoch;
        since = next = SystemClock.elapsedRealtime();
        mode = type;
        active = true;
        pending = false;
    }

    public static synchronized void closed() {
        if (!active) return;
        active = false;
        pending = true;
        next = SystemClock.elapsedRealtime() + 5000;
    }

    public static synchronized SessionHealth due() {
        if (!active && !pending) return null;
        long now = SystemClock.elapsedRealtime();
        if (now < next) return null;
        next = now + 60000;
        pending = false;
        return new SessionHealth(now);
    }

    // Five potential slots. Two slots can refer to the same AudioTrack.
    public void tracks(AudioTrack a, AudioTrack b, AudioTrack c, AudioTrack d, AudioTrack e) {
        one(a);
        if (b != a) one(b);
        if (c != a && c != b) one(c);
        if (d != a && d != b && d != c) one(d);
        if (e != a && e != b && e != c && e != d) one(e);
    }

    private void one(AudioTrack track) {
        if (track == null) return;
        try {
            if (track.getState() == AudioTrack.STATE_INITIALIZED) {
                initialized++;
                if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) playing++;
            }
        } catch (RuntimeException unavailable) {
            unknown++;
        }
    }

    private static int alive(Thread t) { return t != null && t.isAlive() ? 1 : 0; }

    public void video(Object current, Thread input, Thread output) {
        codec = current == null ? 0 : 1;
        workers = alive(input) + alive(output);
    }

    public void touch(Thread writer, Object owner) {
        sender = alive(writer);
        page = owner == null ? 0 : 1;
    }

    public void channel(Object slot) {
        if (slot != null) channels++;
    }

    private static int count(String directory) {
        try {
            String[] entries = new File(directory).list();
            return entries == null ? -1 : entries.length;
        } catch (RuntimeException denied) {
            return -1;
        }
    }

    public String finish() {
        if (consumed) return null;
        consumed = true;
        Runtime vm = Runtime.getRuntime();
        long javaKiB = (vm.totalMemory() - vm.freeMemory()) / 1024;
        long nativeKiB;
        try {
            nativeKiB = Debug.getNativeHeapAllocatedSize() / 1024;
        } catch (RuntimeException denied) {
            nativeKiB = -1;
        }
        String line = "health123 session=" + ticket + " phase=" + (live ? "live" : "idle")
                + " mode=" + transport + " ageMs=" + age
                + " javaKiB=" + javaKiB + " nativeKiB=" + nativeKiB
                + " threads=" + count("/proc/self/task") + " fds=" + count("/proc/self/fd")
                + " tracks=" + initialized + " playing=" + playing + " unknown=" + unknown
                + " codec=" + codec + " videoThreads=" + workers + " sender=" + sender
                + " page=" + page + " channels=" + channels + Move123.summary();
        // A reconnect during any of the reads above invalidates this sample.
        synchronized (SessionHealth.class) {
            return ticket == epoch && active == live ? line : null;
        }
    }
}
