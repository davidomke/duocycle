package com.davidomke.duocycle;

/**
 * Pure colour-harmony scoring for the collage fallback (v0.3.17).
 *
 * When no picture matches the current one by filename/subfolder, the
 * old fallback took the next wide file in line — Rosalina galaxy art
 * over a Relient K band photo. Now the fallback scores nearby
 * suitable pictures by visual harmony with the current one: similar
 * hue family (or a complementary hue) and similar brightness read
 * as a deliberate pairing instead of an accident.
 *
 * A Profile is summarised from a tiny decode's pixels: saturation-
 * weighted mean hue (so a mostly-grey photo with a purple subject
 * still reads purple), mean saturation and mean brightness. Grey /
 * near-achromatic pictures get hue -1 and score neutrally on hue —
 * brightness similarity decides. No Android types here so the math
 * is unit-testable on the desktop JVM.
 */
public final class ColorHarmony {
    private ColorHarmony() {}

    public static final class Profile {
        /** Mean hue 0..359, or -1 when effectively achromatic. */
        public final int hue;
        /** Mean saturation 0..1. */
        public final float saturation;
        /** Mean brightness (HSV value) 0..1. */
        public final float brightness;
        Profile(int hue, float saturation, float brightness) {
            this.hue = hue;
            this.saturation = saturation;
            this.brightness = brightness;
        }
    }

    /** Summarise packed ARGB pixels; null when no usable pixels. */
    public static Profile summarize(int[] argb) {
        if (argb == null || argb.length == 0) return null;
        double hueX = 0, hueY = 0, hueW = 0;
        double satSum = 0, valSum = 0;
        int n = 0;
        for (int c : argb) {
            float r = ((c >> 16) & 0xff) / 255f;
            float g = ((c >> 8) & 0xff) / 255f;
            float b = (c & 0xff) / 255f;
            float max = Math.max(r, Math.max(g, b));
            float min = Math.min(r, Math.min(g, b));
            float delta = max - min;
            float sat = max <= 0f ? 0f : delta / max;
            satSum += sat;
            valSum += max;
            n++;
            if (delta > 0.02f && sat > 0.08f) {
                float hue;
                if (max == r) {
                    hue = 60f * (((g - b) / delta) % 6f);
                } else if (max == g) {
                    hue = 60f * ((b - r) / delta + 2f);
                } else {
                    hue = 60f * ((r - g) / delta + 4f);
                }
                if (hue < 0) hue += 360f;
                // Weight by saturation x brightness: vivid subject
                // pixels speak louder than grey background.
                double w = sat * (0.25 + 0.75 * max);
                double rad = Math.toRadians(hue);
                hueX += Math.cos(rad) * w;
                hueY += Math.sin(rad) * w;
                hueW += w;
            }
        }
        if (n == 0) return null;
        float meanSat = (float) (satSum / n);
        float meanVal = (float) (valSum / n);
        int hue = -1;
        // Achromatic overall, or hues cancel out (rainbow): no hue.
        if (hueW > 0 && meanSat >= 0.10f) {
            double coherence = Math.hypot(hueX, hueY) / hueW;
            if (coherence >= 0.18) {
                double deg = Math.toDegrees(Math.atan2(hueY, hueX));
                if (deg < 0) deg += 360;
                hue = (int) Math.round(deg) % 360;
            }
        }
        return new Profile(hue, meanSat, meanVal);
    }

    /** Circular hue distance 0..180. */
    public static int hueDiff(int a, int b) {
        int d = Math.abs(a - b) % 360;
        return d > 180 ? 360 - d : d;
    }

    /**
     * Harmony 0..100. Similar hues score highest, complementary
     * hues (~180 apart) score well, the in-between clash zone
     * (~60-120 apart) scores lowest. Brightness similarity is the
     * second signal; saturation similarity a distant third.
     */
    public static int score(Profile a, Profile b) {
        if (a == null || b == null) return 0;
        double brightSim = 1.0 - Math.abs(a.brightness - b.brightness);
        boolean achromatic = a.hue < 0 || b.hue < 0;
        double satSim = achromatic ? 0.8
                : 1.0 - Math.abs(a.saturation - b.saturation);
        double hueScore;
        if (achromatic) {
            hueScore = 0.72; // achromatic pairs with anything, neutrally
        } else {
            double diff = Math.toRadians(hueDiff(a.hue, b.hue));
            double similar = Math.pow((Math.cos(diff) + 1) / 2, 2);
            double complement = Math.pow((Math.cos(diff - Math.PI) + 1) / 2, 4)
                    * 0.85;
            hueScore = Math.max(similar, complement);
        }
        double total = 0.55 * hueScore + 0.30 * brightSim + 0.15 * satSim;
        return (int) Math.round(100 * Math.max(0, Math.min(1, total)));
    }
}
