import com.davidomke.duocycle.Letterbox;
import java.util.Random;

/** Desktop-JVM checks for baked-letterbox detection (v0.3.12).
 *  Regression: a wide picture baked into a portrait canvas with
 *  blurred bars (the Doctor Aphra screenshot) must be detected so
 *  Portrait fit Top/Collage can crop to the band; ordinary portrait
 *  photos must not be cropped. */
public class LetterboxTest {
    static int checks = 0;
    static void ok(boolean c, String name) {
        checks++;
        if (!c) throw new AssertionError("FAIL: " + name);
    }

    /** w x h canvas: smooth gradient bars, noisy sharp band top..bottom. */
    static int[] canvas(int w, int h, int bandTop, int bandBottom, long seed) {
        int[] lum = new int[w * h];
        Random r = new Random(seed);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (y >= bandTop && y <= bandBottom) {
                    lum[y * w + x] = 40 + r.nextInt(180); // sharp detail
                } else {
                    // blurred bar: slow horizontal+vertical gradient
                    lum[y * w + x] = 60 + (x * 30 / w) + (y * 20 / h);
                }
            }
        }
        return lum;
    }

    /** Figure on solid dark backdrop: smooth background, sharp
     *  head/eyes (~10-19%), sharp torso with bright emblem
     *  (~25-55%), smooth dark legs, sharp feet (~86-93%). */
    static int[] figureOnSolid(int w, int h) {
        int[] lum = new int[w * h];
        Random r = new Random(11);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = 55 + (y * 15 / h); // solid backdrop gradient
                boolean body = x >= w * 30 / 100 && x < w * 72 / 100;
                if (body && y >= h * 10 / 100 && y < h * 20 / 100)
                    v = 30 + r.nextInt(160);        // head + eyes
                else if (body && y >= h * 25 / 100 && y < h * 56 / 100)
                    v = 20 + r.nextInt(220);        // torso + emblem
                else if (body && y >= h * 56 / 100 && y < h * 86 / 100)
                    v = 35 + (x * 10 / w);          // smooth dark legs
                else if (body && y >= h * 86 / 100 && y < h * 94 / 100)
                    v = 30 + r.nextInt(140);        // feet
                lum[y * w + x] = v;
            }
        }
        return lum;
    }

    static int rgb(int r, int g, int b) {
        return (Math.max(0, Math.min(255, r)) << 16)
                | (Math.max(0, Math.min(255, g)) << 8)
                | Math.max(0, Math.min(255, b));
    }

    /** Colour canvas: smooth bars of barRgb (slight gradient),
     *  noisy sharp band centred on bandRgb. */
    static int[] colorCanvas(int w, int h, int bandTop, int bandBottom,
                             int[] barRgb, int[] bandRgb, int noise, long seed) {
        int[] px = new int[w * h];
        Random r = new Random(seed);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (y >= bandTop && y <= bandBottom) {
                    px[y * w + x] = rgb(
                            bandRgb[0] + r.nextInt(noise) - noise / 2,
                            bandRgb[1] + r.nextInt(noise) - noise / 2,
                            bandRgb[2] + r.nextInt(noise) - noise / 2);
                } else {
                    int d = (x * 12 / w) + (y * 8 / h) - 10;
                    px[y * w + x] = rgb(barRgb[0] + d, barRgb[1] + d, barRgb[2] + d);
                }
            }
        }
        return px;
    }

    public static void main(String[] args) {
        // Screenshot shape: band ~37%..64% of a portrait canvas.
        int[] band = Letterbox.detectBand(canvas(192, 416, 154, 266, 1), 192, 416);
        ok(band != null, "baked blurred bars detected");
        ok(Math.abs(band[0] - 370) <= 25, "band top ~370 permille, got " + band[0]);
        ok(Math.abs(band[1] - 642) <= 25, "band bottom ~642 permille, got " + band[1]);

        // Solid black bars.
        int[] solid = canvas(192, 416, 140, 276, 2);
        for (int y = 0; y < 416; y++)
            if (y < 140 || y > 276)
                for (int x = 0; x < 192; x++) solid[y * 192 + x] = 0;
        ok(Letterbox.detectBand(solid, 192, 416) != null, "solid bars detected");

        // Ordinary portrait photo: detail everywhere -> no crop.
        ok(Letterbox.detectBand(canvas(192, 416, 0, 415, 3), 192, 416) == null,
                "full-detail portrait untouched");

        // Sky on top only, detail below -> one-sided, no crop.
        ok(Letterbox.detectBand(canvas(192, 416, 120, 415, 4), 192, 416) == null,
                "one-sided plain area untouched");

        // Uniformly soft/blurred image -> no invented band.
        ok(Letterbox.detectBand(canvas(192, 416, -1, -1, 5), 192, 416) == null,
                "all-soft image untouched");

        // Small baked bars (v0.3.19, Mario pattern ~8% + ~5%):
        // detected so the band can smart-zoom to fill the screen.
        int[] small = Letterbox.detectBand(canvas(192, 416, 33, 395, 6), 192, 416);
        ok(small != null, "small baked bars detected");
        ok(Math.abs(small[0] - 79) <= 25, "small band top ~79, got " + small[0]);

        // Bars under 3% each: still not letterbox.
        ok(Letterbox.detectBand(canvas(192, 416, 8, 408, 7), 192, 416) == null,
                "sub-3% bars untouched");

        // v0.3.22 regression: full-body figure on a solid backdrop
        // (symbiote Spider-Man). Head/eyes and feet are sharp runs
        // in the supposed "bars", torso is the longest run, legs are
        // smooth dark. Must NOT trim head and legs.
        ok(Letterbox.detectBand(figureOnSolid(128, 256), 128, 256) == null,
                "figure on solid backdrop untouched");

        // Sharp content inside a bar (watermark/text/scene) vetoes.
        int[] marked = canvas(192, 416, 154, 266, 8);
        Random mr = new Random(9);
        for (int y = 40; y < 70; y++)
            for (int x = 60; x < 132; x++)
                marked[y * 192 + x] = 40 + mr.nextInt(180);
        ok(Letterbox.detectBand(marked, 192, 416) == null,
                "sharp run inside bar vetoes trim");

        // v0.3.23 regression: bright subject centred in a dark scene
        // (original-Xbox green orb on near-black). Bars are truly
        // empty dark background — no sharp run to veto — but their
        // mean colour is ~0.15x the band's and lum std is high, so
        // there is no baked-padding evidence. Must NOT trim.
        ok(Letterbox.detectBandRgb(colorCanvas(128, 256, 70, 175,
                        new int[]{8, 32, 6}, new int[]{120, 185, 35}, 160, 21),
                        128, 256) == null,
                "bright orb on dark scene untouched");

        // Same shape, bars a touch brighter/greener: still scene.
        ok(Letterbox.detectBandRgb(colorCanvas(128, 256, 60, 185,
                        new int[]{14, 44, 12}, new int[]{135, 175, 37}, 170, 22),
                        128, 256) == null,
                "dark green scene background untouched");

        // Doctor Aphra shape in colour: blurred fill darkened to
        // ~0.55x the band mean, same hue direction -> trims.
        int[] aphra = Letterbox.detectBandRgb(colorCanvas(192, 416, 154, 266,
                new int[]{50, 77, 88}, new int[]{90, 140, 160}, 180, 23), 192, 416);
        ok(aphra != null, "darkened blurred fill detected");
        ok(Math.abs(aphra[0] - 370) <= 25, "aphra band top ~370, got " + aphra[0]);

        // Blurred fill at full strength (mean == band mean) -> trims.
        ok(Letterbox.detectBandRgb(colorCanvas(192, 416, 154, 266,
                        new int[]{90, 140, 160}, new int[]{90, 140, 160}, 180, 24),
                        192, 416) != null,
                "full-strength blurred fill detected");

        // Mario small bars in colour: small green blurred bars whose
        // mean tracks the green pattern band -> trims (smart-zoom).
        ok(Letterbox.detectBandRgb(colorCanvas(192, 416, 33, 395,
                        new int[]{70, 150, 60}, new int[]{85, 170, 70}, 150, 25),
                        192, 416) != null,
                "small coloured blurred bars detected");

        // Solid white bars -> trims.
        int[] white = canvas(192, 416, 140, 276, 26);
        for (int y = 0; y < 416; y++)
            if (y < 140 || y > 276)
                for (int x = 0; x < 192; x++) white[y * 192 + x] = 255;
        ok(Letterbox.detectBand(white, 192, 416) != null, "solid white bars detected");

        // Edge-replicate fill: top bar matches the band's bright top
        // strip, not the (darker, bluer) band mean -> trims.
        int[] edge = new int[192 * 416];
        Random er = new Random(27);
        for (int y = 0; y < 416; y++) {
            for (int x = 0; x < 192; x++) {
                if (y < 140) edge[y * 192 + x] = rgb(168, 168, 168);
                else if (y <= 152) edge[y * 192 + x] = rgb(
                        180 + er.nextInt(60) - 30, 180 + er.nextInt(60) - 30,
                        180 + er.nextInt(60) - 30);
                else if (y <= 276) edge[y * 192 + x] = rgb(
                        40 + er.nextInt(80) - 40, 40 + er.nextInt(80) - 40,
                        90 + er.nextInt(80) - 40);
                else edge[y * 192 + x] = rgb(40, 40, 90);
            }
        }
        ok(Letterbox.detectBandRgb(edge, 192, 416) != null,
                "edge-replicate fill detected");

        // Fill darkened past evidence (~0.2x band mean): too weak to
        // call baked padding -> no trim (safe direction).
        ok(Letterbox.detectBandRgb(colorCanvas(192, 416, 154, 266,
                        new int[]{18, 28, 32}, new int[]{90, 140, 160}, 180, 28),
                        192, 416) == null,
                "over-darkened fill untouched");

        ok(Letterbox.detectBand(null, 192, 416) == null, "null safe");
        ok(Letterbox.detectBandRgb(null, 192, 416) == null, "rgb null safe");
        ok(Letterbox.detectBand(new int[10], 192, 416) == null, "short array safe");

        System.out.println("LetterboxTest OK (" + checks + " checks)");
    }
}
