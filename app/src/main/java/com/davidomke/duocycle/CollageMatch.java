package com.davidomke.duocycle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure collage-partner matching (v0.3.16): pick a bottom-panel picture
 * that MATCHES the top one instead of merely the next wide file.
 *
 * Before, the partner was the first landscape/square entry scanning
 * forward, so a Switchfoot live photo paired with Relient K album art
 * just because it was next. Now every entry in the folder is scored
 * against the current one by filename tokens:
 *   - shared distinctive tokens (band / franchise / person names) are
 *     the main signal, weighted by rarity across the folder — a token
 *     only two files share ("switchfoot") means far more than one
 *     hundreds share ("live");
 *   - same subfolder is a solid bonus (a folder organised by person
 *     or event pairs within itself);
 *   - close numeric prefixes (0014_..., 0015_...) get a small bonus,
 *     never enough to beat a real token match.
 * Generic words (wallpaper, photo, img, top, bottom, ...) and pure
 * numbers are stripped before scoring. Ranking is deterministic:
 * score descending, ties broken by forward distance from the current
 * entry. The caller bounds-checks ranked candidates in order and
 * falls back to the old forward scan when nothing scores as a match.
 * No Android types here so it is unit-testable on the desktop JVM.
 */
public final class CollageMatch {
    /** Minimum score to count as a match (one shared rare token, or
     *  same subfolder, clears it; numeric proximity alone never does). */
    public static final int MATCH_MIN_SCORE = 12;

    private static final Set<String> GENERIC = new HashSet<>();
    static {
        String[] g = {"top", "bottom", "wallpaper", "wallpapers", "photo",
                "photos", "img", "image", "images", "pic", "pics",
                "picture", "pictures", "jpg", "jpeg", "png", "webp",
                "copy", "final", "edit", "edited", "hd", "uhd", "fhd",
                "the", "and", "of", "for", "with", "at", "in", "on",
                "by", "my", "me", "a", "an", "to", "from", "new", "old",
                // Scene/setting words: shared by unrelated pictures,
                // they must not outscore a shared name.
                "live", "concert", "album", "cover", "art", "studio",
                "beach", "birthday", "wedding", "christmas", "sunset",
                "night", "day", "home", "trip", "vacation", "party",
                "school", "park", "lake", "mountain", "city", "summer",
                "winter", "spring", "fall", "morning", "evening"};
        for (String s : g) GENERIC.add(s);
    }

    private CollageMatch() {}

