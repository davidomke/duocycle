package com.davidomke.duocycle;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;
import android.widget.RemoteViews;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Combined home-screen widget: countdown photo on top, wallpaper
 * strip below with the
 * current pair, time to next change, and Prev/Next buttons.
 *
 * Refresh strategy (battery-sane, no exact-alarm permission):
 *  - updatePeriodMillis=30min in the provider XML as a system backstop;
 *  - a non-wakeup inexact AlarmManager.setWindow() tick aimed at the next
 *    minute boundary, rescheduled on every render, only while at least one
 *    widget (big or Mini) exists. RTC (not RTC_WAKEUP) so it never wakes a
 *    sleeping phone just to repaint text; in Doze it is deferred, fine.
 *  - immediate updateAll() on pair advance (Store.advance), Next tap, and
 *    any widget setting change in the app. updateAll() repaints BOTH this
 *    widget and the compact MiniWidgetProvider (v0.3.5).
 */
public class WidgetProvider extends AppWidgetProvider {
    public static final String ACTION_NEXT = "com.davidomke.duocycle.WIDGET_NEXT";
    public static final String ACTION_PREV = "com.davidomke.duocycle.WIDGET_PREV";
    public static final String ACTION_FAV = "com.davidomke.duocycle.WIDGET_FAV";
    public static final String ACTION_TICK = "com.davidomke.duocycle.WIDGET_TICK";

    // Star tiers (v0.3.28): gold filled = gold tier (manual or
    // priority-name auto-gold), silver filled = silver tier, pale
    // outline = no tier. Tap cycles none -> silver -> gold -> none.
    static final int STAR_GOLD = Color.rgb(255, 201, 77);
    static final int STAR_SILVER = Color.rgb(192, 200, 216);
    static final int STAR_OFF = Color.rgb(200, 205, 225);

