package com.davidomke.duocycle;

/**
 * Pure layout math for the single-screen Portrait fit setting (v0.3.11).
 *
 * On a portrait phone, a landscape/square photo either gets center-crop
 * filled (sides cropped away — the original behaviour) or shown whole,
 * fit by width, which leaves vertical space over. Portrait fit decides
 * what happens to that space:
 *   CENTER  — original centre-crop fill, photo fills the screen.
 *   TOP     — whole photo fit by width, anchored in the upper area,
 *             gradient below.
 *   COLLAGE — whole photo in the top half, a second suitable
 *             landscape/square picture from the folder in the bottom
 *             half, thin divider between.
 * Photos already portrait enough to fill the screen are untouched in
 * every mode, as is every dual-screen surface. No Android types here so
 * the math is unit-testable on the desktop JVM.
 */
public final class PortraitLayout {
    public static final int FIT_CENTER = 0, FIT_TOP = 1, FIT_COLLAGE = 2;

    /** Smart zoom (v0.3.19): when containing a photo in its panel
     *  would leave at most this fraction of the panel spare (total,
     *  both bars / both side gaps), centre-crop fill the panel
     *  instead — a slight zoom with minimal crop beats small
     *  blurred/gradient bars. Larger spare keeps contain layout. */
    public static final float SMART_ZOOM_MAX_SPARE = 0.18f;

    /** Near-matching portrait (v0.3.25): Top/Collage contain only
     *  engages when containing would leave MORE than this fraction
     *  of the screen spare. A portrait picture whose aspect is
     *  close to the screen's (e.g. 0.56 art on a 0.45 phone, ~20%
     *  spare) was being pushed up with gradient below in Top mode
     *  even though centre-crop fill looks perfect; such pictures
     *  always fill, whatever Portrait fit says. Only meaningfully
     *  wider pictures (square, landscape, trimmed wide bands)
     *  contain. */
    public static final float CONTAIN_MIN_SPARE = 0.28f;

    /** Fraction of the panel left spare by contain-fitting the
     *  image (0 = exact fit). -1 on invalid dims. */
    public static float containSpareFraction(int imgW, int imgH,
                                             int panelW, int panelH) {
        if (imgW <= 0 || imgH <= 0 || panelW <= 0 || panelH <= 0) return -1f;
        float imgAspect = (float) imgW / imgH;
        float panelAspect = (float) panelW / panelH;
        if (imgAspect >= panelAspect) {
            // Fit by width: spare is vertical.
            return 1f - panelAspect / imgAspect;
        }
        // Fit by height: spare is horizontal.
        return 1f - imgAspect / panelAspect;
    }

    /** True when contain spare is small enough to zoom-crop away. */
    public static boolean smartZoom(int imgW, int imgH,
                                    int panelW, int panelH) {
        float spare = containSpareFraction(imgW, imgH, panelW, panelH);
        return spare > 0.001f && spare <= SMART_ZOOM_MAX_SPARE;
    }

    /** A collage partner must be at least this wide relative to its
     *  height (square-ish or landscape) to panel well in a half screen. */
    public static final float PARTNER_MIN_ASPECT = 0.85f;
    /** How far forward from the current entry to look for a partner. */
    public static final int PARTNER_SCAN_LIMIT = 40;

    private PortraitLayout() {}

    public static int clampFit(int fit) {
        return (fit == FIT_TOP || fit == FIT_COLLAGE) ? fit : FIT_CENTER;
    }

    public static String fitLabel(int fit) {
        switch (clampFit(fit)) {
            case FIT_TOP: return "Top";
            case FIT_COLLAGE: return "Collage";
            default: return "Center";
        }
    }

    /**
     * True when this photo is MEANINGFULLY wider than the portrait
     * surface: containing it would leave more than CONTAIN_MIN_SPARE
     * of the screen spare, so Top/Collage contain is worthwhile.
     * Near-matching portrait aspects return false and always
     * centre-crop fill (v0.3.25).
     */
    public static boolean leavesVerticalSpace(int imgW, int imgH, int surfW, int surfH) {
        if (imgW <= 0 || imgH <= 0 || surfW <= 0 || surfH <= surfW) return false;
        float imgAspect = (float) imgW / imgH;
        float surfAspect = (float) surfW / surfH;
        if (imgAspect <= surfAspect) return false;
        return containSpareFraction(imgW, imgH, surfW, surfH)
                > CONTAIN_MIN_SPARE + 0.001f;
    }

