import com.davidomke.duocycle.PortraitLayout;

/** Desktop-JVM checks for Portrait fit layout math (v0.3.11). */
public class PortraitLayoutTest {
    static int checks = 0;

    static void ok(boolean cond, String what) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + what);
    }

    static void rect(int[] r, int l, int t, int rr, int b, String what) {
        checks++;
        if (r[0] != l || r[1] != t || r[2] != rr || r[3] != b) {
            throw new AssertionError("FAILED: " + what + " got "
                    + r[0] + "," + r[1] + "," + r[2] + "," + r[3]
                    + " want " + l + "," + t + "," + rr + "," + b);
        }
    }

    public static void main(String[] args) {
        // Clamp / labels: unknown values read as Center (the default).
        ok(PortraitLayout.clampFit(0) == 0, "center stays");
        ok(PortraitLayout.clampFit(1) == 1, "top stays");
        ok(PortraitLayout.clampFit(2) == 2, "collage stays");
        ok(PortraitLayout.clampFit(7) == 0, "junk clamps to center");
        ok(PortraitLayout.clampFit(-1) == 0, "negative clamps to center");
        ok("Collage".equals(PortraitLayout.fitLabel(2)), "label collage");

        // Phone surface 1080x2400 (aspect 0.45).
        ok(PortraitLayout.leavesVerticalSpace(1920, 1080, 1080, 2400),
                "16:9 photo leaves space on portrait phone");
        ok(PortraitLayout.leavesVerticalSpace(1000, 1000, 1080, 2400),
                "square photo leaves space on portrait phone");
        // Near-matching portrait (v0.3.25): Mandalorian-shape art
        // aspect 0.56 on 0.45 screen, ~20% spare -> fills, no Top.
        ok(!PortraitLayout.leavesVerticalSpace(1008, 1800, 1080, 2400),
                "near-matching portrait does not contain");
        ok(PortraitLayout.fillPortrait(1008, 1800, 1080, 2400),
                "near-matching portrait fills");
        // Boundary: exactly 28% spare fills, just over contains.
        // imgAspect = 0.45/(1-0.28) = 0.625 -> 1000x1600.
        ok(!PortraitLayout.leavesVerticalSpace(1000, 1600, 1080, 2400),
                "28% spare boundary fills");
        ok(PortraitLayout.fillPortrait(1000, 1600, 1080, 2400),
                "28% spare fillPortrait");
        ok(PortraitLayout.leavesVerticalSpace(1010, 1600, 1080, 2400),
                "over 28% spare contains");
        ok(!PortraitLayout.fillPortrait(1010, 1600, 1080, 2400),
                "over 28% spare no fillPortrait");
        // Square / landscape still contain; exact/taller fill.
        ok(!PortraitLayout.fillPortrait(1000, 1000, 1080, 2400),
                "square contains not fill");
        ok(!PortraitLayout.fillPortrait(1920, 1080, 1080, 2400),
                "landscape contains not fill");
        ok(PortraitLayout.fillPortrait(1080, 2400, 1080, 2400),
                "exact aspect fills");
        ok(PortraitLayout.fillPortrait(900, 2400, 1080, 2400),
                "taller than screen fills");
        ok(!PortraitLayout.fillPortrait(1920, 1080, 1920, 1080),
                "landscape surface no fillPortrait");
        ok(!PortraitLayout.fillPortrait(0, 0, 1080, 2400),
                "invalid no fillPortrait");
        ok(!PortraitLayout.leavesVerticalSpace(1080, 2400, 1080, 2400),
                "exact-aspect photo fills");
        ok(!PortraitLayout.leavesVerticalSpace(900, 2000, 1080, 2400),
                "taller-than-screen photo fills");
        ok(!PortraitLayout.leavesVerticalSpace(1920, 1080, 1920, 1080),
                "landscape surface never portrait-fits (Duo top)");
        ok(!PortraitLayout.leavesVerticalSpace(1920, 1080, 1280, 960),
                "landscape surface never portrait-fits (Duo bottom)");
        ok(!PortraitLayout.leavesVerticalSpace(0, 0, 1080, 2400),
                "unknown dims do not fit");

        // Partner suitability: square/landscape yes, portrait no.
        ok(PortraitLayout.isSuitablePartner(1920, 1080), "landscape partner");
        ok(PortraitLayout.isSuitablePartner(1000, 1000), "square partner");
        ok(PortraitLayout.isSuitablePartner(850, 1000), "near-square partner");
        ok(!PortraitLayout.isSuitablePartner(800, 1000), "portrait not partner");
        ok(!PortraitLayout.isSuitablePartner(0, 1000), "unknown not partner");

        // Contain: 16:9 in top half of 1080x2400 -> full width, centred.
        rect(PortraitLayout.containRect(1920, 1080, 0, 0, 1080, 1200),
                0, 296, 1080, 904, "contain landscape in half panel");
        // Square in bottom half.
        rect(PortraitLayout.containRect(1000, 1000, 0, 1206, 1080, 1194),
                0, 1263, 1080, 2343, "contain square in bottom panel");
        // Portrait image in a panel pillarboxes, centred.
        rect(PortraitLayout.containRect(600, 1200, 0, 0, 1080, 1200),
                240, 0, 840, 1200, "contain portrait pillarbox");

        // Top mode: 16:9 fit by width on 1080x2400 -> 608 tall, anchored
        // high (18% of the 1792 spare above it), well above centre (896).
        int[] top = PortraitLayout.topRect(1920, 1080, 1080, 2400);
        rect(top, 0, 323, 1080, 931, "top anchor landscape");
        ok(top[1] < (2400 - 608) / 2, "top anchor is above centre");
        // Square photo: 1080 tall, spare 1320, top at 238.
        rect(PortraitLayout.topRect(1000, 1000, 1080, 2400),
                0, 238, 1080, 1318, "top anchor square");
        // Photo taller than surface aspect: full-bleed rect.
        rect(PortraitLayout.topRect(900, 2400, 1080, 2400),
                0, 0, 1080, 2400, "top mode tall photo fills");

        // Collage panels: halves + divider, sums back to surface height.
        int[] p = PortraitLayout.collagePanels(2400, 6);
        ok(p[0] == 1197 && p[1] == 1197 && p[2] == 6, "collage panels 2400");
        ok(p[0] + p[2] + (2400 - p[1] - p[2]) == 2400, "panels sum to height");
        int[] p2 = PortraitLayout.collagePanels(2401, 6);
        ok(p2[0] + p2[2] <= 2401, "odd height panels fit");

        // Partner search: forward, wrapping, never self, capped.
        ok(PortraitLayout.partnerIndexAt(5, 1, 100) == 6, "next entry first");
        ok(PortraitLayout.partnerIndexAt(99, 1, 100) == 0, "wraps at end");
        ok(PortraitLayout.partnerIndexAt(0, 3, 3) == -1, "full lap is self");
        ok(PortraitLayout.partnerIndexAt(0, 1, 1) == -1, "single entry no partner");
        ok(PortraitLayout.partnerScanCount(2632) == 40, "scan capped at 40");
        ok(PortraitLayout.partnerScanCount(10) == 9, "small folder scans all");
        ok(PortraitLayout.partnerScanCount(1) == 0, "one entry scans none");

        // Smart zoom (v0.3.19): small contain spare zoom-crops.
        // Mario-pattern shape: trimmed band aspect ~0.50 on a
        // 1080x2400 (0.45) screen -> ~10% spare -> zoom.
        ok(PortraitLayout.smartZoom(1080, 2160, 1080, 2400),
                "near-full band smart-zooms");
        // Boundary: exactly 18% spare zooms, 19% does not.
        // imgAspect = panelAspect/(1-spare); panel 1000x2000 (0.5).
        ok(PortraitLayout.smartZoom(1000, 1640, 1000, 2000),
                "18% spare boundary zooms");
        ok(!PortraitLayout.smartZoom(1000, 1620, 1000, 2000),
                "19% spare keeps contain");
        // Wide photo in collage half: big spare, no zoom.
        ok(!PortraitLayout.smartZoom(1920, 1080, 1080, 1200),
                "wide photo in half panel no zoom");
        // Square in half panel: spare 1-0.9=10% -> zoom.
        ok(PortraitLayout.smartZoom(1000, 1000, 1080, 1200),
                "square in half panel zooms");
        // Exact fit / invalid: no zoom.
        ok(!PortraitLayout.smartZoom(1080, 2400, 1080, 2400),
                "exact fit no zoom");
        ok(!PortraitLayout.smartZoom(0, 0, 1080, 2400), "invalid no zoom");
        ok(Math.abs(PortraitLayout.containSpareFraction(
                1080, 2160, 1080, 2400) - 0.10f) < 0.01f,
                "spare fraction ~10%");

        System.out.println("PortraitLayoutTest OK (" + checks + " checks)");
    }
}
