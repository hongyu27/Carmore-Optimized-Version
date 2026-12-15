package com.carmore.carlife;

import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbEndpoint;
import android.os.Build;
import android.os.SystemClock;

/** One stream reader and the original serialized writers. Never replay an ambiguous transfer. */
public final class UsbPipe {
    public interface Events {
        void event(String line);
        boolean active();
        boolean validReply(byte[] data, int size);
        void rememberExit(long until);
    }
    public interface Guard { boolean cmCurrent(); }

    private static final int BLOCK = 16384;
    private static final int IO_MS = 2000;
    private static final int START_MS = 4500;
    private static final int START_WINDOW_MS = 8000;
    private static final int BROKEN_HEADER = -2;
    private static volatile UsbPipe current;
    private static volatile int sequence;
    private final int id;
    private volatile boolean answered;
    private volatile boolean asking;
    private volatile long sentAt = -1;
    private volatile long earlyMedia;
    private volatile boolean anyInput;
    private boolean firstCommand, skip, invalidReply;
    private boolean timedOut, consumed;
    private String reason;

    private final UsbDeviceConnection usb;
    private final UsbEndpoint input, output;
    private final Events events;
    private final long started;
    private final LinkTiming timing;
    private final String tag;
    private final byte[] scratch = new byte[BLOCK];
    private final Stats rx = new Stats(), tx = new Stats();
    private volatile boolean failed;
    private int inChannel;
    private int waits;
    private volatile long waitTotal;
    private long headerStart;

    // Single writer per direction. Snapshot amounts are diagnostic only.
    private static final class Stats {
        volatile long packets, bytes, last, worst;
        volatile int channels;
        boolean firstSlow;
        String snapshot(long now) {
            return packets + " packets/" + bytes + "B lastMsAgo=" +
                    (last == 0 ? -1 : now-last) + " maxCallMs=" + worst;
        }
    }

    private UsbPipe(UsbDeviceConnection usb, UsbEndpoint in, UsbEndpoint out, Events events) {
        this.usb = usb;
        input = in;
        output = out;
        this.events = events;
        started = SystemClock.elapsedRealtime();
        timing = new LinkTiming(started);
        id = ++sequence;
        tag = "usb123 #" + id + " ";
    }

    public static synchronized void begin(UsbDeviceConnection usb, UsbEndpoint in,
                                          UsbEndpoint out, Events events) {
        UsbPipe next = new UsbPipe(usb, in, out, events);
        current = next;
        next.note("open inMax=" + in.getMaxPacketSize() + " outMax=" + out.getMaxPacketSize()
                + " readBlock=" + BLOCK + " startBudgetMs=" + START_MS);
    }

    public static synchronized void end(UsbDeviceConnection usb) {
        UsbPipe s = current;
        if (s == null || s.usb != usb) return;
        current = null;
        long now = SystemClock.elapsedRealtime();
        s.note("stages at=close end=" + LinkTiming.outcome(s.reason,s.timedOut,s.failed)
                + s.timing.stages(s.sentAt));
        s.note("summary IN=" + s.rx.snapshot(now) + " OUT=" + s.tx.snapshot(now)
                + " headerWaits=" + s.waitTotal + " ioFailure=" + s.failed
                + " versionReply=" + s.answered + " earlyMedia=" + s.earlyMedia
                + LinkTiming.channels(s.rx.channels, s.tx.channels));
    }

    private void note(String text) {
        try { events.event(tag + "ageMs=" + (SystemClock.elapsedRealtime()-started) + " " + text); }
        catch (RuntimeException ignored) { /* Diagnostics must not end a projection. */ }
    }

    private boolean live(Guard guard) {
        return current == this && !failed && events.active() && (guard == null || guard.cmCurrent());
    }

    private static int channel(byte[] h) {
        int n = h[3] & 255;
        return (h[0] | h[1] | h[2]) == 0 && n >= 1 && n <= 6 ? n : 0;
    }

    public static int header(UsbDeviceConnection usb, UsbEndpoint ep, byte[] h, int n, Guard guard) {
        UsbPipe s = current;
        if (s == null || s.usb != usb || s.input != ep || guard == null || n != 8) return -1;
        long now = SystemClock.elapsedRealtime();
        s.headerStart = now;
        int rc = s.move(true, true, h, n, 0, guard, now + START_MS, IO_MS);
        if (rc == n) {
            s.inChannel = channel(h);
            if (s.rx.packets == 0 || s.waits >= 4) {
                s.note("IN header ch=" + s.inChannel + " priorWaits=" + s.waits);
            }
            s.waits = 0;
        }
        return rc;
    }

