package com.davidomke.duocycle;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.util.Log;
import android.widget.RemoteViews;

/**
 * Compact home-screen widget (v0.3.5, David's ask): one small row —
 * "‹ Prev" | current picture name | "Next ›". Nothing else: no photo,
 * countdown, star, or next-change text (those stay on the big
 * DuoCycle Countdown widget and in the app). Tapping the name opens
 * DuoCycle.
 *
 * Shares Store.advance/previous with the big widget, so Previous still
 * walks shown history and favorites boost applies the same. Every
 * repaint path goes through WidgetProvider.updateAll(), which repaints
 * BOTH widget types; the once-a-minute tick (owned by WidgetProvider)
 * runs while either widget exists.
 */
public class MiniWidgetProvider extends AppWidgetProvider {

    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        try {
            Store.log(ctx, "mini widget onUpdate ids=" + ids.length);
            for (int id : ids) mgr.updateAppWidget(id, buildViews(ctx, mgr, id));
            WidgetProvider.scheduleTick(ctx);
        } catch (Throwable t) {
            Store.log(ctx, "mini widget onUpdate failed: " + Log.getStackTraceString(t));
            try {
                for (int id : ids) mgr.updateAppWidget(id, fallbackViews(ctx));
            } catch (Throwable ignored) { }
        }
    }

    @Override public void onEnabled(Context ctx) {
        try {
            Store.log(ctx, "mini widget onEnabled (first mini placed)");
            WidgetProvider.updateAll(ctx);
        } catch (Throwable t) {
            Store.log(ctx, "mini widget onEnabled failed: " + Log.getStackTraceString(t));
        }
    }

    @Override public void onDisabled(Context ctx) {
        Store.log(ctx, "mini widget onDisabled (last mini removed)");
        WidgetProvider.cancelTickIfNoWidgets(ctx);
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        try {
            if (WidgetProvider.ACTION_NEXT.equals(action)) {
                Store.log(ctx, "mini widget Next tapped");
                Store.ensureSchedule(ctx);
                String name = Store.advance(ctx, "widget-next"); // also updateAll()
                DuoWallpaperService.redrawAll("widget-next");
                Store.log(ctx, "mini widget Next -> " + name);
                WidgetProvider.updateAll(ctx);
                return;
            }
            if (WidgetProvider.ACTION_PREV.equals(action)) {
                Store.log(ctx, "mini widget Prev tapped");
                Store.ensureSchedule(ctx);
                String name = Store.previous(ctx, "widget-prev"); // also updateAll()
                DuoWallpaperService.redrawAll("widget-prev");
                Store.log(ctx, "mini widget Prev -> " + name);
                WidgetProvider.updateAll(ctx);
                return;
            }
            super.onReceive(ctx, intent);
        } catch (Throwable t) {
            Store.log(ctx, "mini widget onReceive " + action + " failed: "
                    + Log.getStackTraceString(t));
            WidgetProvider.updateAll(ctx); // fail-safe views keep widgets alive
        }
    }

    /** Repaint every placed mini widget (no-op when none). */
    static void updateMini(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, MiniWidgetProvider.class));
            if (ids == null || ids.length == 0) return;
            for (int id : ids) mgr.updateAppWidget(id, buildViews(ctx, mgr, id));
        } catch (Throwable t) {
            Store.log(ctx, "mini widget updateMini failed: " + Log.getStackTraceString(t));
        }
    }

    static boolean hasWidgets(Context ctx) {
        try {
            int[] ids = AppWidgetManager.getInstance(ctx)
                    .getAppWidgetIds(new ComponentName(ctx, MiniWidgetProvider.class));
            return ids != null && ids.length > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr,
            int id, Bundle options) {
        try {
            mgr.updateAppWidget(id, buildViews(ctx, mgr, id));
        } catch (Throwable t) {
            Store.log(ctx, "mini widget resize failed: " + Log.getStackTraceString(t));
        }
    }

    /** Fail-safe like the big widget: any failure -> minimal valid layout. */
    private static RemoteViews buildViews(Context ctx, AppWidgetManager mgr, int id) {
        try {
            return buildViewsInner(ctx, mgr, id);
        } catch (Throwable t) {
            Store.log(ctx, "mini widget buildViews failed, using fallback layout: "
                    + Log.getStackTraceString(t));
            return fallbackViews(ctx);
        }
    }

    private static RemoteViews fallbackViews(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_mini_fallback);
        try {
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            v.setOnClickPendingIntent(R.id.widget_mini_fallback_root,
                    PendingIntent.getActivity(ctx, 8, open,
                            PendingIntent.FLAG_UPDATE_CURRENT
                                    | PendingIntent.FLAG_IMMUTABLE));
        } catch (Throwable ignored) {
            // Bare layout still adds.
        }
        return v;
    }

    private static RemoteViews buildViewsInner(Context ctx, AppWidgetManager mgr, int id) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_mini);
        // v0.3.8: scale text with placed height so a tall Mini (David's
        // S25+ placed it ~2 rows) fills instead of floating in the card.
        // Pills already stretch match_parent in the layout.
        int h = 40;
        try {
            Bundle o = mgr.getAppWidgetOptions(id);
            if (o != null) h = Math.max(h, o.getInt(
                    AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40));
        } catch (Throwable ignored) { }
        float pillSp = h >= 120 ? 20f : h >= 75 ? 18f : 15f;
        float nameSp = h >= 120 ? 22f : h >= 75 ? 18f : 15f;
        v.setTextViewTextSize(R.id.widget_mini_prev_button,
                TypedValue.COMPLEX_UNIT_SP, pillSp);
        v.setTextViewTextSize(R.id.widget_mini_next_button,
                TypedValue.COMPLEX_UNIT_SP, pillSp);
        v.setTextViewTextSize(R.id.widget_mini_current,
                TypedValue.COMPLEX_UNIT_SP, nameSp);
        Store.Entry cur = Store.currentEntry(ctx);
        // Same pretty pair name the big widget shows after "Now:";
        // wrappable() lets it break onto a 2nd line (v0.3.9).
        v.setTextViewText(R.id.widget_mini_current,
                cur == null ? "(no wallpapers)"
                        : WidgetText.wrappable(WidgetProvider.prettyName(cur.displayName())));

        // Tap the name (or card) -> open DuoCycle settings.
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, 8, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_mini_root, openPi);
        v.setOnClickPendingIntent(R.id.widget_mini_current, openPi);

        // Prev/Next target THIS receiver with distinct request codes, so
        // they never collide with the big widget's PendingIntents.
        Intent prev = new Intent(ctx, MiniWidgetProvider.class)
                .setAction(WidgetProvider.ACTION_PREV);
        v.setOnClickPendingIntent(R.id.widget_mini_prev_button,
                PendingIntent.getBroadcast(ctx, 6, prev,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE));
        Intent next = new Intent(ctx, MiniWidgetProvider.class)
                .setAction(WidgetProvider.ACTION_NEXT);
        v.setOnClickPendingIntent(R.id.widget_mini_next_button,
                PendingIntent.getBroadcast(ctx, 7, next,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE));
        return v;
    }
}
