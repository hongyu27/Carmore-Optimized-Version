package com.carmore.app;

/** Bounded PCM scheduling decisions for the existing Direct media refill path only. */
public final class Music139 {
    private Music139() {}

    // 0 keeps the original decision. 1 uses the original bounded refill gate at
    // first play. 2 releases a nearly full refill after a short quiet interval.
    // No state is shared between songs, transports or renderers.
    public static int policy(int type, int buffered, int first, int target, int bytesPerSecond,
                             long worstGapMs, int underruns) {
        if (type != 102 || first <= 0 || bytesPerSecond <= 0 || underruns < 0
                || buffered < first || buffered >= target || worstGapMs < 0) return 0;
        long rate = bytesPerSecond;
        // Do not alter short vendor tracks or user presets above our normal range.
        if (1000L * target < 900L * rate || 1000L * first > 500L * rate) return 0;
        long available = buffered * 1000L;
        if (underruns == 0) {
            // The ordinary 400 ms burst pattern should start at its normal threshold.
            // Only protect a start that already saw a gap longer than the reserve.
            if (worstGapMs <= 500) return 0;
            long wantedMs = Math.min(790L, worstGapMs) + 60L;
            return available < wantedMs * rate ? 1 : 0;
        }
        // The caller has checked that the compressed queue is empty. Do not
        // wait for a whole extra burst when we already cover the recent gap.
        // No history after a stats reset, or very long gap: use the original gate.
        if (worstGapMs == 0 || worstGapMs > 860) return 0;
        long safeMs = Math.max(780L, worstGapMs + 32L);
        return available >= safeMs * rate ? 2 : 0;
    }
}
