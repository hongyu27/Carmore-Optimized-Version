package com.carmore.carlife;

/** Select only from the protocol table passed by 116. Called once per encoder request. */
public final class CarLifeProfiles {
    private CarLifeProfiles() {}

    public static int[] choose(int width, int height, int tier, int[][] table) {
        if (width <= 0 || height <= 0 || table == null) return null;
        long limit = tier == 2 ? Long.MAX_VALUE : tier == 0 ? 420000 : 950000;
        double best = Double.POSITIVE_INFINITY;
        int[] selected = null;
        for (int[] p : table) {
            if (p == null || p.length < 2 || p[0] <= 0 || p[1] <= 0 ||
                    (long) p[0] * p[1] > limit) continue;
            double sx = (double) width / p[0];
            double sy = (double) height / p[1];
            double fit = Math.min(sx, sy);
            // Prefer retaining screen area. For closely matching shapes select
            // the least resampling of the visible image, not of the black bars.
            double unused = 1 - fit / Math.max(sx, sy);
            double mismatch = 1 - Math.min(fit, 1 / fit);
            double score = 4 * unused + mismatch;
            if (score < best || (score == best && selected != null &&
                    (long) p[0] * p[1] < (long) selected[0] * selected[1])) {
                best = score;
                selected = p;
            }
        }
        return selected == null ? null : new int[]{selected[0], selected[1]};
    }
}