    private static Bitmap cachedPhoto;
    private static String cachedPhotoKey = "";
    private static String lastLoggedPhotoKey = "";

    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        try {
            Store.log(ctx, "widget onUpdate ids=" + ids.length);
            for (int id : ids) mgr.updateAppWidget(id, buildViews(ctx));
            scheduleTick(ctx);
        } catch (Throwable t) {
            // buildViews is fail-safe; this guards the manager calls too.
            Store.log(ctx, "widget onUpdate failed: " + Log.getStackTraceString(t));
            try {
                for (int id : ids) mgr.updateAppWidget(id, fallbackViews(ctx));
            } catch (Throwable ignored) { }
        }
    }

    @Override public void onEnabled(Context ctx) {
        try {
            Store.log(ctx, "widget onEnabled (first widget placed)");
            updateAll(ctx);
        } catch (Throwable t) {
            Store.log(ctx, "widget onEnabled failed: " + Log.getStackTraceString(t));
        }
    }

    @Override public void onDisabled(Context ctx) {
        Store.log(ctx, "widget onDisabled (last big widget removed)");
        cancelTickIfNoWidgets(ctx);
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        try {
            onReceiveInner(ctx, intent, action);
        } catch (Throwable t) {
            Store.log(ctx, "widget onReceive " + action + " failed: "
                    + Log.getStackTraceString(t));
            updateAll(ctx); // buildViews fail-safe keeps the widget alive
        }
    }

    private void onReceiveInner(Context ctx, Intent intent, String action) {
        if (ACTION_NEXT.equals(action)) {
            Store.log(ctx, "widget Next tapped");
            Store.ensureSchedule(ctx);
            String name = Store.advance(ctx, "widget-next"); // also updateAll()
            // Engines redraw via the service prefs listener; redrawAll covers
            // the same-process case immediately. No-op if service not running.
            DuoWallpaperService.redrawAll("widget-next");
            Store.log(ctx, "widget Next -> " + name);
            updateAll(ctx);
            return;
        }
        if (ACTION_PREV.equals(action)) {
            Store.log(ctx, "widget Prev tapped");
            Store.ensureSchedule(ctx);
            String name = Store.previous(ctx, "widget-prev"); // also updateAll()
            DuoWallpaperService.redrawAll("widget-prev");
            Store.log(ctx, "widget Prev -> " + name);
            updateAll(ctx);
            return;
        }
        if (ACTION_FAV.equals(action)) {
            Store.log(ctx, "widget star tapped");
            Store.Entry cur = Store.currentEntry(ctx);
            Integer tier = Store.cycleTierCurrent(ctx, "widget-star");
            if (tier != null && cur != null) {
                String name = prettyName(cur.displayName());
                String msg = tier == FavoritesPolicy.TIER_GOLD
                        ? "★ Gold favorite: " + name
                        : tier == FavoritesPolicy.TIER_SILVER
                                ? "★ Silver favorite: " + name
                                : "Removed star: " + name;
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
            }
            updateAll(ctx);
            return;
        }
        if (ACTION_TICK.equals(action)) {
            // Keep the schedule honest even if the wallpaper service was
            // killed: if a change is due, advance once, then repaint.
            Store.ensureSchedule(ctx);
            if (Store.advanceIfDue(ctx)) {
                DuoWallpaperService.redrawAll("widget-tick-interval");
            }
            updateAll(ctx);
            return;
        }
        super.onReceive(ctx, intent);
    }

    /**
     * Repaint every placed widget of BOTH types (big + Mini, no-op for a
     * type with none placed) and re-arm the tick. Every change path —
     * advance/previous/star/interval tick/folder/settings — funnels here,
     * so the two widgets can never disagree about what's showing.
     */
    public static void updateAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, WidgetProvider.class));
            if (ids != null && ids.length > 0) {
                RemoteViews views = buildViews(ctx);
                for (int id : ids) mgr.updateAppWidget(id, views);
            }
        } catch (Throwable t) {
            Store.log(ctx, "widget updateAll failed: " + Log.getStackTraceString(t));
        }
        MiniWidgetProvider.updateMini(ctx);
        // v0.3.26: every change path funnels here, so the notification
        // shade controls (if enabled) always name the showing picture.
        NotificationControls.refresh(ctx);
        scheduleTick(ctx);
    }

    static boolean hasWidgets(Context ctx) {
        try {
            int[] ids = AppWidgetManager.getInstance(ctx)
                    .getAppWidgetIds(new ComponentName(ctx, WidgetProvider.class));
            return ids != null && ids.length > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Fail-safe: ANY failure building the full widget returns a minimal
     * valid RemoteViews (LinearLayout+TextView) and logs the stack trace,
     * so our code can never again make the launcher refuse the widget
     * ("Couldn't add widget", build 20261219-2009: plain View scrim).
     */
    private static RemoteViews buildViews(Context ctx) {
        try {
            return buildViewsInner(ctx);
        } catch (Throwable t) {
            Store.log(ctx, "widget buildViews failed, using fallback layout: "
                    + Log.getStackTraceString(t));
            return fallbackViews(ctx);
        }
    }

    private static RemoteViews fallbackViews(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_fallback);
        try {
            v.setTextViewText(R.id.widget_fallback_text,
                    "DuoCycle — " + Countdown.formatRemaining(
                            System.currentTimeMillis(), Store.widgetTarget(ctx))
                            + "\ntap to open");
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            v.setOnClickPendingIntent(R.id.widget_fallback_root,
                    PendingIntent.getActivity(ctx, 1, open,
                            PendingIntent.FLAG_UPDATE_CURRENT
                                    | PendingIntent.FLAG_IMMUTABLE));
        } catch (Throwable ignored) {
            // Even the fallback extras failed; the bare layout still adds.
        }
        return v;
    }

    private static RemoteViews buildViewsInner(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_duocycle);
        long now = System.currentTimeMillis();
        long target = Store.widgetTarget(ctx);

        Store.Entry cur = Store.currentEntry(ctx);
        Bitmap photo = loadPhoto(ctx, cur);
        if (photo != null) v.setImageViewBitmap(R.id.widget_photo, photo);

        v.setTextViewText(R.id.widget_title, Store.widgetTitle(ctx));
        v.setTextViewText(R.id.widget_date,
                new SimpleDateFormat("MMM d", Locale.US).format(new Date(target)));
        v.setTextViewText(R.id.widget_remaining, Countdown.formatRemaining(now, target));

        v.setTextViewText(R.id.widget_current,
                "Now: " + (cur == null ? "(no wallpapers)"
                        : WidgetText.wrappable(prettyName(cur.displayName()))));
        v.setTextViewText(R.id.widget_next_change,
                Countdown.formatNextChange(now, Store.nextChange(ctx)));

        // Tap photo/body -> open DuoCycle settings.
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_root, openPi);
        v.setOnClickPendingIntent(R.id.widget_photo_area, openPi);

        // Next button -> advance exactly like in-app "Next pair now".
        Intent next = new Intent(ctx, WidgetProvider.class).setAction(ACTION_NEXT);
        PendingIntent nextPi = PendingIntent.getBroadcast(ctx, 2, next,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_next_button, nextPi);

        // Prev button -> step back through shown history (v0.3.3).
        Intent prev = new Intent(ctx, WidgetProvider.class).setAction(ACTION_PREV);
        PendingIntent prevPi = PendingIntent.getBroadcast(ctx, 4, prev,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_prev_button, prevPi);

        // Star button -> cycle the current pair's tier (v0.3.28).
        int tier = Store.tierOf(ctx, cur);
        v.setTextViewText(R.id.widget_fav_button,
                tier != FavoritesPolicy.TIER_NONE ? "★" : "☆");
        v.setTextColor(R.id.widget_fav_button,
                tier == FavoritesPolicy.TIER_GOLD ? STAR_GOLD
                        : tier == FavoritesPolicy.TIER_SILVER ? STAR_SILVER
                        : STAR_OFF);
        Intent fav = new Intent(ctx, WidgetProvider.class).setAction(ACTION_FAV);
        PendingIntent favPi = PendingIntent.getBroadcast(ctx, 5, fav,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_fav_button, favPi);
        return v;
    }

    /** "19-alex-and-sam" -> "Alex and sam"; keep it short for the strip. */
    static String prettyName(String prefix) {
        if (prefix == null) return "";
        String s = prefix.replaceFirst("^\\d+-", "").replace('-', ' ').trim();
        if (s.isEmpty()) return prefix;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * Widget top image. Source setting (default: active wallpaper):
     *  - active: the background currently on screen (pair top image on a
     *    dual-screen Duo; the shown single image on a phone, honoring the
     *    top/bottom/alternate picker). Falls back to the countdown photo,
     *    then the bundled default, if decode/permission fails.
     *  - countdown: user-picked photo copy, else bundled default.
     * Decoded capped (640x480 RGB_565) for RemoteViews parcel safety and
     * cached by key, so the once-a-minute tick never re-decodes.
     */
    private static synchronized Bitmap loadPhoto(Context ctx, Store.Entry cur) {
        int mode = Store.widgetPhotoSource(ctx);
        String itemName = cur == null ? "(none)" : cur.displayName();
        String activeUri = mode == Store.PHOTO_ACTIVE ? Store.widgetActiveUri(ctx) : null;
        File custom = Store.widgetPhotoFile(ctx);
        String countdownKey = custom.exists()
                ? "custom:" + custom.lastModified() + ":" + custom.length()
                : "asset:default";
        String key = mode == Store.PHOTO_ACTIVE
                ? "active:" + activeUri
                : "countdown:" + countdownKey;

        if (!key.equals(lastLoggedPhotoKey)) {
            lastLoggedPhotoKey = key;
            Store.log(ctx, "widget photo source=" + Store.widgetPhotoSourceName(ctx)
                    + " item=" + itemName
                    + (mode == Store.PHOTO_ACTIVE ? " uri=" + activeUri : ""));
        }
        if (cachedPhoto != null && key.equals(cachedPhotoKey)) return cachedPhoto;

        Bitmap bmp = null;
        if (mode == Store.PHOTO_ACTIVE && activeUri != null) {
            bmp = Img.decodeCapped(ctx, activeUri, 640, 480);
            if (bmp == null) {
                Store.log(ctx, "widget active-wallpaper decode failed for " + itemName
                        + ", falling back to countdown photo");
            }
        }
        if (bmp == null && custom.exists()) {
            bmp = Img.decodeCapped(ctx, "file://" + custom.getAbsolutePath(), 640, 480);
            if (bmp == null) {
                Store.log(ctx, "widget countdown photo decode failed, using bundled default");
            }
        }
        if (bmp == null) {
            bmp = Img.decodeCapped(ctx, "asset://widget/default-photo.jpg", 640, 480);
        }
        if (bmp != null) {
            // Cache even a fallback under the requested key: minute ticks
            // won't retry a failing SAF decode; next wallpaper change or
            // mode toggle re-keys and retries.
            cachedPhoto = bmp;
            cachedPhotoKey = key;
        }
        return bmp;
    }

    private static PendingIntent tickPendingIntent(Context ctx) {
        Intent tick = new Intent(ctx, WidgetProvider.class).setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(ctx, 3, tick,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Arm the minute tick while EITHER widget type is placed. */
    static void scheduleTick(Context ctx) {
        try {
            if (!hasWidgets(ctx) && !MiniWidgetProvider.hasWidgets(ctx)) return;
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long now = System.currentTimeMillis();
            long nextMinute = (now / 60000L + 1L) * 60000L + 500L;
            // Inexact window, non-wakeup: no SCHEDULE_EXACT_ALARM needed.
            am.setWindow(AlarmManager.RTC, nextMinute, 30000L, tickPendingIntent(ctx));
        } catch (Exception e) {
            Store.log(ctx, "widget tick schedule failed: " + e);
        }
    }

    /** Cancel the tick only when no widget of either type remains. */
    static void cancelTickIfNoWidgets(Context ctx) {
        if (hasWidgets(ctx) || MiniWidgetProvider.hasWidgets(ctx)) return;
        cancelTick(ctx);
    }

    private static void cancelTick(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(tickPendingIntent(ctx));
        } catch (Exception ignored) { }
    }
}
