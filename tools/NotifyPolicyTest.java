import com.davidomke.duocycle.NotifyPolicy;

/** Desktop test for NotifyPolicy (v0.3.26 notification controls). */
public class NotifyPolicyTest {
    private static int checks = 0;

    private static void eq(Object want, Object got, String what) {
        checks++;
        if (want == null ? got != null : !want.equals(got)) {
            System.err.println("FAIL " + what + ": want <" + want + "> got <" + got + ">");
            System.exit(1);
        }
    }

    private static void is(boolean cond, String what) {
        checks++;
        if (!cond) {
            System.err.println("FAIL " + what);
            System.exit(1);
        }
    }

    public static void main(String[] args) {
        // Default off wins over everything.
        eq(NotifyPolicy.HIDDEN_OFF,
                NotifyPolicy.decision(false, 35, true, true), "off hides");
        is(!NotifyPolicy.shouldShow(false, 35, true, true), "off never shows");

        // Android 13+ needs the runtime permission.
        eq(NotifyPolicy.HIDDEN_NO_PERMISSION,
                NotifyPolicy.decision(true, 33, false, true), "sdk33 no perm");
        eq(NotifyPolicy.HIDDEN_NO_PERMISSION,
                NotifyPolicy.decision(true, 35, false, true), "sdk35 no perm");
        is(!NotifyPolicy.needsRuntimePermission(32), "sdk32 install-time");
        is(NotifyPolicy.needsRuntimePermission(33), "sdk33 runtime");

        // Pre-33: no runtime permission concept, granted flag ignored.
        eq(NotifyPolicy.SHOW,
                NotifyPolicy.decision(true, 29, false, true), "sdk29 shows");
        eq(NotifyPolicy.SHOW,
                NotifyPolicy.decision(true, 32, false, true), "sdk32 shows");

        // Only while DuoCycle is the live wallpaper.
        eq(NotifyPolicy.HIDDEN_NOT_WALLPAPER,
                NotifyPolicy.decision(true, 35, true, false), "not wallpaper hides");
        eq(NotifyPolicy.SHOW,
                NotifyPolicy.decision(true, 35, true, true), "all green shows");
        is(NotifyPolicy.shouldShow(true, 35, true, true), "shouldShow green");

        // Permission outranks wallpaper state in the explanation.
        eq(NotifyPolicy.HIDDEN_NO_PERMISSION,
                NotifyPolicy.decision(true, 35, false, false), "perm explained first");

        // Status lines are distinct and non-empty.
        String a = NotifyPolicy.statusLine(NotifyPolicy.SHOW);
        String b = NotifyPolicy.statusLine(NotifyPolicy.HIDDEN_OFF);
        String c = NotifyPolicy.statusLine(NotifyPolicy.HIDDEN_NO_PERMISSION);
        String d = NotifyPolicy.statusLine(NotifyPolicy.HIDDEN_NOT_WALLPAPER);
        is(!a.isEmpty() && !b.isEmpty() && !c.isEmpty() && !d.isEmpty(),
                "status lines non-empty");
        is(!a.equals(b) && !b.equals(c) && !c.equals(d) && !a.equals(d),
                "status lines distinct");

        // Star labels show the tier (v0.3.28); tap cycles tiers.
        eq("★ Gold", NotifyPolicy.starLabel(NotifyPolicy.TIER_GOLD), "gold label");
        eq("★ Silver", NotifyPolicy.starLabel(NotifyPolicy.TIER_SILVER), "silver label");
        eq("☆ Star", NotifyPolicy.starLabel(NotifyPolicy.TIER_NONE), "none label");
        eq("☆ Star", NotifyPolicy.starLabel(99), "unknown tier label");

        // Title/body shaping.
        eq("DuoCycle", NotifyPolicy.title(null), "title null");
        eq("DuoCycle", NotifyPolicy.title("  "), "title blank");
        eq("Moonlit hills", NotifyPolicy.title(" Moonlit hills "), "title trims");
        eq("Next change in 12m",
                NotifyPolicy.body("next change in 12m", NotifyPolicy.TIER_NONE),
                "body capitalizes");
        eq("Next change in 12m  •  ★ gold favorite",
                NotifyPolicy.body("next change in 12m", NotifyPolicy.TIER_GOLD),
                "body gold");
        eq("Next change in 12m  •  ★ silver favorite",
                NotifyPolicy.body("next change in 12m", NotifyPolicy.TIER_SILVER),
                "body silver");
        eq("Wallpaper controls", NotifyPolicy.body(null, false), "body null");
        eq("Wallpaper controls", NotifyPolicy.body("", false), "body empty");

        System.out.println("NotifyPolicyTest OK (" + checks + " checks)");
    }
}
