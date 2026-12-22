import com.davidomke.duocycle.Countdown;


/** Desktop test for Countdown formatting boundaries. Run by build-apk.sh. */
public class CountdownTest {
    private static int failures = 0;

    private static void check(String label, String actual, String expected) {
        if (!expected.equals(actual)) {
            System.out.println("FAIL " + label + ": got \"" + actual
                    + "\" expected \"" + expected + "\"");
            failures++;
        } else {
            System.out.println("ok   " + label + " -> \"" + actual + "\"");
        }
    }

    public static void main(String[] args) {
        long now = 1_700_000_000_000L;
        long h = 3600000L, m = 60000L;
        check("exactly 2 days", Countdown.formatRemaining(now, now + 48 * h), "2 days left");
        check("2d 5h", Countdown.formatRemaining(now, now + 53 * h), "2 days left");
        check("3 days", Countdown.formatRemaining(now, now + 72 * h), "3 days left");
        check("47h", Countdown.formatRemaining(now, now + 47 * h), "1 day, 23h left");
        check("29h", Countdown.formatRemaining(now, now + 29 * h), "1 day, 5h left");
        check("90 min", Countdown.formatRemaining(now, now + 90 * m), "1h 30m left");
        check("42 min", Countdown.formatRemaining(now, now + 42 * m), "42 min left");
        check("30 sec", Countdown.formatRemaining(now, now + 30000L), "1 min left");
        check("at target", Countdown.formatRemaining(now, now), "It's time!");
        check("past target", Countdown.formatRemaining(now, now - 5 * h), "It's time!");

        check("next 12m", Countdown.formatNextChange(now, now + 12 * m), "next change in 12m");
        check("next 30s", Countdown.formatNextChange(now, now + 30000L), "next change in <1m");
        check("next 65m", Countdown.formatNextChange(now, now + 65 * m), "next change in 1h 5m");
        check("next due", Countdown.formatNextChange(now, now - m), "next change due now");
        check("next unset", Countdown.formatNextChange(now, 0L), "next change not scheduled");

        // Generic default: title "Countdown", target ~7 days out.
        check("default title", Countdown.DEFAULT_TITLE, "Countdown");
        long delta = Countdown.defaultTargetMillis() - System.currentTimeMillis();
        check("default target about 7 days",
                String.valueOf(delta > 6L * 24 * 3600000L
                        && delta <= 7L * 24 * 3600000L), "true");

        if (failures > 0) {
            System.out.println(failures + " countdown test failure(s)");
            System.exit(1);
        }
        System.out.println("countdown tests passed");
    }
}
