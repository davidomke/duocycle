package com.davidomke.duocycle;

/**
 * Pure advance-scheduling + double-tap gesture policy (no Android deps, so
 * build-apk.sh can unit-test it on the desktop). Added in v0.3.2 after the
 * S25+ rapid-advance report: the interval path must be provably incapable
 * of firing more often than the chosen interval, and a "double-tap" must
 * be two short, still, nearby taps — not any two touch-ups the launcher
 * happens to deliver.
 */
public final class AdvancePolicy {
    public static final int[] VALID_INTERVALS_MIN = {1, 5, 15, 30, 60};
    /** Favorites-stay chips (v0.3.20); 1 stays legal as a migrated
     *  legacy value so an existing 1-min setting keeps its behaviour
     *  until the user picks a favorites chip. */
    public static final int[] VALID_FAVORITE_INTERVALS_MIN = {5, 15, 30, 60, 120};
    public static final int DEFAULT_INTERVAL_MIN = 15;

    /** Interval advance may fire at most this early vs. the last one. */
    public static final long INTERVAL_EARLY_TOLERANCE_MS = 5000L;

    // Double-tap gesture thresholds (times in ms, distances in dp).
    public static final long TAP_MAX_DURATION_MS = 250L;
    public static final long DOUBLE_TAP_WINDOW_MS = 350L;
    public static final float TAP_MAX_MOVE_DP = 24f;
    public static final float DOUBLE_TAP_MAX_DIST_DP = 48f;
    /** Global floor between double-tap advances, across all engines. */
    public static final long DOUBLE_TAP_COOLDOWN_MS = 2000L;

    private AdvancePolicy() {}

    /** Only the chip values are legal; anything else (0, corrupt, future) -> 15. */
    public static int clampIntervalMin(int stored) {
        for (int v : VALID_INTERVALS_MIN) if (v == stored) return stored;
        return DEFAULT_INTERVAL_MIN;
    }

    /** Favorites-stay clamp: chips plus legacy 1 (migration); else 15. */
    public static int clampFavoriteIntervalMin(int stored) {
        if (stored == 1) return 1;
        for (int v : VALID_FAVORITE_INTERVALS_MIN) if (v == stored) return stored;
        return DEFAULT_INTERVAL_MIN;
    }

    /** Any interval that can govern a scheduled picture (either class). */
    public static int clampScheduledIntervalMin(int stored) {
        return stored == 120 ? 120 : clampIntervalMin(stored);
    }

    /** Timer for a picture by class (v0.3.20 separate timers). */
    public static int intervalForClass(boolean favorite,
                                       int favoriteMin, int otherMin) {
        return favorite ? clampFavoriteIntervalMin(favoriteMin)
                        : clampIntervalMin(otherMin);
    }

    public static long nextChangeFor(long nowMs, boolean favorite,
                                     int favoriteMin, int otherMin) {
        return nowMs + intervalForClass(favorite, favoriteMin, otherMin) * 60000L;
    }

    // Favorite tiers (v0.3.28): values match FavoritesPolicy.TIER_*.
    public static final int CLASS_OTHER = 0;
    public static final int CLASS_SILVER = 1;
    public static final int CLASS_GOLD = 2;

    /** Timer for a picture by favorite tier: gold stay, silver stay,
     *  or everything-else. Gold/silver use the favorites chip set
     *  (legacy 1 stays legal); unknown tiers read as everything-else. */
    public static int intervalForTier(int tier, int goldMin,
                                      int silverMin, int otherMin) {
        if (tier == CLASS_GOLD) return clampFavoriteIntervalMin(goldMin);
        if (tier == CLASS_SILVER) return clampFavoriteIntervalMin(silverMin);
        return clampIntervalMin(otherMin);
    }

    public static long nextChangeForTier(long nowMs, int tier, int goldMin,
                                         int silverMin, int otherMin) {
        return nowMs + intervalForTier(tier, goldMin, silverMin, otherMin) * 60000L;
    }

    public static boolean isDue(long nowMs, long nextChangeMs) {
        return nextChangeMs != 0L && nowMs >= nextChangeMs;
    }

    /**
     * Idempotence guard for the interval path: even if nextChange is stale
     * or several callers race (service tick, visibility, widget tick), an
     * interval advance cannot fire again until (interval - 5s) after the
     * previous interval advance. Manual Next / double-tap are exempt —
     * they reset nextChange instead.
     */
    public static boolean intervalAdvanceAllowed(long nowMs,
                                                 long lastIntervalAdvanceMs,
                                                 int intervalMin) {
        if (lastIntervalAdvanceMs <= 0L) return true;
        // Scheduled interval may be the 120-min favorites timer; clamp
        // against the union of both classes, never down to 15.
        long minGap = clampScheduledIntervalMin(intervalMin) * 60000L
                - INTERVAL_EARLY_TOLERANCE_MS;
        return nowMs - lastIntervalAdvanceMs >= minGap;
    }

