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

        ok(Letterbox.detectBand(null, 192, 416) == null, "null safe");
        ok(Letterbox.detectBand(new int[10], 192, 416) == null, "short array safe");

        System.out.println("LetterboxTest OK (" + checks + " checks)");
    }
}
