import com.davidomke.duocycle.AdvancePolicy;

/** Desktop test for advance scheduling + double-tap policy. Run by build-apk.sh. */
public class AdvancePolicyTest {
    private static int failures = 0;

    private static void check(String label, boolean actual, boolean expected) {
        if (actual != expected) {
            System.out.println("FAIL " + label + ": got " + actual + " expected " + expected);
            failures++;
        } else {
            System.out.println("ok   " + label + " -> " + actual);
        }
    }

    private static void checkInt(String label, int actual, int expected) {
        if (actual != expected) {
            System.out.println("FAIL " + label + ": got " + actual + " expected " + expected);
            failures++;
        } else {
            System.out.println("ok   " + label + " -> " + actual);
        }
    }

    public static void main(String[] args) {
        long m = 60000L;
        long t0 = 1_700_000_000_000L;

        // Interval clamp: only chip values survive.
        checkInt("clamp 1", AdvancePolicy.clampIntervalMin(1), 1);
        checkInt("clamp 15", AdvancePolicy.clampIntervalMin(15), 15);
        checkInt("clamp 60", AdvancePolicy.clampIntervalMin(60), 60);
        checkInt("clamp 0 -> 15", AdvancePolicy.clampIntervalMin(0), 15);
        checkInt("clamp -5 -> 15", AdvancePolicy.clampIntervalMin(-5), 15);
        checkInt("clamp 2 -> 15", AdvancePolicy.clampIntervalMin(2), 15);
        checkInt("clamp 999 -> 15", AdvancePolicy.clampIntervalMin(999), 15);

        // Due check.
        check("not due before", AdvancePolicy.isDue(t0, t0 + m), false);
        check("due at", AdvancePolicy.isDue(t0 + m, t0 + m), true);
        check("unset never due", AdvancePolicy.isDue(t0, 0L), false);

        // Interval idempotence: the S25+ bug shape — repeated due checks
        // inside one minute at a 15-minute interval must not re-fire.
        check("first interval advance allowed",
                AdvancePolicy.intervalAdvanceAllowed(t0, 0L, 15), true);
        check("re-fire 30s later blocked",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 30000L, t0, 15), false);
        check("re-fire 1m later blocked",
                AdvancePolicy.intervalAdvanceAllowed(t0 + m, t0, 15), false);
        check("re-fire 14m later blocked",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 14 * m, t0, 15), false);
        check("fire at 15m-4s allowed (tolerance)",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 15 * m - 4000L, t0, 15), true);
        check("fire at 15m allowed",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 15 * m, t0, 15), true);
        check("1m interval re-fire 30s blocked",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 30000L, t0, 1), false);
        check("1m interval fire at 56s allowed",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 56000L, t0, 1), true);
        check("corrupt interval treated as 15",
                AdvancePolicy.intervalAdvanceAllowed(t0 + m, t0, 0), false);

        // Separate timers (v0.3.20): favorites stay vs everything else.
        checkInt("fav clamp 120", AdvancePolicy.clampFavoriteIntervalMin(120), 120);
        checkInt("fav clamp legacy 1", AdvancePolicy.clampFavoriteIntervalMin(1), 1);
        checkInt("fav clamp 2 -> 15", AdvancePolicy.clampFavoriteIntervalMin(2), 15);
        checkInt("other clamp 120 -> 15", AdvancePolicy.clampIntervalMin(120), 15);
        checkInt("scheduled clamp 120", AdvancePolicy.clampScheduledIntervalMin(120), 120);
        checkInt("favorite class timer", AdvancePolicy.intervalForClass(true, 60, 15), 60);
        checkInt("other class timer", AdvancePolicy.intervalForClass(false, 60, 15), 15);
        checkInt("migrated equal timers fav", AdvancePolicy.intervalForClass(true, 15, 15), 15);
        check("fav nextChange +60m",
                AdvancePolicy.nextChangeFor(t0, true, 60, 15) == t0 + 60 * m, true);
        check("other nextChange +15m",
                AdvancePolicy.nextChangeFor(t0, false, 60, 15) == t0 + 15 * m, true);
        // Guard matrix: scheduled interval governs, not the other timer.
        check("60m favorite not cut at 15m",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 15 * m, t0, 60), false);
        check("60m favorite fires at 60m",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 60 * m, t0, 60), true);
        check("120m favorite not cut at 60m",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 60 * m, t0, 120), false);
        check("120m favorite fires at 120m",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 120 * m, t0, 120), true);
        check("15m other fires at 15m after favorite era",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 15 * m, t0, 15), true);
        check("5m favorite fires at 5m",
                AdvancePolicy.intervalAdvanceAllowed(t0 + 5 * m, t0, 5), true);
        check("5m favorite blocked at 1m",
                AdvancePolicy.intervalAdvanceAllowed(t0 + m, t0, 5), false);

        // Clean tap: short + still.
        check("clean tap", AdvancePolicy.isCleanTap(t0, t0 + 100, 5f), true);
        check("long press rejected", AdvancePolicy.isCleanTap(t0, t0 + 400, 5f), false);
        check("swipe rejected", AdvancePolicy.isCleanTap(t0, t0 + 100, 120f), false);
        check("scroll rejected", AdvancePolicy.isCleanTap(t0, t0 + 180, 60f), false);

        // Double-tap pairing: near + soon.
        check("double-tap near+soon",
                AdvancePolicy.completesDoubleTap(t0, 100f, 100f, t0 + 200, 120f, 110f), true);
        check("two taps far apart rejected",
                AdvancePolicy.completesDoubleTap(t0, 100f, 100f, t0 + 200, 400f, 100f), false);
        check("two taps 1s apart rejected",
                AdvancePolicy.completesDoubleTap(t0, 100f, 100f, t0 + 1000, 100f, 100f), false);
        check("no first tap rejected",
                AdvancePolicy.completesDoubleTap(0L, 0f, 0f, t0, 0f, 0f), false);

        // Global double-tap cooldown.
        check("cooldown first ok",
                AdvancePolicy.doubleTapCooldownElapsed(t0, 0L), true);
        check("cooldown 500ms blocked",
                AdvancePolicy.doubleTapCooldownElapsed(t0 + 500, t0), false);
        check("cooldown 2s ok",
                AdvancePolicy.doubleTapCooldownElapsed(t0 + 2000, t0), true);

        // Previous: sequential mirror (empty-history fallback).
        int[] t;
        t = AdvancePolicy.previousTarget(5, 0, 93, false, true, true);
        checkInt("prev sequential idx", t[0], 4);
        checkInt("prev sequential phase", t[1], 0);
        t = AdvancePolicy.previousTarget(0, 0, 93, false, true, true);
        checkInt("prev wraps to last", t[0], 92);
        t = AdvancePolicy.previousTarget(0, 0, 1, false, true, true);
        checkInt("prev single entry stays", t[0], 0);

        // Previous: alternate single-screen phase mirror.
        t = AdvancePolicy.previousTarget(5, 1, 93, true, true, true);
        checkInt("prev alternate phase1 same pair", t[0], 5);
        checkInt("prev alternate phase1 -> phase0", t[1], 0);
        t = AdvancePolicy.previousTarget(5, 0, 93, true, true, true);
        checkInt("prev alternate phase0 -> prev pair", t[0], 4);
        checkInt("prev alternate phase0 -> prev phase1", t[1], 1);
        t = AdvancePolicy.previousTarget(0, 0, 93, true, true, true);
        checkInt("prev alternate wraps", t[0], 92);
        checkInt("prev alternate wrap phase1", t[1], 1);
        t = AdvancePolicy.previousTarget(5, 0, 93, true, true, false);
        checkInt("prev alternate prev single phase0", t[1], 0);
        t = AdvancePolicy.previousTarget(5, 0, 93, true, false, true);
        checkInt("prev alternate from single -> prev phase1", t[1], 1);

        // History stack: push/pop round-trip (shuffle Previous).
        String h = "";
        h = AdvancePolicy.pushHistory(h, 10, 0);
        h = AdvancePolicy.pushHistory(h, 42, 1);
        h = AdvancePolicy.pushHistory(h, 7, 0);
        int[] top = AdvancePolicy.historyTop(h);
        checkInt("history top idx", top[0], 7);
        checkInt("history top phase", top[1], 0);
        h = AdvancePolicy.historyAfterPop(h);
        top = AdvancePolicy.historyTop(h);
        checkInt("history pop to 42", top[0], 42);
        checkInt("history pop phase kept", top[1], 1);
        h = AdvancePolicy.historyAfterPop(h);
        h = AdvancePolicy.historyAfterPop(h);
        check("history exhausted -> null top",
                AdvancePolicy.historyTop(h) == null, true);
        check("empty history top null",
                AdvancePolicy.historyTop("") == null, true);
        check("null history top null",
                AdvancePolicy.historyTop(null) == null, true);
        check("corrupt history top null",
                AdvancePolicy.historyTop("junk,::,-3:0") == null, true);
        checkInt("corrupt tokens skipped on pop",
                AdvancePolicy.historyTop(
                        AdvancePolicy.historyAfterPop("3:0,junk,9:1"))[0], 3);

        // History is bounded at HISTORY_MAX, oldest dropped.
        String big = "";
        for (int i = 0; i < AdvancePolicy.HISTORY_MAX + 25; i++) {
            big = AdvancePolicy.pushHistory(big, i, 0);
        }
        checkInt("history capped", big.split(",").length,
                AdvancePolicy.HISTORY_MAX);
        checkInt("history cap keeps newest",
                AdvancePolicy.historyTop(big)[0],
                AdvancePolicy.HISTORY_MAX + 24);

        // v0.3.28 tier timers: gold 60 / silver 30 / others 15.
        checkInt("gold tier timer",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_GOLD, 60, 30, 15), 60);
        checkInt("silver tier timer",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_SILVER, 60, 30, 15), 30);
        checkInt("other tier timer",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_OTHER, 60, 30, 15), 15);
        checkInt("unknown tier = other",
                AdvancePolicy.intervalForTier(99, 60, 30, 15), 15);
        checkInt("gold 120 legal",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_GOLD, 120, 30, 15), 120);
        checkInt("silver legacy 1 legal",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_SILVER, 60, 1, 15), 1);
        checkInt("silver corrupt -> 15",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_SILVER, 60, 2, 15), 15);
        checkInt("migrated silver = old favorites timer",
                AdvancePolicy.intervalForTier(AdvancePolicy.CLASS_SILVER, 60, 60, 15), 60);
        long tierT0 = 1700000000000L;
        check("gold nextChange +60m",
                AdvancePolicy.nextChangeForTier(tierT0, AdvancePolicy.CLASS_GOLD,
                        60, 30, 15) == tierT0 + 60L * 60000L, true);
        check("silver nextChange +30m",
                AdvancePolicy.nextChangeForTier(tierT0, AdvancePolicy.CLASS_SILVER,
                        60, 30, 15) == tierT0 + 30L * 60000L, true);
        check("other nextChange +15m",
                AdvancePolicy.nextChangeForTier(tierT0, AdvancePolicy.CLASS_OTHER,
                        60, 30, 15) == tierT0 + 15L * 60000L, true);
        // Guard still honors the scheduled tier interval.
        check("30m silver not cut at 15m",
                AdvancePolicy.intervalAdvanceAllowed(tierT0 + 15L * 60000L, tierT0, 30),
                false);
        check("30m silver fires at 30m",
                AdvancePolicy.intervalAdvanceAllowed(tierT0 + 30L * 60000L, tierT0, 30),
                true);

        if (failures > 0) {
            System.out.println(failures + " advance-policy test failure(s)");
            System.exit(1);
        }
        System.out.println("advance-policy tests passed");
    }
}
