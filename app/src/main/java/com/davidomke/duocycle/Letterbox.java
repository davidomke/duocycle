package com.davidomke.duocycle;

import java.util.Arrays;

/**
 * Baked-in letterbox detection (v0.3.12).
 *
 * Many downloaded "wallpapers" are a wide picture pasted into a tall
 * portrait canvas with blurred/solid bars above and below, baked into
 * the file. Such a file IS portrait, so Portrait fit's aspect check
 * (correctly) says it fills the screen and Top/Collage never engage —
 * the user just sees the band + blurred fill in every mode, which
 * reads as "Portrait fit is broken".
 *
 * Detection is by row detail: the sharp picture band has strong
 * horizontal detail; blurred or solid bars have almost none. We only
 * call it letterboxed when BOTH bars are substantial, both are much
 * lower-detail than the band, and the band itself is wide — so an
 * ordinary portrait photo (sky, bokeh, plain backdrop on one side)
 * is not cropped. Pure logic on a luminance array: unit-testable.
 */
public final class Letterbox {
    private Letterbox() {}

    /** Each bar must be at least this fraction of image height. */
    static final float MIN_BAR_FRAC = 0.10f;
    /** Band must be at most this fraction of image height. */
    static final float MAX_BAND_FRAC = 0.72f;
    /** Small-bars case (v0.3.19): a near-full picture with small
     *  baked blurred bars (Mario pattern screenshot, ~8% + ~5%).
     *  Each bar at least this, total bars at most SMALL_MAX_TOTAL,
     *  and a stricter detail ratio, since a true portrait photo's
     *  soft sky/foreground must not be trimmed on weaker evidence.
     *  The trimmed band then smart-zooms to fill the screen. */
    static final float SMALL_MIN_BAR_FRAC = 0.03f;
    static final float SMALL_MAX_TOTAL_FRAC = 0.22f;
    static final float SMALL_BAR_DETAIL_RATIO = 0.25f;
    /** Bar mean detail must be below this fraction of band mean.
     *  v0.3.22: tightened 0.35 -> 0.20. True baked bars are blurred
     *  or solid, so at tiny-decode scale their detail is near zero
     *  (Doctor Aphra bars ~3% of band). A full-body figure on a
     *  solid backdrop (symbiote Spider-Man, 2026-12-24) has head
     *  and legs in the "bars" at ~27-44% of torso detail — scene
     *  background, not padding — and must not be trimmed. */
    static final float BAR_DETAIL_RATIO = 0.20f;
    /** v0.3.22: a second sharp run outside the band at least this
     *  fraction of height (min 4 rows) vetoes detection. Blurred
     *  bars contain no sharp run; a figure's head/eyes and feet
     *  are sharp runs separated from the torso band by low-detail
     *  neck/legs. Rejecting is the safe direction: no trim. */
    static final float OUTSIDE_RUN_FRAC = 0.02f;
    /** Band (width / band height) must be at least this wide. */
    static final float MIN_BAND_ASPECT = 0.85f;

    /**
     * Returns {topPermille, bottomPermille} — the sharp band's top and
     * bottom edges as permille of image height — or null when no
     * baked letterbox is confidently present. lum is row-major
     * luminance 0..255, length w*h.
     */
    public static int[] detectBand(int[] lum, int w, int h) {
        if (lum == null || w < 16 || h < 32 || (long) w * h > lum.length) return null;
        float[] detail = new float[h];
        for (int y = 0; y < h; y++) {
            long sum = 0;
            int base = y * w;
            for (int x = 1; x < w; x++) sum += Math.abs(lum[base + x] - lum[base + x - 1]);
            detail[y] = (float) sum / (w - 1);
        }
        // Smooth over 3 rows so single noisy/quiet rows don't split runs.
        float[] sm = new float[h];
        for (int y = 0; y < h; y++) {
            float a = detail[Math.max(0, y - 1)], b = detail[y],
                    c = detail[Math.min(h - 1, y + 1)];
            sm[y] = (a + b + c) / 3f;
        }
        float[] sorted = sm.clone();
        Arrays.sort(sorted);
        float p90 = sorted[(int) (0.90f * (h - 1))];
        // Sharp rows: well above blur-level detail. The absolute floor
        // keeps a uniformly soft image from inventing a band.
        float thresh = Math.max(1.6f, 0.30f * p90);
        int gapTol = Math.max(2, h / 50);
        int bestTop = -1, bestBottom = -1, runTop = -1, lastSharp = -1;
        // v0.3.22: remember every sharp run, not just the longest.
        // Sharp content in a supposed bar (a figure's head, feet)
        // means the "bar" is scene, and trimming would crop it.
        java.util.List<int[]> runs = new java.util.ArrayList<>();
        for (int y = 0; y < h; y++) {
            if (sm[y] >= thresh) {
                if (runTop < 0) runTop = y;
                lastSharp = y;
            } else if (runTop >= 0 && y - lastSharp > gapTol) {
                runs.add(new int[]{runTop, lastSharp});
                if (bestTop < 0 || lastSharp - runTop > bestBottom - bestTop) {
                    bestTop = runTop; bestBottom = lastSharp;
                }
                runTop = -1; lastSharp = -1;
            }
        }
        if (runTop >= 0) {
            runs.add(new int[]{runTop, lastSharp});
            if (bestTop < 0 || lastSharp - runTop > bestBottom - bestTop) {
                bestTop = runTop; bestBottom = lastSharp;
            }
        }
        if (bestTop < 0) return null;
        int minOutsideRun = Math.max(4, (int) Math.ceil(h * OUTSIDE_RUN_FRAC));
        for (int[] run : runs) {
            if (run[0] == bestTop && run[1] == bestBottom) continue;
            if (run[1] - run[0] + 1 >= minOutsideRun) return null;
        }
        int bandH = bestBottom - bestTop + 1;
        int topBar = bestTop, bottomBar = h - 1 - bestBottom;
        boolean bigBars = topBar >= h * MIN_BAR_FRAC
                && bottomBar >= h * MIN_BAR_FRAC
                && bandH <= h * MAX_BAND_FRAC;
        boolean smallBars = topBar >= h * SMALL_MIN_BAR_FRAC
                && bottomBar >= h * SMALL_MIN_BAR_FRAC
                && (topBar + bottomBar) <= h * SMALL_MAX_TOTAL_FRAC
                && bandH > h * MAX_BAND_FRAC;
        if (!bigBars && !smallBars) return null;
        if (bigBars && (float) w / bandH < MIN_BAND_ASPECT) return null;
        float bandMean = mean(sm, bestTop, bestBottom);
        if (bandMean < 2.0f) return null;
        float ratio = smallBars && !bigBars
                ? SMALL_BAR_DETAIL_RATIO : BAR_DETAIL_RATIO;
        if (mean(sm, 0, bestTop - 1) > bandMean * ratio) return null;
        if (mean(sm, bestBottom + 1, h - 1) > bandMean * ratio) return null;
        return new int[]{bestTop * 1000 / h, (bestBottom + 1) * 1000 / h};
    }

    private static float mean(float[] a, int from, int to) {
        if (to < from) return 0f;
        float s = 0;
        for (int i = from; i <= to; i++) s += a[i];
        return s / (to - from + 1);
    }
}
