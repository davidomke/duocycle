import com.davidomke.duocycle.WallpaperLayout;

/** Desktop-JVM tests for WallpaperLayout (v0.3.27 offset-aware draw). */
public class WallpaperLayoutTest {
    static int checks = 0;
    static void eq(String name, long got, long want) {
        checks++;
        if (got != want) throw new AssertionError(
                name + ": got " + got + " want " + want);
    }
    static void rect(String name, int[] r, int l, int t, int ri, int b) {
        eq(name + ".left", r[0], l); eq(name + ".top", r[1], t);
        eq(name + ".right", r[2], ri); eq(name + ".bottom", r[3], b);
    }
    static void covers(String name, int[] r, int w, int h) {
        checks++;
        if (r[0] > 0 || r[1] > 0 || r[2] < w || r[3] < h)
            throw new AssertionError(name + " does not cover canvas: "
                    + r[0] + "," + r[1] + "," + r[2] + "," + r[3]);
    }
    public static void main(String[] args) {
        // Visible window inside a scrolling (wider) surface.
        eq("visLeft offset0", WallpaperLayout.visibleLeft(2560, 1920, 0f), 0);
        eq("visLeft offset.5", WallpaperLayout.visibleLeft(2560, 1920, 0.5f), 320);
        eq("visLeft offset1", WallpaperLayout.visibleLeft(2560, 1920, 1f), 640);
        eq("visLeft clamp hi", WallpaperLayout.visibleLeft(2560, 1920, 2f), 640);
        eq("visLeft clamp lo", WallpaperLayout.visibleLeft(2560, 1920, -1f), 0);
        eq("visLeft NaN", WallpaperLayout.visibleLeft(2560, 1920, Float.NaN), 0);
        eq("visLeft exact", WallpaperLayout.visibleLeft(1920, 1920, 0.5f), 0);
        eq("visLeft invalid", WallpaperLayout.visibleLeft(1920, 0, 0.5f), 0);
        eq("visTop", WallpaperLayout.visibleTop(1440, 1080, 0.5f), 180);
        eq("visSize sane", WallpaperLayout.visibleSize(2560, 1920), 1920);
        eq("visSize invalid", WallpaperLayout.visibleSize(2560, 0), 2560);
        eq("visSize over", WallpaperLayout.visibleSize(1920, 2560), 1920);

        // Duo top, surface == display: classic centre-crop, 4:3 image
        // on 16:9 fills width, crops top/bottom symmetrically.
        rect("top exact", WallpaperLayout.coverRect(1280, 960, 1920, 1080, 960, 540),
                0, -180, 1920, 1260);
        // Duo bottom 4:3, square image: fills width, symmetric crop.
        rect("bottom exact", WallpaperLayout.coverRect(1000, 1000, 1280, 960, 640, 480),
                0, -160, 1280, 1120);
        // Scrolling surface 2560 wide, visible window at offset 0
        // (centre 960): composition centred on the VISIBLE window,
        // still covering the whole canvas — no left column.
        int[] r = WallpaperLayout.coverRect(1280, 960, 2560, 1080, 960, 540);
        covers("scroll offset0", r, 2560, 1080);
        eq("scroll offset0 left", r[0], 0); // clamped: dw == canvasW
        // Portrait image on scrolling surface: dw > canvas, centre
        // follows the visible window.
        r = WallpaperLayout.coverRect(900, 1600, 2560, 1080, 960, 540);
        covers("scroll portrait", r, 2560, 1080);
        // Visible window at far right: centre 640+960=1600.
        r = WallpaperLayout.coverRect(900, 1600, 2560, 1080, 1600, 540);
        covers("scroll portrait right", r, 2560, 1080);
        // Degenerate dims never crash, rect is the canvas.
        rect("invalid", WallpaperLayout.coverRect(0, 0, 1920, 1080, 0, 0),
                0, 0, 1920, 1080);
        System.out.println("WallpaperLayoutTest OK (" + checks + " checks)");
    }
}
