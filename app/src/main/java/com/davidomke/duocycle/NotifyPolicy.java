package com.davidomke.duocycle;

/**
 * Pure notification-controls policy (v0.3.26, no Android imports) so the
 * show/hide decision and labels can be desktop-tested. The Android side
 * (channel, builder, PendingIntents) lives in NotificationControls.
 *
 * The ongoing notification is opt-in (default off): a permanent shade
 * entry is exactly the kind of thing that must never appear unasked.
 * It only shows while DuoCycle is actually the live wallpaper — if the
 * user switches wallpapers, stale Prev/Next buttons would be a lie.
 */
public final class NotifyPolicy {
    private NotifyPolicy() {}

    /** POST_NOTIFICATIONS became a runtime permission in Android 13. */
    public static final int RUNTIME_PERMISSION_SDK = 33;

    /** Why the notification is or isn't showing, for UI + diagnostics. */
    public static final int SHOW = 0;
    public static final int HIDDEN_OFF = 1;
    public static final int HIDDEN_NO_PERMISSION = 2;
    public static final int HIDDEN_NOT_WALLPAPER = 3;

    public static boolean needsRuntimePermission(int sdkInt) {
        return sdkInt >= RUNTIME_PERMISSION_SDK;
    }

    /**
     * @param enabled        the in-app toggle (explicit user choice)
     * @param sdkInt         Build.VERSION.SDK_INT
     * @param permissionOk   POST_NOTIFICATIONS granted (ignored pre-33,
     *                       where install-time permission applies; the
     *                       user can still mute the channel in Settings)
     * @param wallpaperIsOurs DuoCycle is the active live wallpaper
     */
    public static int decision(boolean enabled, int sdkInt,
                               boolean permissionOk, boolean wallpaperIsOurs) {
        if (!enabled) return HIDDEN_OFF;
        if (needsRuntimePermission(sdkInt) && !permissionOk)
            return HIDDEN_NO_PERMISSION;
        if (!wallpaperIsOurs) return HIDDEN_NOT_WALLPAPER;
        return SHOW;
    }

    public static boolean shouldShow(boolean enabled, int sdkInt,
                                     boolean permissionOk, boolean wallpaperIsOurs) {
        return decision(enabled, sdkInt, permissionOk, wallpaperIsOurs) == SHOW;
    }

    /** Plain-language status for the settings card + diagnostics. */
    public static String statusLine(int decision) {
        switch (decision) {
            case SHOW:
                return "On — Prev / ★ / Next are in your notification shade.";
            case HIDDEN_NO_PERMISSION:
                return "On, but Android hasn't allowed DuoCycle notifications "
                        + "yet. Tap the switch off and on to be asked again, "
                        + "or allow them in system Settings → Apps → DuoCycle "
                        + "→ Notifications.";
            case HIDDEN_NOT_WALLPAPER:
                return "On — it appears once DuoCycle is set as your live "
                        + "wallpaper, and goes away if you switch wallpapers.";
            case HIDDEN_OFF:
            default:
                return "Off. Turn it on for Prev / ★ / Next buttons in the "
                        + "notification shade, with the current picture name.";
        }
    }

    /** Star action label mirrors the widget's star states. */
    public static String starLabel(boolean starred, boolean boosted) {
        if (starred) return "★ Starred";
        if (boosted) return "★ Favorite";
        return "☆ Star";
    }

    /** Notification title: the showing picture, or a sane placeholder. */
    public static String title(String prettyName) {
        if (prettyName == null || prettyName.trim().isEmpty())
            return "DuoCycle";
        return prettyName.trim();
    }

    /** Notification body: next-change countdown + favorite marker. */
    public static String body(String nextChangeText, boolean favorite) {
        String base = nextChangeText == null || nextChangeText.isEmpty()
                ? "Wallpaper controls" : capitalize(nextChangeText);
        return favorite ? base + "  •  ★ favorite" : base;
    }

    private static String capitalize(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