    public static int body(UsbDeviceConnection usb, UsbEndpoint ep, byte[] b, int n, Guard guard) {
        UsbPipe s = current;
        if (s == null || s.usb != usb || s.input != ep || guard == null) return -1;
        long now = SystemClock.elapsedRealtime();
        int budget = now-s.started < START_WINDOW_MS ? START_MS : IO_MS;
        // Cap the whole frame too, so hundreds of tiny reads cannot stall forever.
        int rc = s.move(true, false, b, n, s.inChannel, guard, now+6000L+n/1024, budget);
        if (rc == n && n > 0) {
            s.classify(b,n,now);
            s.complete(s.rx, "IN", s.inChannel, n, s.headerStart);
        }
        return rc;
    }

    // CarLife command header is inside the 8-byte AOA envelope. No protobuf
    // is decoded here. Match status and version negotiation remain in mv.
    private static int command(byte[] data, int n) {
        if (n < 8 || ((data[0]&255)*256 + (data[1]&255)) != n-8) return -1;
        return (data[4]<<24) | ((data[5]&255)<<16) | ((data[6]&255)<<8) | (data[7]&255);
    }

    private void classify(byte[] data, int n, long readStart) {
        skip = false;
        if (answered) {
            if (timing.firstVideo(inChannel,data,n,readStart))
                note("stages at=first-video" + timing.stages(sentAt));
            return;
        }
        if (inChannel == 1) {
            int msg = command(data,n);
            if (!firstCommand) {
                firstCommand = true;
                note("first command id=" + (msg >= 0x10000 && msg <= 0x1ffff ?
                        Integer.toHexString(msg) : "other"));
            }
            if (msg == 0x10002) {
                if (!asking || n == 8 || !events.validReply(data, n)) {
                    skip = true;
                    if (!invalidReply) note("ignored unsolicited or invalid version reply");
                    invalidReply = true;
                    return;
                }
                synchronized (UsbPipe.class) {
                    if (current != this || timedOut || failed) {
                        skip = true;
                        return;
                    }
                    answered = true;
                    timing.replied();
                    UsbCycle.receivedPacket();
                }
                note("version reply earlyMedia=" + earlyMedia);
            }
        } else if (inChannel >= 2 && inChannel <= 5) {
            // The decoder/audio sockets have no readers before the version
            // reply. Blocking there also strands the shared USB command reader.
            skip = true;
            if (++earlyMedia == 1) note("ignored media before version reply ch=" + inChannel);
        }
    }

    // Called on the same reader immediately after a complete body read.
    public static boolean forward(UsbDeviceConnection usb) {
        UsbPipe s = current;
        return s != null && s.usb == usb && !s.skip;
    }

    // Polled on the original AOA monitor, independent of blocked bulk reads.
    public static synchronized boolean expired(UsbDeviceConnection usb) {
        UsbPipe s = current;
        if (s == null || s.usb != usb || s.answered || !s.live(null) || UsbCycle.held()) return false;
        if (s.timedOut) return true;
        long sent = s.sentAt;
        boolean old = sent >= 0 && s.earlyMedia > 0;
        long elapsed = SystemClock.elapsedRealtime() - (sent < 0 ? s.started : sent);
        if (elapsed < (sent < 0 ? 15000 : old ? 6000 : 12000)) return false;
        s.timedOut = true;
        if (old && s.reason == null) s.reason = "early-media";
        s.note("version timeout sent=" + (sent >= 0) + " earlyMedia=" + s.earlyMedia);
        return true;
    }

    public static synchronized void manual(UsbDeviceConnection usb, boolean retry) {
        UsbPipe s = current;
        if (s != null && s.usb == usb) s.reason = retry ? "button" : "exit";
    }

    // Take the plan before n.h() clears Lo.f. A stale cleanup cannot act on
    // another handle. Configuration I/O always runs outside the host lock.
    public static synchronized UsbPipe plan(UsbDeviceConnection usb) {
        UsbPipe s = current;
        if (s == null || s.usb != usb || s.reason == null || s.consumed) return null;
        s.consumed = true;
        if (!"exit".equals(s.reason) && !"button".equals(s.reason) && !UsbCycle.allowAutoRearm()) {
            s.note("automatic reconfiguration skipped");
            return null;
        }
        return s;
    }

    public void rearm(UsbManager manager, UsbDevice device) {
        String why;
        synchronized (UsbPipe.class) {
            if (current != null || id != sequence || !consumed || reason == null) return;
            why = reason;
            reason = null;
        }
        if (!"exit".equals(why) && !"button".equals(why) && UsbCycle.held()) return;
        String result = UsbRearm.request(manager,device);
        note("configuration reason=" + why + " result=" + result);
        // Let a phone change its USB identity before the original scanner runs.
        if ("requested".equals(result)) {
            SystemClock.sleep(1200);
            if ("exit".equals(why)) events.rememberExit(UsbCycle.manualUntil());
        }
    }

