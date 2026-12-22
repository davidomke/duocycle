package com.davidomke.duocycle;


/**
 * Pure countdown formatting (no Android imports) so it can be desktop-tested.
 * Widget overlay text + "next change" strip text live here.
 */
public final class Countdown {
    private Countdown() {}

    /** Generic fresh-install / after-reset title (v0.3.6 public defaults). */
    public static final String DEFAULT_TITLE = "Countdown";

    /**
     * Generic fresh-install target: 7 days from first use. Store
     * persists the value the first time it is read, so the countdown
     * actually counts down instead of rolling forward on every read.
     */
    public static long defaultTargetMillis() {
        return System.currentTimeMillis() + 7L * 24L * 3600000L;
    }

    /**
     * Big overlay line, e.g. "2 days left", "1 day, 5h left", "5h 12m left",
     * "42 min left", "It's time!".
     */
    public static String formatRemaining(long nowMillis, long targetMillis) {
        long diff = targetMillis - nowMillis;
        if (diff <= 0) return "It's time!";
        long minutes = (diff + 59999L) / 60000L; // ceil: never show 0 while waiting
        long hours = minutes / 60L;
        long mins = minutes % 60L;
        long days = hours / 24L;
        long remHours = hours % 24L;
        if (diff >= 48L * 3600000L) {
            long wholeDays = diff / (24L * 3600000L);
            return wholeDays + (wholeDays == 1 ? " day left" : " days left");
        }
        if (days >= 1) {
            return "1 day, " + remHours + "h left";
        }
        if (hours >= 1) {
            return hours + "h " + mins + "m left";
        }
        return minutes + " min left";
    }

    /** Bottom-strip line, e.g. "next change in 12m", "next change in <1m". */
    public static String formatNextChange(long nowMillis, long nextChangeMillis) {
        if (nextChangeMillis <= 0L) return "next change not scheduled";
        long diff = nextChangeMillis - nowMillis;
        if (diff <= 0L) return "next change due now";
        if (diff < 60000L) return "next change in <1m";
        long minutes = (diff + 59999L) / 60000L;
        if (minutes < 60L) return "next change in " + minutes + "m";
        long hours = minutes / 60L;
        long mins = minutes % 60L;
        return "next change in " + hours + "h " + mins + "m";
    }
}
