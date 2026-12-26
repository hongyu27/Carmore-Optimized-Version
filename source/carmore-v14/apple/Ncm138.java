package com.carmore.app;

/**
 * Per-bridge startup measurements. The existing readLock and writeLock give each
 * group of counters a single writer. No lock, logging callback or packet capture
 * in the USB path. The bridge drops its read probe after the first parsed NTB.
 */
public final class Ncm138 {
    private static final long NA = Long.MIN_VALUE;
    private final long arm = System.nanoTime();
    private volatile long read = NA, queued = NA, raw = NA, ntb = NA;
    private volatile int waits, zeros, chunks;

    // A small bounded history allows exact before/after classification with the
    // original start timestamp, including samples taken before a start occurred.
    private final long[] missedAt = new long[32];
    private volatile int misses;
    private volatile long last = NA;

    public void reading() {
        if (read == NA) read = System.nanoTime();
    }

    public void accepted() {
        if (queued == NA) queued = System.nanoTime();
    }

    public void timedOut() {
        if (waits < 999999) waits++;
    }

    public void empty() {
        if (zeros < 999999) zeros++;
    }

    public void positive() {
        if (raw == NA) raw = System.nanoTime();
        if (chunks < 999999) chunks++;
    }

    public void parsed() {
        if (ntb == NA) ntb = System.nanoTime();
    }

    public void missed() {
        long now = System.nanoTime();
        int n = misses;
        if (n < missedAt.length) missedAt[n] = now;
        last = now;
        if (n < Integer.MAX_VALUE) misses = n + 1;
    }

    private static String ms(long when, long origin) {
        if (when == NA) return "na";
        long delta = Math.floorDiv(when - origin, 1_000_000L);
        return delta < -999999L || delta > 999999L ? "range" : Long.toString(delta);
    }

    // Emitted only after Ncm136 has already filtered duplicates. Match its
    // base and stage to allow comparison with rx_ms, tx_ms and ready_ms.
    public String sample(int event, Long start) {
        String stage;
        switch (event) {
            case 0x40: stage = "tcp"; break;
            case 0x80: stage = "hold"; break;
            case 0x100: stage = "timeout"; break;
            case 0x200: stage = "end"; break;
            default: return null;
        }
        long base = start == null ? arm : start.longValue();
        long block = ntb, data = raw, queue = queued, entry = read;
        int total = misses;
        long latest = total == 0 ? NA :
            total <= missedAt.length ? missedAt[total - 1] : last;
        int pre = total;
        if (start != null && total > 0 && latest - base >= 0) {
            pre = 0;
            while (pre < total && pre < missedAt.length && missedAt[pre] - base < 0) pre++;
            // If the bounded history cannot prove the split, never guess it.
            if (pre == missedAt.length && total > pre) pre = -1;
        }
        String before = pre < 0 || pre > 999999 ? "na" : Integer.toString(pre);
        String after = start == null || pre < 0 || total - pre > 999999
                ? "na" : Integer.toString(total - pre);
        return "wired138 stage=" + stage + (start == null ? " base=attach" : " base=start")
            + " arm_ms=" + ms(arm, base) + " read_ms=" + ms(entry, base)
            + " q_ms=" + ms(queue, base) + " raw_ms=" + ms(data, base)
            + " ntb_ms=" + ms(block, base) + " wait=" + waits + " zero=" + zeros
            + " chunks=" + chunks + " tx_pre=" + before + " tx_post=" + after
            + " last_ms=" + ms(latest, base);
    }
}
