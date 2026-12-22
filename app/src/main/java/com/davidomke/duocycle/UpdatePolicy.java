package com.davidomke.duocycle;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure update-version logic (no Android deps, desktop-tested).
 * Release tags look like "v0.3.7-20261225-0930" (version + build stamp)
 * or plain "v0.3.7". A tag is newer when its version is higher, or the
 * version ties and its build stamp is later than the running build's.
 */
public final class UpdatePolicy {
    private UpdatePolicy() {}

    /** Numeric dotted parts of a tag/version, e.g. "v0.3.7-x" -> [0,3,7]. */
    static List<Integer> versionParts(String s) {
        List<Integer> out = new ArrayList<>();
        if (s == null) return out;
        String v = s.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        int dash = v.indexOf('-');
        if (dash >= 0) v = v.substring(0, dash);
        for (String part : v.split("\\.")) {
            try {
                out.add(Integer.parseInt(part.replaceAll("[^0-9]", "")));
            } catch (Exception e) {
                out.add(0);
            }
        }
        return out;
    }

    /** Build stamp inside a tag ("v0.3.7-20261225-0930" -> "20261225-0930"), or "". */
    static String stampOf(String tag) {
        if (tag == null) return "";
        int dash = tag.indexOf('-');
        if (dash < 0 || dash == tag.length() - 1) return "";
        String s = tag.substring(dash + 1).trim();
        // Only accept stamp-shaped suffixes (digits and dashes).
        return s.matches("[0-9][0-9-]*") ? s : "";
    }

    /**
     * True when the release tag is newer than the running build.
     * currentVersion e.g. "0.3.6", currentStamp e.g. "20261222-1300".
     */
    public static boolean isNewer(String tag, String currentVersion, String currentStamp) {
        List<Integer> t = versionParts(tag);
        List<Integer> c = versionParts(currentVersion);
        if (t.isEmpty()) return false;
        int n = Math.max(t.size(), c.size());
        for (int i = 0; i < n; i++) {
            int tv = i < t.size() ? t.get(i) : 0;
            int cv = i < c.size() ? c.get(i) : 0;
            if (tv != cv) return tv > cv;
        }
        String ts = stampOf(tag);
        if (ts.isEmpty() || currentStamp == null) return false;
        return ts.compareTo(currentStamp) > 0;
    }
}
