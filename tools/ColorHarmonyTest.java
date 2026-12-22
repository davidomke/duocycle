import com.davidomke.duocycle.ColorHarmony;

/** Desktop-JVM checks for collage colour harmony (v0.3.17). */
public class ColorHarmonyTest {
    static int checks = 0;

    static void ok(boolean cond, String what) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + what);
    }

    static int[] solid(int r, int g, int b, int n) {
        int[] px = new int[n];
        int c = 0xff000000 | (r << 16) | (g << 8) | b;
        for (int i = 0; i < n; i++) px[i] = c;
        return px;
    }

    static ColorHarmony.Profile profile(int r, int g, int b) {
        return ColorHarmony.summarize(solid(r, g, b, 64));
    }

    public static void main(String[] args) {
        // Summarize: solid purple reads purple hue, vivid, mid-dark.
        ColorHarmony.Profile purple = profile(90, 40, 160);
        ok(purple != null && purple.hue >= 250 && purple.hue <= 285,
                "purple hue detected, got " + (purple == null ? -99 : purple.hue));
        ok(purple.saturation > 0.5f, "purple saturation high");
        ok(purple.brightness > 0.5f && purple.brightness < 0.75f,
                "purple brightness mid");

        // Grey is achromatic: hue -1.
        ColorHarmony.Profile grey = profile(128, 128, 128);
        ok(grey.hue == -1, "grey achromatic");
        ok(grey.saturation < 0.05f, "grey saturation ~0");

        // Mostly grey with a vivid subject still finds the hue.
        int[] mixed = solid(140, 140, 140, 100);
        int[] subj = solid(40, 80, 200, 25);
        System.arraycopy(subj, 0, mixed, 0, 25);
        ColorHarmony.Profile mixedP = ColorHarmony.summarize(mixed);
        ok(mixedP.hue >= 200 && mixedP.hue <= 240,
                "blue subject hue through grey, got " + mixedP.hue);

        // Empty input -> null, score vs null -> 0.
        ok(ColorHarmony.summarize(null) == null, "null pixels");
        ok(ColorHarmony.summarize(new int[0]) == null, "empty pixels");
        ok(ColorHarmony.score(purple, null) == 0, "score null");

        // Hue distance wraps.
        ok(ColorHarmony.hueDiff(350, 10) == 20, "hueDiff wraps");
        ok(ColorHarmony.hueDiff(0, 180) == 180, "hueDiff complement");
        ok(ColorHarmony.hueDiff(90, 90) == 0, "hueDiff same");

        // Similar hues beat clash hues at equal brightness.
        ColorHarmony.Profile bluePurple = profile(60, 60, 180);
        ColorHarmony.Profile green = profile(40, 160, 60);
        int sim = ColorHarmony.score(purple, bluePurple);
        int clash = ColorHarmony.score(purple, green);
        ok(sim > clash + 15, "similar hue beats clash: " + sim + " vs " + clash);
        ok(sim >= 75, "similar hue scores high: " + sim);

        // Complementary (purple vs yellow-green ~90... use purple vs
        // yellow) beats the clash zone but not a true similar.
        ColorHarmony.Profile yellow = profile(200, 180, 40);
        int comp = ColorHarmony.score(purple, yellow);
        ok(comp > clash, "complement beats clash: " + comp + " vs " + clash);

        // Brightness matters: same hue, opposite brightness scores
        // below same hue, same brightness.
        ColorHarmony.Profile darkPurple = profile(30, 15, 55);
        ColorHarmony.Profile brightPurple = profile(170, 120, 240);
        ok(ColorHarmony.score(purple, brightPurple)
                        > ColorHarmony.score(brightPurple, darkPurple),
                "brightness similarity counts");

        // The reported case shape: deep purple galaxy art should
        // prefer a deep blue/purple picture over a bright beige
        // daylight photo at similar saturation.
        ColorHarmony.Profile galaxy = profile(45, 35, 110);
        ColorHarmony.Profile deepBlue = profile(30, 50, 120);
        ColorHarmony.Profile beigeDay = profile(205, 190, 165);
        ok(ColorHarmony.score(galaxy, deepBlue)
                        > ColorHarmony.score(galaxy, beigeDay) + 20,
                "galaxy prefers deep blue over beige daylight");

        // Achromatic partner is neutral, not terrible.
        int greyScore = ColorHarmony.score(purple, grey);
        ok(greyScore > clash, "grey neutral beats clash: " + greyScore);

        // Determinism.
        ok(ColorHarmony.score(purple, bluePurple) == sim, "deterministic");

        System.out.println("ColorHarmonyTest: " + checks + " checks OK");
    }
}
