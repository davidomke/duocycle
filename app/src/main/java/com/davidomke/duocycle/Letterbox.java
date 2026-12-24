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
 * is not cropped.
 *
 * v0.3.23: low detail alone is NOT enough. A bright subject centred
 * in a dark scene (original-Xbox green orb on near-black, found
 * 2026-12-24) has genuinely empty bars with no sharp run to veto,
 * yet trimming crops the scene. So each bar must also carry
 * POSITIVE evidence it is baked padding:
 *   (a) solid near-black / near-white uniform fill, or
 *   (b) blurred fill: the bar's mean colour matches the band's
 *       mean colour (or the band's nearest edge strip, for
 *       edge-replicate fill) in hue direction, at 0.35x..1.25x
 *       magnitude — blurred fill is derived from the same picture,
 *       possibly darkened, so its mean tracks the picture's mean.
 * The Xbox bars measured mean RGB ~(9,31,5)/(13,38,9) against a
 * band mean of ~(136,175,37): magnitude ratio ~0.15, far below any
 * darkened-blur factor, and lum std 13-33, far from solid. Dark
 * scene background around a bright subject therefore never trims.
 * Pure logic on a packed-RGB array: unit-testable.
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
    /** v0.3.23 positive evidence (a): solid fill. Mean luminance at
     *  most SOLID_BLACK_MAX (or at least SOLID_WHITE_MIN) with lum
     *  std at most SOLID_MAX_STD. JPEG solid bars at tiny-decode
     *  scale sit within a few levels of pure; scene background
     *  (Xbox orb) measured mean 16-27 with std 13-33. */
    static final float SOLID_BLACK_MAX = 16f;
    static final float SOLID_WHITE_MIN = 240f;
    static final float SOLID_MAX_STD = 6f;
    /** v0.3.23 positive evidence (b): blurred fill. Bar mean-colour
     *  magnitude must be BLUR_MIN_RATIO..BLUR_MAX_RATIO of the band
     *  (or nearest edge strip) mean magnitude, with cosine
     *  similarity at least BLUR_MIN_COSINE. Darkened blurred fill
     *  is typically 0.5x-1.0x; dark scene background around a
     *  bright subject measured ~0.15x. */
    static final float BLUR_MIN_RATIO = 0.35f;
    static final float BLUR_MAX_RATIO = 1.25f;
    static final float BLUR_MIN_COSINE = 0.90f;
    /** Reference mean too dark to judge hue/ratio against. */
    static final float BLUR_MIN_REF_MAG = 30f;

    /**
     * Returns {topPermille, bottomPermille} — the sharp band's top and
     * bottom edges as permille of image height — or null when no
     * baked letterbox is confidently present. px is row-major packed
     * ARGB (alpha ignored), length w*h.
     */
    public static int[] detectBandRgb(int[] px, int w, int h) {
        if (px == null || w < 16 || h < 32 || (long) w * h > px.length) return null;
        int[] lum = new int[w * h];
        for (int i = 0; i < lum.length; i++) {
            int c = px[i];
            lum[i] = (((c >> 16) & 0xff) * 299 + ((c >> 8) & 0xff) * 587
                    + (c & 0xff) * 114) / 1000;
        }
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
        // v0.3.23: positive evidence per bar (see class doc). Low
        // detail alone also describes dark scene background around
        // a bright subject, which must never be trimmed.
        int strip = Math.max(2, bandH / 10);
        double[] bandCol = meanColor(px, w, bestTop, bestBottom);
        double[] topEdge = meanColor(px, w, bestTop, bestTop + strip - 1);
        double[] botEdge = meanColor(px, w, bestBottom - strip + 1, bestBottom);
        if (!barEvidence(px, lum, w, 0, bestTop - 1, bandCol, topEdge)) return null;
        if (!barEvidence(px, lum, w, bestBottom + 1, h - 1, bandCol, botEdge)) return null;
        return new int[]{bestTop * 1000 / h, (bestBottom + 1) * 1000 / h};
    }

    /** Luminance-only entry (gray RGB): kept for tests/callers
     *  without colour. Hue evidence degenerates to magnitude
     *  ratio, which still separates blurred fill from dark scene
     *  background around a bright subject. */
    public static int[] detectBand(int[] lum, int w, int h) {
        if (lum == null || w < 16 || h < 32 || (long) w * h > lum.length) return null;
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) {
            int v = Math.max(0, Math.min(255, lum[i]));
            px[i] = (v << 16) | (v << 8) | v;
        }
        return detectBandRgb(px, w, h);
    }

    /** One bar carries baked-padding evidence: solid near-black /
     *  near-white uniform fill, or blurred fill whose mean colour
     *  tracks the band mean or nearest band edge strip. */
    private static boolean barEvidence(int[] px, int[] lum, int w,
                                       int from, int to,
                                       double[] bandCol, double[] edgeCol) {
        if (to < from) return false;
        double sum = 0, sq = 0;
        int n = 0;
        for (int y = from; y <= to; y++) {
            int base = y * w;
            for (int x = 0; x < w; x++) {
                double v = lum[base + x];
                sum += v; sq += v * v; n++;
            }
        }
        double mean = sum / n;
        double std = Math.sqrt(Math.max(0, sq / n - mean * mean));
        if ((mean <= SOLID_BLACK_MAX || mean >= SOLID_WHITE_MIN)
                && std <= SOLID_MAX_STD) return true;
        double[] barCol = meanColor(px, w, from, to);
        return blurredMatch(barCol, bandCol) || blurredMatch(barCol, edgeCol);
    }

    private static boolean blurredMatch(double[] bar, double[] ref) {
        double barMag = Math.sqrt(bar[0] * bar[0] + bar[1] * bar[1] + bar[2] * bar[2]);
        double refMag = Math.sqrt(ref[0] * ref[0] + ref[1] * ref[1] + ref[2] * ref[2]);
        if (refMag < BLUR_MIN_REF_MAG || barMag <= 0) return false;
        double ratio = barMag / refMag;
        if (ratio < BLUR_MIN_RATIO || ratio > BLUR_MAX_RATIO) return false;
        double cosine = (bar[0] * ref[0] + bar[1] * ref[1] + bar[2] * ref[2])
                / (barMag * refMag);
        return cosine >= BLUR_MIN_COSINE;
    }

    private static double[] meanColor(int[] px, int w, int from, int to) {
        double r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = from; y <= to; y++) {
            int base = y * w;
            for (int x = 0; x < w; x++) {
                int c = px[base + x];
                r += (c >> 16) & 0xff; g += (c >> 8) & 0xff; b += c & 0xff; n++;
            }
        }
        return new double[]{r / n, g / n, b / n};
    }

    private static float mean(float[] a, int from, int to) {
        if (to < from) return 0f;
        float s = 0;
        for (int i = from; i <= to; i++) s += a[i];
        return s / (to - from + 1);
    }
}
