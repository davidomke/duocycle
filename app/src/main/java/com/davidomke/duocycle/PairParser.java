package com.davidomke.duocycle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure-Java filename parsing (no Android deps) so it can be unit-tested on desktop. */
public final class PairParser {
    // NN-theme-top-1920x1080.jpg / bonus-couple-photos-bottom-1280x960.png / name-top.jpg
    private static final Pattern PAIR = Pattern.compile(
            "^(.+?)[-_](top|bottom)(?:[-_].*)?\\.(jpg|jpeg|png|webp)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IMAGE = Pattern.compile(
            "\\.(jpg|jpeg|png|webp)$", Pattern.CASE_INSENSITIVE);

    public static boolean isImage(String name) {
        return name != null && IMAGE.matcher(name).find();
    }

    /** Returns {prefix, "top"|"bottom"} or null if not a pair member. */
    public static String[] parsePairMember(String name) {
        if (name == null) return null;
        Matcher m = PAIR.matcher(name);
        if (!m.matches()) return null;
        return new String[]{m.group(1), m.group(2).toLowerCase()};
    }

    public static final class Result {
        /** prefix -> [topName, bottomName] (either may be null), sorted by prefix. */
        public final Map<String, String[]> pairs = new TreeMap<>();
        /** Image names that are not pair members, sorted. */
        public final List<String> singles = new ArrayList<>();
    }

    public static Result parse(List<String> names) {
        Result r = new Result();
        Map<String, String[]> found = new LinkedHashMap<>();
        for (String name : names) {
            if (!isImage(name)) continue;
            String[] pm = parsePairMember(name);
            if (pm == null) {
                r.singles.add(name);
            } else {
                String[] slot = found.get(pm[0]);
                if (slot == null) { slot = new String[2]; found.put(pm[0], slot); }
                int idx = "top".equals(pm[1]) ? 0 : 1;
                if (slot[idx] == null) slot[idx] = name; // first wins on duplicates
            }
        }
        r.pairs.putAll(found);
        java.util.Collections.sort(r.singles);
        return r;
    }
}
