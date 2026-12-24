package com.davidomke.duocycle;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

/**
 * Notification-shade controls (v0.3.26): one ongoing, silent,
 * low-importance notification with the current picture name and
 * Prev / Star / Next actions, for flipping the wallpaper without
 * unlocking to a widget or opening the app.
 *
 * Lifecycle, deliberately no foreground service: the wallpaper service
 * is already running while DuoCycle is the wallpaper, and every change
 * path (advance/previous/star/interval/settings) already funnels
 * through WidgetProvider.updateAll(), which now also refreshes this
 * notification. If the process dies the notification stays posted by
 * the system and its action PendingIntents restart the process into
 * ControlReceiver, so the buttons keep working. Toggling off, losing
 * the permission, or switching to another wallpaper cancels it
 * (NotifyPolicy.decision). Service onDestroy cancels too, and onCreate
 * reposts, so an install-over restart restores it.
 *
 * Privacy: VISIBILITY_PRIVATE with a generic public version, so the
 * lock screen never shows a (possibly family) picture filename.
 */
public final class NotificationControls {
    public static final String ACTION_NEXT = "com.davidomke.duocycle.NOTIF_NEXT";
    public static final String ACTION_PREV = "com.davidomke.duocycle.NOTIF_PREV";
    public static final String ACTION_FAV = "com.davidomke.duocycle.NOTIF_FAV";

    private static final String CHANNEL_ID = "duocycle_controls";
    private static final int NOTIF_ID = 2601;

    private NotificationControls() {}

    /** POST_NOTIFICATIONS granted? (Pre-33: install-time, always true.) */
    public static boolean permissionOk(Context ctx) {
        if (!NotifyPolicy.needsRuntimePermission(Build.VERSION.SDK_INT)) return true;
        try {
            return ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Is DuoCycle the active live wallpaper right now? */
    public static boolean wallpaperIsOurs(Context ctx) {
        try {
            WallpaperManager wm = WallpaperManager.getInstance(ctx);
            WallpaperInfo info = wm != null ? wm.getWallpaperInfo() : null;
            if (info == null) return false;
            ComponentName comp = info.getComponent();
            return comp != null
                    && ctx.getPackageName().equals(comp.getPackageName())
                    && DuoWallpaperService.class.getName().equals(comp.getClassName());
        } catch (Throwable t) {
            Store.log(ctx, "wallpaperIsOurs check failed: " + t);
            return false;
        }
    }

    /** Current NotifyPolicy decision, for the settings card/diagnostics. */
    public static int decision(Context ctx) {
        return NotifyPolicy.decision(Store.notificationControls(ctx),
                Build.VERSION.SDK_INT, permissionOk(ctx), wallpaperIsOurs(ctx));
    }

    /**
     * Post/update the notification if policy says show, cancel it
     * otherwise. Safe to call from anywhere, any number of times:
     * same ID, onlyAlertOnce, no sound/vibration ever.
     */
    public static void refresh(Context ctx) {
        try {
            refreshInner(ctx);
        } catch (Throwable t) {
            Store.log(ctx, "notification refresh failed: "
                    + Log.getStackTraceString(t));
        }
    }

    private static void refreshInner(Context ctx) {
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (decision(ctx) != NotifyPolicy.SHOW) {
            nm.cancel(NOTIF_ID);
            return;
        }
        ensureChannel(nm);

        Store.Entry cur = Store.currentEntry(ctx);
        String name = cur == null ? null
                : WidgetProvider.prettyName(cur.displayName());
        boolean starred = Store.isStarred(ctx, cur);
        boolean boosted = Store.isBoosted(ctx, cur);

        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, 11, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_duocycle)
                .setContentTitle(NotifyPolicy.title(name))
                .setContentText(NotifyPolicy.body(
                        Countdown.formatNextChange(System.currentTimeMillis(),
                                Store.nextChange(ctx)),
                        boosted))
                .setSubText("DuoCycle")
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setColor(0xFF7C4DDC)
                .addAction(action(ctx, 12, ACTION_PREV, "‹ Prev"))
                .addAction(action(ctx, 13, ACTION_FAV,
                        NotifyPolicy.starLabel(starred, boosted)))
                .addAction(action(ctx, 14, ACTION_NEXT, "Next ›"));
        // Lock screen shows this generic version, never the filename.
        b.setPublicVersion(new Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_duocycle)
                .setContentTitle("DuoCycle")
                .setContentText("Wallpaper controls")
                .setContentIntent(openPi)
                .build());
        nm.notify(NOTIF_ID, b.build());
    }

    private static Notification.Action action(Context ctx, int requestCode,
                                              String action, String label) {
        Intent intent = new Intent(ctx, ControlReceiver.class).setAction(action);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(
                android.R.drawable.ic_menu_gallery, label, pi).build();
    }

    private static void ensureChannel(NotificationManager nm) {
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                "Wallpaper controls", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Prev / star / next buttons for the current wallpaper");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    /** Remove the notification unconditionally (toggle off, service end). */
    public static void cancel(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Throwable ignored) { }
    }

    /**
     * Notification action buttons. Exported=false in the manifest; the
     * PendingIntents above are the only way in. Each action funnels
     * into the same Store paths the widgets use, then repaints widgets
     * + this notification via updateAll().
     */
    public static class ControlReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context ctx, Intent intent) {
            String action = intent != null ? intent.getAction() : null;
            try {
                if (ACTION_NEXT.equals(action)) {
                    Store.log(ctx, "notification Next tapped");
                    Store.ensureSchedule(ctx);
                    String name = Store.advance(ctx, "notification-next");
                    DuoWallpaperService.redrawAll("notification-next");
                    Store.log(ctx, "notification Next -> " + name);
                } else if (ACTION_PREV.equals(action)) {
                    Store.log(ctx, "notification Prev tapped");
                    Store.ensureSchedule(ctx);
                    String name = Store.previous(ctx, "notification-prev");
                    DuoWallpaperService.redrawAll("notification-prev");
                    Store.log(ctx, "notification Prev -> " + name);
                } else if (ACTION_FAV.equals(action)) {
                    Store.log(ctx, "notification star tapped");
                    Store.Entry cur = Store.currentEntry(ctx);
                    Boolean nowStarred =
                            Store.toggleFavoriteCurrent(ctx, "notification-star");
                    if (nowStarred != null && cur != null) {
                        String name = WidgetProvider.prettyName(cur.displayName());
                        Toast.makeText(ctx, nowStarred
                                        ? "★ Favorited: " + name
                                        : "Removed star: " + name
                                                + (Store.isBoosted(ctx, cur)
                                                        ? " (still auto-favorite by name)"
                                                        : ""),
                                Toast.LENGTH_SHORT).show();
                    }
                } else {
                    return;
                }
                WidgetProvider.updateAll(ctx); // widgets + this notification
            } catch (Throwable t) {
                Store.log(ctx, "notification action " + action + " failed: "
                        + Log.getStackTraceString(t));
                refresh(ctx);
            }
        }
    }
}
