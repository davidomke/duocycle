package com.davidomke.duocycle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Shuffle-without-repeats bag (v0.3.30): every picture shows once
 * before any repeats. Pure logic over entry keys (pair prefixes /
 * single filenames — the same identity stars use), so it is unit
 * tested on the desktop like the other policies.
 *
 * The bag holds the keys NOT yet shown this round, in draw order.
 * A separate "known" list remembers every key the folder held at
 * the last reconcile, which is how a rescan tells a genuinely new
 * picture (add it to the remaining bag) from one already shown
 * this round (leave it out until the bag refills).
 */
public final class ShuffleBag {
    private ShuffleBag() {}

    /** One draw: the key to show next (null when nothing can be
     *  drawn, e.g. a one-picture folder), the bag afterwards, and
     *  whether this draw refilled an exhausted bag. */
    public static final class Draw {
        public final String key;
        public final List<String> bag;
        public final boolean refilled;
        Draw(String key, List<String> bag, boolean refilled) {
            this.key = key;
            this.bag = bag;
            this.refilled = refilled;
        }
    }

    /** Newline-joined storage form. Keys never contain newlines
     *  (entry prefixes are filenames / pair prefixes). */
    public static String encode(List<String> keys) {
        StringBuilder sb = new StringBuilder();
        if (keys != null) {
            for (String k : keys) {
                if (k == null || k.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(k.replace('\n', ' '));
            }
        }
        return sb.toString();
    }

    /** Parse the storage form; blanks dropped, duplicates keep first. */
    public static List<String> decode(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        Set<String> seen = new HashSet<>();
        for (String line : raw.split("\n")) {
            if (line.isEmpty() || !seen.add(line)) continue;
            out.add(line);
        }
        return out;
    }

    /** Fisher-Yates shuffled copy; input untouched, nulls/blanks/dupes dropped. */
    public static List<String> shuffled(List<String> keys, Random r) {
        List<String> out = dedupe(keys);
        for (int i = out.size() - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            String t = out.get(i);
            out.set(i, out.get(j));
            out.set(j, t);
        }
        return out;
    }

    /** Fresh bag for a folder: everything except the showing picture
     *  (it has, by definition, shown this round), shuffled. */
    public static List<String> freshBag(List<String> allKeys, String currentKey,
                                        Random r) {
        List<String> pool = dedupe(allKeys);
        pool.remove(currentKey);
        return shuffled(pool, r);
    }

    /**
     * Draw the next key. The showing picture never draws (and is
     * dropped from the bag if present — it has shown). When the bag
     * runs out it refills with every key except the showing one, so
     * a picture can only repeat after the whole folder has shown,
     * and never twice in a row across the refill boundary.
     */
    public static Draw draw(List<String> bag, List<String> allKeys,
                            String currentKey, Random r) {
        Set<String> valid = new HashSet<>(dedupe(allKeys));
        List<String> remaining = new ArrayList<>();
        if (bag != null) {
            Set<String> seen = new HashSet<>();
            for (String k : bag) {
                if (k == null || k.equals(currentKey)) continue;
                if (valid.contains(k) && seen.add(k)) remaining.add(k);
            }
        }
        boolean refilled = false;
        if (remaining.isEmpty()) {
            remaining = freshBag(allKeys, currentKey, r);
            refilled = true;
            if (remaining.isEmpty()) return new Draw(null, remaining, refilled);
        }
        String key = remaining.remove(0);
        return new Draw(key, remaining, refilled);
    }

    /** Remove a key shown by another path (favorites boost, manager
     *  tap-to-show) so the bag doesn't serve it again this round. */
    public static List<String> removeKey(List<String> bag, String key) {
        List<String> out = new ArrayList<>();
        if (bag != null) {
            for (String k : bag) {
                if (k != null && !k.equals(key)) out.add(k);
            }
        }
        return out;
    }

    /**
     * Reconcile the bag with a rescanned folder: keys that left the
     * folder drop out; keys that are new since the last reconcile
     * (not in {@code knownKeys}) join the remaining bag at shuffled
     * positions; keys already shown this round stay out. With no
     * known list (first enable), this is a fresh bag. The showing
     * picture is never added.
     */
    public static List<String> reconcile(List<String> bag, List<String> knownKeys,
                                         List<String> allKeys, String currentKey,
                                         Random r) {
        List<String> all = dedupe(allKeys);
        if (knownKeys == null || knownKeys.isEmpty()) {
            return freshBag(all, currentKey, r);
        }
        Set<String> valid = new HashSet<>(all);
        Set<String> known = new HashSet<>(knownKeys);
        List<String> remaining = new ArrayList<>();
        Set<String> inBag = new HashSet<>();
        if (bag != null) {
            for (String k : bag) {
                if (k != null && valid.contains(k) && inBag.add(k)) remaining.add(k);
            }
        }
        List<String> fresh = new ArrayList<>();
        for (String k : all) {
            if (!known.contains(k) && !inBag.contains(k)
                    && !k.equals(currentKey)) {
                fresh.add(k);
            }
        }
        // New pictures slot into the remaining bag at random spots,
        // so a rescan doesn't dump them all at the front or back.
        for (String k : shuffled(fresh, r)) {
            remaining.add(r.nextInt(remaining.size() + 1), k);
        }
        return remaining;
    }

    private static List<String> dedupe(List<String> keys) {
        List<String> out = new ArrayList<>();
        if (keys == null) return out;
        Set<String> seen = new HashSet<>();
        for (String k : keys) {
            if (k == null || k.isEmpty() || !seen.add(k)) continue;
            out.add(k);
        }
        return out;
    }
}
