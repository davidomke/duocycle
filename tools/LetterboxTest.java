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

        // Tiny bars (<10% each) are not letterbox.
        ok(Letterbox.detectBand(canvas(192, 416, 20, 396, 6), 192, 416) == null,
                "tiny bars untouched");

        // Band too tall (portrait subject between small-ish bars).
        ok(Letterbox.detectBand(canvas(192, 416, 46, 370, 7), 192, 416) == null,
                "tall band untouched");

        ok(Letterbox.detectBand(null, 192, 416) == null, "null safe");
        ok(Letterbox.detectBand(new int[10], 192, 416) == null, "short array safe");

        System.out.println("LetterboxTest OK (" + checks + " checks)");
    }
}
