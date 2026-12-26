package com.carmore.app;

import android.content.Context;
import java.io.Closeable;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** One confirmed wireless-to-USB handoff. No process-wide transfer flag. */
public final class Release138 {
    private final Context app;
    private final long takeover = System.nanoTime();
    private final AtomicBoolean waiting = new AtomicBoolean();
    private final AtomicBoolean dispatched = new AtomicBoolean();
    private long waitStart;

    private Release138(Context app) { this.app = app; }

    public static Release138 arm(Context host) {
        try { return new Release138(host.getApplicationContext()); }
        catch (Throwable ignored) { return null; }
    }

    private static long ms(long since) { return (System.nanoTime() - since) / 1000000L; }

    private void log(String payload) {
        if (app != null) CarPlayDiagnostics.INSTANCE.event(app, "handoff138 " + payload);
    }

    // Only the first wired worker waiting on this exact predecessor consumes the marker.
    public static Release138 begin(Release138 token) {
        if (token == null || !token.waiting.compareAndSet(false, true)) return null;
        token.waitStart = System.nanoTime();
        return token;
    }

    public static void end(Release138 token, boolean released) {
        if (token == null) return;
        try {
            token.log("stage=previous before_ms=" + (token.waitStart-token.takeover)/1000000L
                    + " wait_ms=" + ms(token.waitStart) + " released=" + released);
        } catch (Throwable ignored) { }
    }

    // Private engine events may contain arbitrary data. Only fixed resource IDs,
    // durations and completion booleans are allowed into exported diagnostics.
    private static final String[] NAMES = {"Bonjour", "wireless hotspot", "AirPlay service",
        "wireless stack", "Wi-Fi scan pause", "MFi", "tunneled iAP2 link", "wireless CSM",
        "wireless RFCOMM stream", "wireless Bluetooth socket", "USBMUX", "location provider"};
    private static final String[] KEYS = {"bonjour","hotspot","airplay","stack","scan","mfi",
        "tunnel","csm","rfcomm","socket","usbmux","location"};

    public void diagnostic(String raw) {
        try {
            if (raw.startsWith("teardown resource=")) {
                int cut = raw.indexOf(" completed=");
                if (cut < 18) return;
                String name = raw.substring(18, cut);
                for (int i=0; i<NAMES.length; i++) {
                    if (!NAMES[i].equals(name)) continue;
                    int end = raw.indexOf(" elapsedMs=", cut);
                    String done = raw.substring(cut+11, end);
                    if (!"true".equals(done) && !"false".equals(done)) return;
                    long elapsed = Long.parseLong(raw.substring(end+11));
                    if (elapsed >= 0 && (i < 4 || elapsed > 0 || "false".equals(done)))
                        log("stage=release part="+KEYS[i]+" ms="+elapsed+" ok="+done);
                    return;
                }
            } else if (raw.startsWith("teardown end elapsedMs=")) {
                int cut = raw.indexOf(" executorTerminated=");
                long total = Long.parseLong(raw.substring(23,cut));
                String ok = raw.substring(cut+20);
                if (total >= 0 && ("true".equals(ok) || "false".equals(ok)))
                    log("stage=closed total_ms="+total+" worker_done="+ok);
            }
        } catch (Throwable ignored) { }
    }

    /** No work escapes the old teardown. Each library instance performs its own
     * full goodbye sequence. A failure in either one does not suppress the other. */
    public static final class Peer extends Thread {
        final Closeable service;
        boolean ok;
        long elapsed;
        Peer(Closeable service) {
            super("carmore-mdns-close");
            this.service = service;
            setDaemon(true);
        }
        @Override public void run() {
            long start = System.nanoTime();
            try { service.close(); ok = true; }
            catch (Throwable ignored) { }
            finally { elapsed = ms(start); }
        }
    }

    // Called only after zn.close detached both instances and left its lock.
    // false leaves the untouched serial release loop responsible for all items.
    public boolean pair(List<?> services, List<?> addresses) {
        Peer other;
        Closeable first;
        long start = System.nanoTime();
        try {
            int count = services.size();
            if (count != 2 || addresses.size() != 2 || Thread.currentThread().isInterrupted()) {
                log("stage=mdns mode=serial count="+count);
                return false;
            }
            Object a = addresses.get(0), b = addresses.get(1);
            if (!(a instanceof Inet4Address && b instanceof Inet6Address ||
                  a instanceof Inet6Address && b instanceof Inet4Address)) return false;
            first = (Closeable) services.get(0);
            Closeable second = (Closeable) services.get(1);
            if (first == null || second == null || first == second) return false;
            other = new Peer(second);
        } catch (Throwable ignored) { return false; }
        if (!dispatched.compareAndSet(false, true)) return false;
        try { other.start(); }
        catch (Throwable noWorker) {
            try { log("stage=mdns mode=serial reason=worker_start"); } catch (Throwable ignored) { }
            return false;
        }
        // From here the original iterator must not run, even if a logger fails.
        boolean ok = false;
        try { first.close(); ok = true; } catch (Throwable ignored) { }
        long localMs = ms(start);
        boolean interrupted = false;
        for (;;) {
            try { other.join(); break; }
            catch (InterruptedException retry) { interrupted = true; }
        }
        if (interrupted) Thread.currentThread().interrupt();
        try {
            log("stage=mdns mode=dual count=2 total_ms="+ms(start)+" local_ms="+localMs+
                    " peer_ms="+other.elapsed+" local_ok="+ok+" peer_ok="+other.ok+
                    " interrupted="+interrupted);
        } catch (Throwable ignored) { }
        return true;
    }
}
