package com.davidomke.duocycle;

/**
 * Adaptive backdrop colour math (v0.3.24).
 *
 * Top/Collage contain layouts paint the spare screen with a fixed
 * teal-to-purple gradient. Behind a dark photo that reads as
 * intentional; behind a white-background product shot (Disney
 * Infinity Tonto, 2026-12-24) it is a hard seam halfway down the
 * phone. Universal fix: derive the backdrop gradient from the
 * picture's own border colour, blended toward the teal-purple
 * identity. Light pictures get a light backdrop that continues
 * their background; dark pictures stay near the identity gradient.
 *
 * Pure math on packed RGB ints (no Android types) so it is
 * unit-testable on the desktop JVM. The caller samples border
 * pixels from the decoded bitmap and passes them to edgeMean.
 */
public final class Backdrop {
    private Backdrop() {}

    // Identity stops, mirroring Img.GRADIENT_STOPS.
    static final int TEAL = rgb(0, 96, 102);
    static final int TEAL_BLUE = rgb(16, 58, 104);
    static final int PURPLE = rgb(66, 30, 124);

    static int rgb(int r, int g, int b) {
        return (r << 16) | (g << 8) | b;
    }

    /** Mean of border pixels (packed ARGB or RGB; alpha ignored).
     *  Returns -1 when there are no samples. Median-ish robustness:
     *  samples far from the per-channel median are dropped before
     *  averaging, so a subject touching one edge does not drag the
     *  backdrop colour away from the actual background. */
    public static int edgeMean(int[] samples) {
        if (samples == null || samples.length == 0) return -1;
        int n = samples.length;
        int[] rs = new int[n], gs = new int[n], bs = new int[n];
        for (int i = 0; i < n; i++) {
            rs[i] = (samples[i] >> 16) & 0xff;
            gs[i] = (samples[i] >> 8) & 0xff;
            bs[i] = samples[i] & 0xff;
        }
        int mr = median(rs), mg = median(gs), mb = median(bs);
        long sr = 0, sg = 0, sb = 0;
        int kept = 0;
        for (int i = 0; i < n; i++) {
            int dr = rs[i] - mr, dg = gs[i] - mg, db = bs[i] - mb;
            if (dr * dr + dg * dg + db * db > 90 * 90) continue;
            sr += rs[i]; sg += gs[i]; sb += bs[i]; kept++;
        }
        if (kept == 0) return rgb(mr, mg, mb);
        return rgb((int) (sr / kept), (int) (sg / kept), (int) (sb / kept));
    }

    private static int median(int[] v) {
        int[] s = v.clone();
        java.util.Arrays.sort(s);
        return s[s.length / 2];
    }

    /** Relative luminance 0..1 (Rec. 601). */
    public static float luminance(int rgb) {
        return (0.299f * ((rgb >> 16) & 0xff)
                + 0.587f * ((rgb >> 8) & 0xff)
                + 0.114f * (rgb & 0xff)) / 255f;
    }

    static int blend(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xff) * (1 - t) + ((b >> 16) & 0xff) * t);
        int g = Math.round(((a >> 8) & 0xff) * (1 - t) + ((b >> 8) & 0xff) * t);
        int bl = Math.round((a & 0xff) * (1 - t) + (b & 0xff) * t);
        return rgb(r, g, bl);
    }

    /**
     * Three gradient stops derived from the picture's border colour.
     * The edge colour is desaturated 35% toward its own luminance
     * (a saturated red backdrop would fight the picture), then each
     * stop blends toward the identity colour. Identity weight grows
     * as the picture gets darker: a white background keeps ~88% of
     * its lightness at the top stop so the panel seam disappears,
     * while a black background lands close to the identity gradient.
     * Stops deepen top to bottom (teal, teal-blue, purple) so spare
     * screen still reads as DuoCycle, not flat fill.
     */
    public static int[] stops(int edgeRgb) {
        float lum = luminance(edgeRgb);
        int grey = Math.round(lum * 255f);
        int base = blend(edgeRgb, rgb(grey, grey, grey), 0.35f);
        // Identity weight at the top stop: 0.12 for white, 0.80 black.
        float wTop = 0.80f - 0.68f * lum;
        float wMid = Math.min(0.92f, wTop + 0.14f);
        float wBot = Math.min(0.97f, wTop + 0.28f);
        return new int[]{
                blend(base, TEAL, wTop),
                blend(base, TEAL_BLUE, wMid),
                blend(base, PURPLE, wBot),
        };
    }

    /** Average of two edge colours (collage main + partner). */
    public static int average(int a, int b) {
        if (a < 0) return b;
        if (b < 0) return a;
        return blend(a, b, 0.5f);
    }

    public static String hex(int rgb) {
        return String.format(java.util.Locale.US, "#%06X", rgb & 0xffffff);
    }
}
