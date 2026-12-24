import com.davidomke.duocycle.Backdrop;

/** Adaptive backdrop colour math (v0.3.24). */
public class BackdropTest {
    static int checks = 0;
    static void ok(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError(msg);
    }
    static int rgb(int r, int g, int b) { return (r << 16) | (g << 8) | b; }

    public static void main(String[] args) {
        // White product-shot background: backdrop stays light, seam gone.
        int[] white = Backdrop.stops(rgb(250, 250, 248));
        ok(Backdrop.luminance(white[0]) > 0.78f, "white top stop light");
        ok(Backdrop.luminance(white[2]) > 0.55f, "white bottom stop still light");
        ok(Backdrop.luminance(white[0]) > Backdrop.luminance(white[2]),
                "stops deepen downward");

        // Black background: lands near the dark identity gradient.
        int[] black = Backdrop.stops(rgb(5, 5, 8));
        ok(Backdrop.luminance(black[0]) < 0.35f, "black top stop dark");
        ok(Backdrop.luminance(black[2]) < 0.30f, "black bottom stop dark");

        // Saturated red: desaturated + blended, not a red wall.
        int[] red = Backdrop.stops(rgb(230, 20, 20));
        int r = (red[0] >> 16) & 0xff, g = (red[0] >> 8) & 0xff;
        ok(r < 200 && r - g < 110, "red backdrop tamed r=" + r + " g=" + g);

        // Mid grey sits between white and black cases.
        int[] grey = Backdrop.stops(rgb(128, 128, 128));
        ok(Backdrop.luminance(grey[0]) > Backdrop.luminance(black[0])
                && Backdrop.luminance(grey[0]) < Backdrop.luminance(white[0]),
                "grey between black and white");

        // Edge mean: white border with a dark subject touching one edge.
        int[] border = new int[100];
        java.util.Arrays.fill(border, 0xffffffff);
        for (int i = 0; i < 15; i++) border[i] = 0xff202028;
        int mean = Backdrop.edgeMean(border);
        ok(Backdrop.luminance(mean) > 0.9f,
                "subject on edge does not drag mean: " + Backdrop.hex(mean));
        ok(Backdrop.edgeMean(null) == -1 && Backdrop.edgeMean(new int[0]) == -1,
                "no samples -> -1");

        // Collage average + hex label.
        ok(Backdrop.average(-1, rgb(10, 20, 30)) == rgb(10, 20, 30),
                "average with missing side");
        ok("#FAFAF8".equals(Backdrop.hex(rgb(250, 250, 248))), "hex format");

        System.out.println("BackdropTest OK (" + checks + " checks)");
    }
}
