package com.davidomke.duocycle;

/**
 * Pure text helpers for the widgets (unit-tested, no Android deps).
 */
public final class WidgetText {
    private WidgetText() {}

    /**
     * Insert zero-width spaces at natural break points so a long file
     * name wraps onto a second line instead of middle-ellipsizing into
     * one solid line (David, S25+ v0.3.8: "0014_Po...llpaper").
     * Breaks go after '_' and '-', and before an uppercase letter that
     * follows a lowercase letter or digit (camelCase humps). The visible
     * characters are unchanged; ellipsize="end" still trims whatever
     * cannot fit in the widget's maxLines.
     */
    public static String wrappable(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (i > 0 && Character.isUpperCase(c)) {
                char prev = s.charAt(i - 1);
                if (Character.isLowerCase(prev) || Character.isDigit(prev)) {
                    out.append('\u200B');
                }
            }
            out.append(c);
            if (c == '_' || c == '-') out.append('\u200B');
        }
        return out.toString();
    }
}
