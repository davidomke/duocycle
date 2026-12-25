package com.davidomke.duocycle;

/**
 * Pure wallpaper-surface geometry (v0.3.27).
 *
 * A launcher may give the wallpaper a surface WIDER than the display
 * (scrolling/parallax: desiredMinimumWidth > display width) and tell
 * the engine which window of it is visible via onOffsetsChanged
 * (xOffset 0..1). Drawing centred on the whole surface then puts the
 * composition off-centre in the visible window, and any part of the
 * canvas the bitmap does not cover keeps whatever a previous frame
 * painted there — the asymmetric solid column seen on a Duo where
 * both screens showed the picture shifted right with a flat blue
 * strip down the left. The fix: centre the cover-crop on the VISIBLE
 * window, clamp so it still covers the whole canvas, and paint the
 * backdrop over the full canvas before every frame.
 * No Android types here so the math is unit-testable on the desktop.
 */
public final class WallpaperLayout {
    private WallpaperLayout() {}

    /** Left edge of the visible window inside a possibly wider
     *  surface. displayW is the desired-minimum (visible) width;
     *  invalid or >= surface means the whole surface is visible. */
    public static int visibleLeft(int surfaceW, int displayW, float xOffset) {
        if (surfaceW <= 0 || displayW <= 0 || displayW >= surfaceW) return 0;
        float o = clamp01(xOffset);
        return Math.round((surfaceW - displayW) * o);
    }

    public static int visibleTop(int surfaceH, int displayH, float yOffset) {
        if (surfaceH <= 0 || displayH <= 0 || displayH >= surfaceH) return 0;
        float o = clamp01(yOffset);
        return Math.round((surfaceH - displayH) * o);
    }

    /** Visible window size: desired-minimum when sane, else surface. */
    public static int visibleSize(int surface, int display) {
        if (surface <= 0) return 0;
        if (display <= 0 || display > surface) return surface;
        return display;
    }

    /**
     * Cover-crop rect {left,top,right,bottom} for an image drawn on a
     * canvasW x canvasH canvas, centred on (cx,cy) — the visible
     * window's centre — but clamped so the rect always covers the
     * whole canvas (no uncovered strip can survive from a stale
     * frame). When the visible window is the whole canvas this is
     * exactly the old centre-crop.
     */
    public static int[] coverRect(int imgW, int imgH,
                                  int canvasW, int canvasH,
                                  int cx, int cy) {
        if (imgW <= 0 || imgH <= 0 || canvasW <= 0 || canvasH <= 0) {
            return new int[]{0, 0, Math.max(0, canvasW), Math.max(0, canvasH)};
        }
        float scale = Math.max((float) canvasW / imgW,
                (float) canvasH / imgH);
        int dw = Math.max(canvasW, Math.round(imgW * scale));
        int dh = Math.max(canvasH, Math.round(imgH * scale));
        int left = clamp(cx - dw / 2, canvasW - dw, 0);
        int top = clamp(cy - dh / 2, canvasH - dh, 0);
        return new int[]{left, top, left + dw, top + dh};
    }

    private static float clamp01(float v) {
        if (Float.isNaN(v) || v < 0f) return 0f;
        return v > 1f ? 1f : v;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