    /**
     * Distinctive lowercase tokens of a filename / match text: split
     * on non-alphanumerics and camelCase humps, drop pure numbers,
     * generic words and 1-letter scraps. Alphanumeric names survive
     * ("u2" stays "u2"); "0014_Portal_wallpaper" -> {portal}.
     */
    public static Set<String> tokens(String text) {
        Set<String> out = new HashSet<>();
        if (text == null) return out;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i <= text.length(); i++) {
            char ch = i < text.length() ? text.charAt(i) : ' ';
            boolean alnum = Character.isLetterOrDigit(ch);
            boolean hump = alnum && Character.isUpperCase(ch)
                    && cur.length() > 0
                    && Character.isLowerCase(text.charAt(i - 1));
            if (!alnum || hump) {
                addToken(out, cur);
                cur.setLength(0);
            }
            if (alnum) cur.append(Character.toLowerCase(ch));
        }
        return out;
    }

    private static void addToken(Set<String> out, StringBuilder cur) {
        if (cur.length() < 2) return;
        String t = cur.toString();
        boolean allDigits = true;
        for (int i = 0; i < t.length(); i++) {
            if (!Character.isDigit(t.charAt(i))) { allDigits = false; break; }
        }
        if (allDigits || GENERIC.contains(t)) return;
        out.add(t);
    }

    /** Leading number of a prefix ("0014-portal" -> 14), else -1. */
    public static int numericPrefix(String prefix) {
        if (prefix == null) return -1;
        int i = 0;
        while (i < prefix.length() && Character.isDigit(prefix.charAt(i))) i++;
        if (i == 0 || i > 9) return -1;
        try {
            return Integer.parseInt(prefix.substring(0, i));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** One ranked candidate: entry index, score, shared tokens. */
    public static final class Ranked {
        public final int index;
        public final int score;
        public final List<String> shared;
        Ranked(int index, int score, List<String> shared) {
            this.index = index;
            this.score = score;
            this.shared = shared;
        }
    }

    /**
     * Rank every other entry against entries[current]. names[i] is the
     * match text (full filename(s) + subfolder), prefixes[i] the entry
     * prefix, folders[i] its subfolder ("" root, may be null).
     * Returns only candidates scoring > 0, best first; ties go to the
     * nearest forward neighbour so the choice is deterministic.
     */
    public static List<Ranked> rank(List<String> names, List<String> prefixes,
                                    List<String> folders, int current) {
        List<Ranked> out = new ArrayList<>();
        if (names == null || current < 0 || current >= names.size()) return out;
        int count = names.size();
        List<Set<String>> all = new ArrayList<>(count);
        Map<String, Integer> freq = new HashMap<>();
        for (int i = 0; i < count; i++) {
            Set<String> t = tokens(names.get(i));
            all.add(t);
            for (String tok : t) {
                Integer f = freq.get(tok);
                freq.put(tok, f == null ? 1 : f + 1);
            }
        }
        Set<String> curTokens = all.get(current);
        String curFolder = folderAt(folders, current);
        int curNum = numericPrefix(prefixAt(prefixes, current));
        for (int i = 0; i < count; i++) {
            if (i == current) continue;
            int score = 0;
            List<String> shared = new ArrayList<>();
            Set<String> usedCur = new HashSet<>();
            for (String tok : all.get(i)) {
                if (!curTokens.contains(tok)) continue;
                shared.add(tok);
                usedCur.add(tok);
                score += tokenScore(tok, freq, count);
            }
            // Compound names (v0.3.17): "powergirl" vs "power_girl"
            // share no exact token, so a character split across
            // naming styles never matched. A token that is the
            // prefix/suffix of a longer one (min 4 letters) counts
            // at 60% — prefix/suffix only, so a name buried inside
            // "meringue" still does not match.
            for (String tok : all.get(i)) {
                if (curTokens.contains(tok)) continue;
                for (String curTok : curTokens) {
                    if (usedCur.contains(curTok)) continue;
                    String shorter = tok.length() <= curTok.length()
                            ? tok : curTok;
                    String longer = shorter == tok ? curTok : tok;
                    if (shorter.length() < 4 || longer.length() - shorter.length() > 6) {
                        continue;
                    }
                    if (longer.startsWith(shorter) || longer.endsWith(shorter)) {
                        shared.add(shorter + "~" + longer);
                        usedCur.add(curTok);
                        score += tokenScore(shorter, freq, count) * 3 / 5;
                        break;
                    }
                }
            }
            String folder = folderAt(folders, i);
            if (!curFolder.isEmpty() && curFolder.equalsIgnoreCase(folder)) {
                score += 15;
            }
            int num = numericPrefix(prefixAt(prefixes, i));
            if (curNum >= 0 && num >= 0) {
                int diff = Math.abs(num - curNum);
                if (diff >= 1 && diff <= 3) score += 4 - diff;
            }
            if (score > 0) {
                Collections.sort(shared);
                out.add(new Ranked(i, score, shared));
            }
        }
        Collections.sort(out, new Comparator<Ranked>() {
            @Override public int compare(Ranked a, Ranked b) {
                if (a.score != b.score) return b.score - a.score;
                int da = forwardDist(current, a.index, count);
                int db = forwardDist(current, b.index, count);
                return da - db;
            }
        });
        return out;
    }

    private static int forwardDist(int current, int idx, int count) {
        int d = (idx - current) % count;
        return d <= 0 ? d + count : d;
    }

    /** One shared token's score: rare = strong, common = weak. */
    private static int tokenScore(String tok, Map<String, Integer> freq,
                                  int count) {
        int f = freq.get(tok) == null ? count : freq.get(tok);
        return 10 + (f <= 2 ? 10 : f <= 5 ? 6 : f <= 20 ? 3 : 0)
                + Math.min(tok.length(), 10) / 2;
    }

    private static String folderAt(List<String> folders, int i) {
        if (folders == null || i >= folders.size() || folders.get(i) == null) {
            return "";
        }
        return folders.get(i).trim();
    }

    private static String prefixAt(List<String> prefixes, int i) {
        if (prefixes == null || i >= prefixes.size()) return null;
        return prefixes.get(i);
    }

    /** Locale-stable lowercase for folder compare diagnostics. */
    static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.US);
    }
}