    /** One completed tap candidate. Distances already converted to dp. */
    public static boolean isCleanTap(long downMs, long upMs, float moveDp) {
        long dur = upMs - downMs;
        return dur >= 0 && dur < TAP_MAX_DURATION_MS && moveDp < TAP_MAX_MOVE_DP;
    }

    /** Second tap completes a double-tap vs. the stored first tap. */
    public static boolean completesDoubleTap(long firstUpMs, float firstXDp, float firstYDp,
                                             long secondUpMs, float secondXDp, float secondYDp) {
        if (firstUpMs <= 0L) return false;
        long gap = secondUpMs - firstUpMs;
        if (gap < 0 || gap > DOUBLE_TAP_WINDOW_MS) return false;
        float dx = secondXDp - firstXDp;
        float dy = secondYDp - firstYDp;
        return Math.sqrt(dx * dx + dy * dy) <= DOUBLE_TAP_MAX_DIST_DP;
    }

    public static boolean doubleTapCooldownElapsed(long nowMs, long lastDoubleTapAdvanceMs) {
        return lastDoubleTapAdvanceMs <= 0L
                || nowMs - lastDoubleTapAdvanceMs >= DOUBLE_TAP_COOLDOWN_MS;
    }

    // ---------- Previous (v0.3.3) ----------

    /** Bounded back-stack of actually-shown (index, phase) states. */
    public static final int HISTORY_MAX = 50;

    /**
     * Sequential/alternate previous target when no history is available:
     * the exact mirror of advance(). Alternate single-screen: phase 1
     * steps back to phase 0 of the same pair; phase 0 steps to the
     * previous entry, landing on its phase 1 (bottom image) if it is a
     * pair, since that is what advance() showed last before this entry.
     * Returns {index, phase}.
     */
    public static int[] previousTarget(int cur, int phase, int count,
                                       boolean alternateActive,
                                       boolean curIsPair, boolean prevIsPair) {
        if (count <= 0) return new int[]{0, 0};
        int c = (cur < 0 || cur >= count) ? 0 : cur;
        if (alternateActive && curIsPair && phase == 1) return new int[]{c, 0};
        int prev = (c - 1 + count) % count;
        int prevPhase = (alternateActive && prevIsPair && count > 1) ? 1 : 0;
        if (count == 1) prevPhase = 0;
        return new int[]{prev, prevPhase};
    }

    /**
     * History encoding: "idx:phase,idx:phase,..." oldest first, newest
     * last. Compact enough for prefs; corrupt tokens are skipped.
     */
    public static String pushHistory(String history, int index, int phase) {
        String token = index + ":" + (phase == 1 ? 1 : 0);
        String h = (history == null || history.isEmpty()) ? token : history + "," + token;
        String[] parts = h.split(",");
        if (parts.length <= HISTORY_MAX) return h;
        StringBuilder sb = new StringBuilder();
        for (int i = parts.length - HISTORY_MAX; i < parts.length; i++) {
            if (sb.length() > 0) sb.append(',');
            sb.append(parts[i]);
        }
        return sb.toString();
    }

    /** Newest history entry as {index, phase}, or null if none/corrupt. */
    public static int[] historyTop(String history) {
        if (history == null || history.isEmpty()) return null;
        String[] parts = history.split(",");
        for (int i = parts.length - 1; i >= 0; i--) {
            int[] parsed = parseHistoryToken(parts[i]);
            if (parsed != null) return parsed;
        }
        return null;
    }

    /** History with its newest valid entry removed ("" when exhausted). */
    public static String historyAfterPop(String history) {
        if (history == null || history.isEmpty()) return "";
        String[] parts = history.split(",");
        int top = -1;
        for (int i = parts.length - 1; i >= 0; i--) {
            if (parseHistoryToken(parts[i]) != null) { top = i; break; }
        }
        if (top < 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < top; i++) {
            if (parseHistoryToken(parts[i]) == null) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(parts[i]);
        }
        return sb.toString();
    }

    private static int[] parseHistoryToken(String token) {
        if (token == null) return null;
        int colon = token.indexOf(':');
        if (colon <= 0) return null;
        try {
            int idx = Integer.parseInt(token.substring(0, colon).trim());
            int phase = Integer.parseInt(token.substring(colon + 1).trim());
            if (idx < 0) return null;
            return new int[]{idx, phase == 1 ? 1 : 0};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