    // Caller holds the original Lo monitor throughout header and payload.
    public static int write(UsbDeviceConnection usb, UsbEndpoint ep, byte[] h, byte[] b, int n) {
        UsbPipe s = current;
        if (s == null || s.usb != usb || s.output != ep || h == null || h.length < 8 ||
                b == null || n < 0 || n > b.length) return -1;
        int ch = channel(h);
        long now = SystemClock.elapsedRealtime();
        boolean starting = now-s.started < START_WINDOW_MS;
        int budget = starting ? START_MS : IO_MS;
        long until = now + (starting ? START_MS : 2 * IO_MS);
        boolean version = ch == 1 && !s.asking && command(b,n) == 0x18001;
        if (version) s.asking = true; // the peer may reply before bulkTransfer returns
        if (s.move(false, true, h, 8, ch, null, until, budget) != 8) return -1;
        if (s.move(false, false, b, n, ch, null, until, budget) != n) return -1;
        if (version) {
            s.sentAt = SystemClock.elapsedRealtime();
            s.note("version request sent");
        }
        s.complete(s.tx, "OUT", ch, n, now);
        return 8 + n;
    }

    private void complete(Stats stats, String direction, int ch, int n, long start) {
        long now = SystemClock.elapsedRealtime();
        stats.last = now;
        stats.packets++;
        stats.bytes += n;
        int bit = 1 << ch;
        if ((stats.channels & bit) == 0) {
            stats.channels |= bit;
            note("first " + direction + " packet ch=" + ch + " size=" + n + " elapsedMs=" + (now-start));
        }
    }

    private int move(boolean in, boolean header, byte[] buf, int total, int ch, Guard guard,
                     long deadline, int callBudget) {
        if (buf == null || total < 0 || total > buf.length) return -1;
        Stats stats = in ? rx : tx;
        int done = 0, zeros = 0;
        int limit = in || Build.VERSION.SDK_INT < 28 ? BLOCK : 524288;
        // Reuse one small JNI buffer for large input frames. Never pull the next header.
        boolean copy = in && buf.length > BLOCK;
        while (done < total) {
            if (!live(guard)) return -1;
            int want = Math.min(total-done, limit);
            long before = SystemClock.elapsedRealtime();
            int timeout = (int) Math.min(callBudget, deadline-before);
            String reason = null;
            int rc = -1;
            if (timeout <= 0) {
                reason = "deadline";
            } else {
                try {
                    rc = usb.bulkTransfer(in ? input : output, copy ? scratch : buf,
                            copy ? 0 : done, want, timeout);
                } catch (RuntimeException ex) {
                    reason = ex.getClass().getSimpleName();
                }
            }
            long took = SystemClock.elapsedRealtime()-before;
            if (took > stats.worst) stats.worst = took;
            if (!live(guard)) return -1;
            if (rc > 0 && rc <= want) {
                if (in && !anyInput) anyInput = true;
                if (copy) System.arraycopy(scratch, 0, buf, done, rc);
                done += rc;
                zeros = 0;
                if (took >= IO_MS && !stats.firstSlow) {
                    stats.firstSlow = true;
                    note("slow " + (in ? "IN" : "OUT") + " ch=" + ch + " callMs=" + took);
                }
                continue;
            }
            if (rc == 0 && ++zeros < 3) {
                if (in) SystemClock.sleep(12);
                continue;
            }
            // Only a completely idle header read is eligible for the native warm-up/idle loop.
            if (in && header && done == 0 && reason == null && rc <= 0) {
                waits++;
                waitTotal++;
                if (waitTotal == 1 || waits == 4 || waits % 15 == 0) {
                    note("IN header wait count=" + waits + " rc=" + rc + " callMs=" + took
                            + " packets=" + stats.packets);
                }
                return -1;
            }
            // Log 120: the first version header blocked for the full 4.5 s, with
            // zero bytes transferred. Never replay a partial header or payload.
            if (!in && header && ch==1 && asking && sentAt<0 && done==0 && rc<0 &&
                    reason==null && timeout>=START_MS-50 && took>=timeout-50 &&
                    tx.packets==0 && !anyInput && !answered) {
                synchronized (UsbPipe.class) {
                    if (current==this && this.reason==null && !UsbCycle.held() && !answered) {
                        this.reason="first-header";
                        note("first version header timed out without traffic");
                    }
                }
            }
            failed = true;
            note("failed " + (in ? "IN " : "OUT ") + (header ? "header" : "body")
                    + " ch=" + ch + " size=" + total + " done=" + done + " request=" + want
                    + " rc=" + rc + " callMs=" + took + " timeoutMs=" + Math.max(0, timeout)
                    + " reason=" + (reason != null ? reason : rc == 0 ? "no-progress" :
                    rc > want ? "overrun" : "negative") + " inPackets=" + rx.packets
                    + " outPackets=" + tx.packets);
            // A partially read header cannot be safely re-read from byte zero.
            return in && header ? BROKEN_HEADER : -1;
        }
        return done;
    }
}
