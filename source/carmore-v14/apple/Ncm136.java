package com.carmore.app;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * One wired controller, one NCM bridge. Each time has a single writer (the
 * existing read or write path). No frame, address or device reference retained.
 * These observations never participate in the start or retransmission policy.
 */
public final class Ncm136 {
    private static final long MISSING = Long.MIN_VALUE;
    private static final int HELD = 1;
    private static final int FINISHED = 2;
    private final long attach = System.nanoTime();
    private final AtomicInteger phases = new AtomicInteger();
    private volatile long rx = MISSING;
    private volatile long syn = MISSING;
    private volatile long tx = MISSING;
    private volatile long ready = MISSING;
    private volatile int listener;
    // Updated directly from the existing bridge counter, only until its first positive write.
    public volatile int misses;

    public void listen(int port) {
        if (port > 0 && port <= 65535) listener = port;
    }

    public void inbound() {
        if (rx == MISSING) rx = System.nanoTime();
    }

    // Called only after the existing traffic counter accepted the SYN flags.
    // The original counter can limit its port map independently of this check.
    public void request(Integer destination) {
        int port = listener;
        if (port != 0 && destination != null && destination.intValue() == port && syn == MISSING) {
            syn = System.nanoTime();
        }
    }

    public void outbound() {
        if (tx == MISSING) tx = System.nanoTime();
    }

    public void positive(Long opened) {
        if (opened != null && ready == MISSING) ready = opened.longValue();
    }

    private static String delta(long when, long origin) {
        if (when == MISSING) return "na";
        return Long.toString(Math.floorDiv(when - origin, 1_000_000L));
    }

    // The original Air135 stage mask supplies the first three event codes.
    // Emit at most one hold and one terminal sample, including failure/early exit.
    public String sample(int event, Long firstStart) {
        String stage;
        switch (event) {
            case 0x40: stage = "tcp"; break;
            case 0x80: stage = "hold"; break;
            case 0x100: stage = "timeout"; break;
            case 0x200: stage = "end"; break;
            default: return null;
        }
        int bit = event == 0x80 ? HELD : FINISHED;
        int seen;
        do {
            seen = phases.get();
            if ((seen & (FINISHED | bit)) != 0) return null;
        } while (!phases.compareAndSet(seen, seen | bit));
        long base = firstStart == null ? attach : firstStart.longValue();
        long opened = ready;
        int count = misses;
        return "wired136 stage=" + stage + (firstStart == null ? " base=attach" : " base=start")
            + " rx_ms=" + delta(rx, base) + " syn_ms=" + delta(syn, base)
            + " tx_ms=" + delta(tx, base) + " ready_ms=" + delta(opened, base)
            + " tx_miss=" + count;
    }
}