    /** True when a (possibly letterbox-trimmed) picture should fill
     *  the portrait screen outright instead of Top/Collage contain:
     *  spare at or under CONTAIN_MIN_SPARE. Smart zoom (<=18%) is
     *  the small-spare subset of this. */
    public static boolean fillPortrait(int imgW, int imgH, int surfW, int surfH) {
        if (imgW <= 0 || imgH <= 0 || surfW <= 0 || surfH <= surfW) return false;
        float spare = containSpareFraction(imgW, imgH, surfW, surfH);
        return spare >= 0f && spare <= CONTAIN_MIN_SPARE + 0.001f;
    }

    /** Suitable as the bottom panel of a collage: square-ish or wider. */
    public static boolean isSuitablePartner(int imgW, int imgH) {
        if (imgW <= 0 || imgH <= 0) return false;
        return (float) imgW / imgH >= PARTNER_MIN_ASPECT;
    }

    /**
     * A NAME-matched partner may be somewhat portrait (v0.3.17):
     * character art is often portrait, so a folder full of portrait
     * Rosalina variants all failed the 0.85 rule and the match fell
     * through to an unrelated band photo. Contained in the half
     * panel with gradient at the sides, a 0.60-aspect picture still
     * panels fine — and a matched subject beats a filled panel.
     */
    public static final float NAME_MATCH_MIN_ASPECT = 0.60f;

    public static boolean isSuitableNameMatchPartner(int imgW, int imgH) {
        if (imgW <= 0 || imgH <= 0) return false;
        return (float) imgW / imgH >= NAME_MATCH_MIN_ASPECT;
    }

    /** Fit (contain) an image inside a panel, centred. Returns
     *  {left, top, right, bottom} in surface coordinates. */
    public static int[] containRect(int imgW, int imgH,
                                    int panelX, int panelY, int panelW, int panelH) {
        if (imgW <= 0 || imgH <= 0 || panelW <= 0 || panelH <= 0) {
            return new int[]{panelX, panelY, panelX + panelW, panelY + panelH};
        }
        float scale = Math.min((float) panelW / imgW, (float) panelH / imgH);
        int dw = Math.max(1, Math.round(imgW * scale));
        int dh = Math.max(1, Math.round(imgH * scale));
        int left = panelX + (panelW - dw) / 2;
        int top = panelY + (panelH - dh) / 2;
        return new int[]{left, top, left + dw, top + dh};
    }

    /**
     * Top mode: whole photo fit by surface width, anchored high — its
     * top edge sits a little below the status-bar area and the spare
     * height collects underneath, where icons/widgets usually are not.
     * The anchor fraction keeps very short photos from hugging the very
     * top edge on tall screens.
     */
    public static int[] topRect(int imgW, int imgH, int surfW, int surfH) {
        if (imgW <= 0 || imgH <= 0 || surfW <= 0 || surfH <= 0) {
            return new int[]{0, 0, surfW, surfH};
        }
        int dh = Math.max(1, Math.round(surfW * (float) imgH / imgW));
        if (dh >= surfH) return new int[]{0, 0, surfW, surfH};
        int spare = surfH - dh;
        int top = Math.round(spare * 0.18f);
        return new int[]{0, top, surfW, top + dh};
    }

    /**
     * Collage panels: top and bottom halves split by a thin divider.
     * Returns {topPanelH, dividerY, dividerH}; the bottom panel runs
     * from dividerY+dividerH to surfH.
     */
    public static int[] collagePanels(int surfH, int dividerH) {
        int div = Math.max(0, Math.min(dividerH, Math.max(0, surfH / 20)));
        int topH = Math.max(1, (surfH - div) / 2);
        return new int[]{topH, topH, div};
    }

    /**
     * Deterministic partner search order: offsets forward from the
     * current entry (wrapping), capped so a huge folder never turns one
     * wallpaper change into hundreds of file opens. Same folder + same
     * current picture always picks the same partner.
     */
    public static int partnerIndexAt(int current, int offset, int count) {
        if (count <= 1 || offset <= 0) return -1;
        int idx = (current + offset) % count;
        if (idx < 0) idx += count;
        return idx == current ? -1 : idx;
    }

    public static int partnerScanCount(int count) {
        if (count <= 1) return 0;
        return Math.min(count - 1, PARTNER_SCAN_LIMIT);
    }
}
