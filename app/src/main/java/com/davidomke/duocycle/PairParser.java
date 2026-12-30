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
    // 0028_01_Top_Pixar_..._Jessie.jpg / 0028_02_Bottom_Pixar_..._Buzz.jpg (v0.3.31:
    // the 01/02 sequence before the role token differs, so these first parse to
    // different prefixes and are then merged by normalized base, see parse()).
    // The role word must be its own [-_]-delimited token, so "laptop"/"desktop"
    // never match: the separator has to sit immediately before top/bottom.
    private static final Pattern PAIR = Pattern.compile(
            "^(.+?)[-_](top|bottom)(?:[-_](.*))?\\.(jpg|jpeg|png|webp)$",
            Pattern.CASE_INSENSITIVE);
    // Top_0028_Jessie.jpg / Bottom-0028-Buzz.jpg (role token leading).
    private static final Pattern LEAD = Pattern.compile(
            "^(top|bottom)[-_](.+)\\.(jpg|jpeg|png|webp)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IMAGE = Pattern.compile(
            "\\.(jpg|jpeg|png|webp)$", Pattern.CASE_INSENSITIVE);
    // Trailing sequence token in a prefix: 0028_01 / scene-2 -> base 0028 / scene.
    private static final Pattern SEQ_TAIL = Pattern.compile("^(.+?)[-_]0?[12]$");

    public static boolean isImage(String name) {
        return name != null && IMAGE.matcher(name).find();
    }

    private static final class Member {
        String name;
        String prefix;   // text before the role token (or after it, when lead)
        String suffix;   // text after the role token ("" when none / lead)
        int role;        // 0 top, 1 bottom
        boolean lead;
    }

    private static Member member(String name) {
        if (name == null) return null;
        Matcher m = PAIR.matcher(name);
        if (m.matches()) {
            Member mb = new Member();
            mb.name = name;
            mb.prefix = m.group(1);
            mb.role = "top".equalsIgnoreCase(m.group(2)) ? 0 : 1;
            mb.suffix = m.group(3) == null ? "" : m.group(3);
            return mb;
        }
        m = LEAD.matcher(name);
        if (m.matches()) {
            Member mb = new Member();
            mb.name = name;
            mb.role = "top".equalsIgnoreCase(m.group(1)) ? 0 : 1;
            mb.prefix = m.group(2);
            mb.suffix = "";
            mb.lead = true;
            return mb;
        }
        return null;
    }

    /** Returns {prefix, "top"|"bottom"} or null if not a pair member. */
    public static String[] parsePairMember(String name) {
        Member mb = member(name);
        if (mb == null) return null;
        return new String[]{mb.prefix, mb.role == 0 ? "top" : "bottom"};
    }

    public static final class Result {
        /** prefix -> [topName, bottomName] (either may be null), sorted by prefix. */
        public final Map<String, String[]> pairs = new TreeMap<>();
        /** Image names that are not pair members, sorted. */
        public final List<String> singles = new ArrayList<>();
    }

    private static final class Group {
        String key;                 // exact prefix (display/key for the entry)
        final Member[] slot = new Member[2];
        boolean half() { return (slot[0] == null) != (slot[1] == null); }
        Member only() { return slot[0] != null ? slot[0] : slot[1]; }
    }

    /** Prefix with a trailing 01/02 sequence token removed, or null if none. */
    private static String normalizedBase(String prefix) {
        Matcher m = SEQ_TAIL.matcher(prefix);
        return m.matches() ? m.group(1) : null;
    }

    private static String[] tokens(String s) {
        if (s == null || s.isEmpty()) return new String[0];
        return s.toLowerCase().split("[-_]+");
    }

    /** Leading tokens two suffixes share (the shared stem after the role word). */
    private static int sharedStem(Member a, Member b) {
        String[] ta = tokens(a.lead ? a.prefix : a.suffix);
        String[] tb = tokens(b.lead ? b.prefix : b.suffix);
        int n = 0;
        while (n < ta.length && n < tb.length && ta[n].equals(tb[n])) n++;
        return n;
    }

    /**
     * Merge key for an orphan half-pair, or null when it should stay alone.
     * 0028_01_Top_Pixar_... / 0028_02_Bottom_Pixar_... -> "0028";
     * scene_1-top / scene_2-bottom -> "scene";
     * Top_0028_Jessie / Bottom_0028_Buzz -> "0028" (leading id of the rest).
     */
    private static String mergeKey(Group g) {
        Member mb = g.only();
        String base = normalizedBase(mb.prefix);
        if (base != null) return base.toLowerCase();
        if (mb.lead) {
            String[] t = tokens(mb.prefix);
            if (t.length > 1 && t[0].matches("\\d+")) return t[0];
        }
        return null;
    }

    /**
     * Guard against false merges: a purely numeric base (0028) needs a shared
     * stem after the role word (Pixar_Phone_... on both halves); a named base
     * (scene) or an empty suffix on either side is evidence enough.
     */
    private static boolean mergeOk(Group top, Group bottom, String key) {
        Member a = top.only(), b = bottom.only();
        if (key.matches(".*[a-z].*")) return true;
        if ((!a.lead && a.suffix.isEmpty()) || (!b.lead && b.suffix.isEmpty())) return true;
        return sharedStem(a, b) >= 1;
    }

    public static Result parse(List<String> names) {
        Result r = new Result();
        Map<String, Group> found = new LinkedHashMap<>();
        for (String name : names) {
            if (!isImage(name)) continue;
            Member mb = member(name);
            if (mb == null) {
                r.singles.add(name);
            } else {
                Group g = found.get(mb.prefix);
                if (g == null) { g = new Group(); g.key = mb.prefix; found.put(mb.prefix, g); }
                if (g.slot[mb.role] == null) g.slot[mb.role] = mb; // first wins
            }
        }
        // Second pass (v0.3.31): merge orphan half-pairs whose prefixes differ
        // only by the 01/02 sequence token (0028_01_Top_...Jessie with
        // 0028_02_Bottom_...Buzz). Exact-prefix pairs are never touched, and a
        // merge only happens when exactly one orphan top and one orphan bottom
        // share the normalized base, so existing packs parse identically.
        Map<String, List<Group>> orphans = new LinkedHashMap<>();
        for (Group g : found.values()) {
            if (!g.half()) continue;
            String key = mergeKey(g);
            if (key == null) continue;
            List<Group> list = orphans.get(key);
            if (list == null) { list = new ArrayList<>(); orphans.put(key, list); }
            list.add(g);
        }
        for (Map.Entry<String, List<Group>> e : orphans.entrySet()) {
            Group top = null, bottom = null;
            boolean ambiguous = false;
            for (Group g : e.getValue()) {
                if (g.slot[0] != null) { if (top != null) ambiguous = true; top = g; }
                else { if (bottom != null) ambiguous = true; bottom = g; }
            }
            if (ambiguous || top == null || bottom == null) continue;
            if (!mergeOk(top, bottom, e.getKey())) continue;
            // Entry key: the normalized base in the top half's own casing
            // (0028_01 -> 0028), disambiguated if another entry owns it.
            String base = normalizedBase(top.key);
            String key = base != null ? base : e.getKey();
            if (found.containsKey(key) && found.get(key) != top && found.get(key) != bottom) {
                key = key + "-" + top.only().suffix;
            }
            Group merged = new Group();
            merged.key = key;
            merged.slot[0] = top.slot[0];
            merged.slot[1] = bottom.slot[1];
            found.remove(top.key);
            found.remove(bottom.key);
            found.put(key, merged);
        }
        for (Group g : found.values()) {
            r.pairs.put(g.key, new String[]{
                    g.slot[0] != null ? g.slot[0].name : null,
                    g.slot[1] != null ? g.slot[1].name : null});
        }
        java.util.Collections.sort(r.singles);
        return r;
    }
}
