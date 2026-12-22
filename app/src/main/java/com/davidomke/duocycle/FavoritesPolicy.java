package com.davidomke.duocycle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure favorites-boost policy (no Android deps, so build-apk.sh can
 * unit-test it on the desktop). Two marking paths feed one boosted
 * pool:
 *   - starred: the user taps the star on the widget / in the app;
 *   - auto: the entry name contains one of the user's own priority
 *     names (editable in the app, v0.3.6) as a whole word-ish token
 *     (see isAutoFavorite).
 * Every Nth entry-changing advance then picks from the boosted pool.
 */
public final class FavoritesPolicy {
    /**
     * Parse the user's priority-names text ("Alex, Sam, family") into
     * lowercase keywords: comma/semicolon separated, trimmed, quotes
     * stripped, duplicates (case-insensitive) removed, order kept.
     * Empty text -> empty list (auto-favorites match nothing).
     */
    public static List<String> parseKeywords(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String part : text.split("[,;]")) {
            String kw = part.trim().toLowerCase(Locale.US)
                    .replaceAll("^['\"]+|['\"]+$", "").trim();
            // Keep letters (and inner spaces/hyphens are dropped: matching
            // is per token, so "mary ann" can only ever match "maryann" —
            // store the letters-only form and document one word per name).
            kw = kw.replaceAll("[^\\p{L}]", "");
            if (!kw.isEmpty() && !out.contains(kw)) out.add(kw);
        }
        return out;
    }

    /** Canonical display/storage form, e.g. "alex, sam, family". */
    public static String keywordsToText(List<String> keywords) {
        StringBuilder sb = new StringBuilder();
        if (keywords != null) {
            for (String kw : keywords) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(kw);
            }
        }
        return sb.toString();
    }

    /** Legal boost cadences; 0 = off. Default every 3rd advance. */
    public static final int[] VALID_BOOST_EVERY = {0, 2, 3, 4};
    public static final int DEFAULT_BOOST_EVERY = 3;

    private FavoritesPolicy() {}

    /** Only the chip values are legal; anything else -> every 3rd. */
    public static int clampBoostEvery(int stored) {
        for (int v : VALID_BOOST_EVERY) if (v == stored) return stored;
        return DEFAULT_BOOST_EVERY;
    }

    /**
     * True when this advance is a boosted-pool turn. advanceCounter is
     * the 1-based count of entry-changing advances including this one,
     * so every=3 boosts advances 3, 6, 9, ...
     */
    public static boolean isBoostedAdvance(int advanceCounter, int every) {
        int e = clampBoostEvery(every);
        return e > 0 && advanceCounter > 0 && advanceCounter % e == 0;
    }

    /**
     * Auto-favorite by name: a keyword must appear as a whole token,
     * where tokens are split on non-letters (digits, '-', '_', '.', ...)
     * and on camelCase humps, case-insensitively. A trailing plural 's'
     * still counts ("alexs-trip" for keyword "alex"). This deliberately
     * does NOT match a keyword buried inside another word: "meringue"
     * is not a name match, "familyphoto" is not "family" — in a folder of
     * thousands of files, substring matching would boost junk.
     * "AlexSam.jpg", "alex_and_sam", "19-alex-and-sam" all match.
     */
    public static boolean isAutoFavorite(String entryKey, List<String> keywords) {
        return matchedKeyword(entryKey, keywords) != null;
    }

    /** The priority name this entry matched (for the favorites list
     *  reason label), or null. Same whole-token rule as isAutoFavorite. */
    public static String matchedKeyword(String entryKey, List<String> keywords) {
        if (entryKey == null || entryKey.isEmpty()
                || keywords == null || keywords.isEmpty()) return null;
        for (String token : tokens(entryKey)) {
            for (String kw : keywords) {
                if (token.equals(kw) || token.equals(kw + "s")) return kw;
            }
        }
        return null;
    }

    /** In the boosted pool: starred always; auto only while auto is on
     *  and the entry is not on the user's exclude list (v0.3.18 — the
     *  per-picture "not this one" for name matches). A star beats an
     *  exclude: starring is the stronger, explicit signal. */
    public static boolean inPool(boolean starred, boolean auto,
                                 boolean excluded, boolean autoOn) {
        return starred || (autoOn && auto && !excluded);
    }

    /** Lowercase letter tokens: split on non-letters + camelCase humps. */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (!Character.isLetter(ch)) {
                if (cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); }
                continue;
            }
            // camelCase hump: lower/digit -> Upper starts a new token
            // ("AlexSam" -> alex, sam). All-caps runs stay one token
            // ("ALEX" -> alex); "ALEXsam" would not split — acceptable.
            if (Character.isUpperCase(ch) && cur.length() > 0
                    && Character.isLowerCase(s.charAt(i - 1))) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            cur.append(Character.toLowerCase(ch));
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /**
     * Text auto-favorite matching runs against for one entry: the FULL
     * filename(s) plus the subfolder name they live in (v0.3.10).
     * Before, matching used only the pair prefix, so a name after
     * -top/-bottom ("beach-top-alex.jpg") or only in the subfolder
     * ("Alex/IMG_1234.jpg") never matched — a folder organised by
     * person with camera filenames scored zero. Parts are joined with
     * spaces (a token boundary); null/empty parts are skipped.
     */
    public static String matchKey(String... parts) {
        StringBuilder sb = new StringBuilder();
        if (parts != null) {
            for (String p : parts) {
                if (p == null || p.trim().isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    /**
     * Indices of the boosted pool: starred keys union (auto-favorites
     * when autoOn). Starred keys are entry prefixes (stable across
     * rescans); auto matching runs on matchKeys (full filename +
     * subfolder, see matchKey). matchKeys may be null/short — those
     * entries fall back to their prefix.
     */
    public static int[] boostedPool(List<String> entryKeys, List<String> matchKeys,
                                    Set<String> starredKeys,
                                    boolean autoOn, List<String> keywords) {
        return boostedPool(entryKeys, matchKeys, starredKeys, null, autoOn, keywords);
    }

    /** As above, plus the v0.3.18 exclude list: excluded entries leave
     *  the auto pool (a star still keeps them in). */
    public static int[] boostedPool(List<String> entryKeys, List<String> matchKeys,
                                    Set<String> starredKeys, Set<String> excludedKeys,
                                    boolean autoOn, List<String> keywords) {
        List<Integer> pool = new ArrayList<>();
        if (entryKeys == null) return new int[0];
        for (int i = 0; i < entryKeys.size(); i++) {
            String key = entryKeys.get(i);
            boolean starred = starredKeys != null && key != null && starredKeys.contains(key);
            boolean excluded = excludedKeys != null && key != null && excludedKeys.contains(key);
            String mk = matchKeys != null && i < matchKeys.size()
                    && matchKeys.get(i) != null && !matchKeys.get(i).isEmpty()
                    ? matchKeys.get(i) : key;
            if (inPool(starred, isAutoFavorite(mk, keywords), excluded, autoOn)) pool.add(i);
        }
        int[] out = new int[pool.size()];
        for (int i = 0; i < pool.size(); i++) out[i] = pool.get(i);
        return out;
    }

    /**
     * Pick pool[rand mod size], avoiding an immediate repeat of current
     * when the pool has any alternative (step to the next pool entry).
     * Returns -1 for an empty pool (caller falls back to normal advance).
     */
    public static int pickFromPool(int[] pool, int current, int rand) {
        if (pool == null || pool.length == 0) return -1;
        int idx = ((rand % pool.length) + pool.length) % pool.length;
        int pick = pool[idx];
        if (pick == current && pool.length > 1) {
            pick = pool[(idx + 1) % pool.length];
        }
        return pick;
    }

    /**
     * Toggle key in a copy of the starred set (the set handed back by
     * SharedPreferences must never be mutated). Returns the new set;
     * check contains(key) on it for the resulting state.
     */
    public static Set<String> toggleStarred(Set<String> starredKeys, String key) {
        Set<String> out = new HashSet<>();
        if (starredKeys != null) out.addAll(starredKeys);
        if (key == null || key.isEmpty()) return out;
        if (!out.remove(key)) out.add(key);
        return out;
    }

    /** Human label for a cadence chip / diagnostics line. */
    public static String boostLabel(int every) {
        switch (clampBoostEvery(every)) {
            case 0: return "Off";
            case 2: return "Every 2nd";
            case 4: return "Every 4th";
            default: return "Every 3rd";
        }
    }

    /** Keywords as shown in the app, e.g. "Alex, Sam, family"; "" when none. */
    public static String autoKeywordsLabel(List<String> keywords) {
        StringBuilder sb = new StringBuilder();
        if (keywords != null) {
            for (String kw : keywords) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(kw.substring(0, 1).toUpperCase(Locale.US)).append(kw.substring(1));
            }
        }
        return sb.toString();
    }
}
