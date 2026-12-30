package com.davidomke.duocycle;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.UriPermission;
import android.provider.DocumentsContract;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * DuoCycle settings (v0.3.0 card UI; v0.3.6 priority names + updates).
 * View layer only: every pref key, action and log line from the proven
 * 20261219-2033 build is preserved. Dark teal-to-purple identity,
 * cards, Now Showing thumbnails, diagnostics collapsed by default.
 */
public class MainActivity extends Activity {
    private static final int REQ_FOLDER = 42;
    private static final int REQ_PHOTO = 43;
    private static final int REQ_NOTIF = 44;

    // Palette: deep indigo ground, teal -> purple accents (matches the packs).
    private static final int BG_TOP = Color.rgb(10, 26, 34);      // deep teal-night
    private static final int BG_BOTTOM = Color.rgb(26, 14, 48);   // deep purple-night
    private static final int CARD = Color.rgb(32, 28, 56);
    private static final int CARD_EDGE = Color.rgb(74, 60, 122);
    private static final int TEAL = Color.rgb(0, 170, 165);
    private static final int TEAL_DEEP = Color.rgb(0, 120, 125);
    private static final int PURPLE = Color.rgb(124, 77, 220);
    private static final int PURPLE_DEEP = Color.rgb(86, 44, 170);
    private static final int TEXT = Color.rgb(245, 246, 252);
    private static final int MUTED = Color.rgb(178, 182, 205);
    private static final int FAINT = Color.rgb(140, 144, 175);
    private static final int WARN_BG = Color.rgb(74, 44, 8);
    private static final int WARN_EDGE = Color.rgb(217, 145, 20);
    private static final int WARN_TEXT = Color.rgb(255, 220, 160);

    private float density = 1f;

    private TextView headerStatus;
    private TextView warningBanner;
    private TextView nowName;
    private TextView nowDetail;
    private ImageView thumbTop;
    private ImageView thumbBottom;
    private TextView folderTitle;
    private TextView folderDetail;
    private TextView diagText;
    private TextView diagHeader;
    private boolean diagExpanded = false;
    private LinearLayout intervalRow, favIntervalRow, silverIntervalRow, dimRow, sourceRow, photoSourceRow, boostRow, fitRow;
    private Switch shuffleSwitch;
    private Switch noRepeatSwitch;
    private TextView noRepeatDetail;
    private Switch doubleTapSwitch;
    private Switch autoFavSwitch;
    private Switch notifSwitch;
    private TextView notifStatusText;
    private Button favButton;
    private TextView favCountsText;
    private TextView goldStayTitle, goldStayDetail;
    private TextView silverStayTitle, othersTitle;
    private Button viewFavoritesButton;
    private boolean backfillRunning;
    private boolean pendingPriorityToast;
    private EditText widgetTitleInput;
    private EditText priorityNamesInput;
    private TextView updateStatusText;
    private TextView widgetTargetText;
    private TextView singleNote;

    private String lastThumbKey = "";
    private int thumbToken = 0;
    private int lastSeenIndex = -1;
    private int lastSeenPhase = -1;
    private String lastSeenFavState = "";
    // Delete tapped while the folder grant was read-only: after the
    // re-pick grants write, reopen the delete confirm (v0.3.21).
    private boolean pendingDeleteAfterPick = false;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTick = new Runnable() {
        @Override public void run() {
            refreshTickUi();
            uiHandler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        density = getResources().getDisplayMetrics().density;
        Store.log(this, "activity onCreate build=" + BuildInfo.STAMP);
        // v0.3.14: nothing but buildUi may block launch. Defaults,
        // schedule, refresh, backfill and update check are each
        // guarded; a failure logs and the UI still opens.
        try { Store.ensurePublicDefaults(this); }
        catch (Throwable t) { Store.log(this, "ensurePublicDefaults failed: " + t); }
        try { Store.ensureSchedule(this); }
        catch (Throwable t) { Store.log(this, "ensureSchedule failed: " + t); }
        buildUi();
        try { refreshAll(); }
        catch (Throwable t) { Store.log(this, "refreshAll failed: " + t); }
        try { maybeBackfillMatchKeys(); }
        catch (Throwable t) { Store.log(this, "backfill failed: " + t); }
        try { UpdateChecker.maybeAutoCheck(this); }
        catch (Throwable t) { Store.log(this, "update check failed: " + t); }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshAll();
        uiHandler.post(refreshTick);
    }

    @Override protected void onPause() {
        uiHandler.removeCallbacks(refreshTick);
        super.onPause();
    }

    @Override public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIF) return;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        Store.log(this, "POST_NOTIFICATIONS " + (granted ? "granted" : "denied"));
        if (granted) {
            NotificationControls.refresh(this);
            toast(NotificationControls.decision(this) == NotifyPolicy.SHOW
                    ? "Notification controls on — check your shade"
                    : "Notifications allowed");
        } else {
            // Keep the toggle honest: no permission, no notification.
            // Status text explains the Settings route; tapping the
            // switch on again re-asks where Android still allows it.
            Store.setNotificationControls(this, false);
            NotificationControls.cancel(this);
            toast("No notification permission — controls stay off");
        }
        refreshAll();
    }

    private int dp(float v) { return Math.round(v * density); }

    // ---------------- view helpers ----------------
    private GradientDrawable rounded(int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radiusDp));
        d.setColor(fill);
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private GradientDrawable gradient(int c1, int c2, float radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView eyebrow(String s) {
        TextView t = text(s, 12.5f, TEAL, true);
        t.setLetterSpacing(0.14f);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(CARD, CARD_EDGE, 20));
        c.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        c.setLayoutParams(lp);
        return c;
    }

    private void addSpace(LinearLayout parent, float hDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(hDp)));
        parent.addView(v);
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(primary ? 18 : 16.5f);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTypeface(primary ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setFocusable(true);
        b.setMinHeight(dp(primary ? 58 : 52));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setBackground(primary
                ? gradient(TEAL_DEEP, PURPLE_DEEP, 16)
                : rounded(Color.rgb(44, 38, 74), CARD_EDGE, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private Button chip(String label, boolean selected, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15.5f);
        b.setTextColor(selected ? Color.WHITE : MUTED);
        b.setAllCaps(false);
        b.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setFocusable(true);
        b.setMinHeight(dp(50));
        b.setPadding(dp(6), dp(10), dp(6), dp(10));
        b.setBackground(selected
                ? gradient(TEAL_DEEP, PURPLE_DEEP, 25)
                : rounded(Color.rgb(26, 22, 46), CARD_EDGE, 25));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }

    private LinearLayout chipRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private ImageView thumbnail(float weight, int heightDp) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(gradient(Color.rgb(0, 90, 95), Color.rgb(70, 36, 130), 14));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp));
        lp.setMargins(dp(3), dp(4), dp(3), dp(2));
        iv.setLayoutParams(lp);
        return iv;
    }

    // ---------------- UI construction ----------------
    private void buildUi() {
        getWindow().setStatusBarColor(BG_TOP);
        getWindow().setNavigationBarColor(BG_BOTTOM);

        ScrollView scroll = new ScrollView(this);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM});
        scroll.setBackground(bg);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // Cap content width on the wide Duo top screen; full-bleed on phones.
        int widthDp = Math.round(getResources().getDisplayMetrics().widthPixels / density);
        int sidePad = widthDp > 900 ? Math.round((widthDp - 860) / 2f) : 18;
        root.setPadding(dp(sidePad), dp(22), dp(sidePad), dp(40));
        scroll.addView(root);

        // ---- Header (app-icon mark + title/status) ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setBackground(gradient(Color.rgb(0, 95, 100), Color.rgb(74, 36, 140), 22));
        header.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headerLp.setMargins(0, 0, 0, dp(8));
        header.setLayoutParams(headerLp);
        ImageView headerMark = new ImageView(this);
        headerMark.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(68), dp(68));
        markLp.setMargins(0, 0, dp(18), 0);
        headerMark.setLayoutParams(markLp);
        header.addView(headerMark);
        LinearLayout headerText = new LinearLayout(this);
        headerText.setOrientation(LinearLayout.VERTICAL);
        headerText.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headerText.addView(text("DuoCycle", 34, Color.WHITE, true));
        headerText.addView(text("Matched wallpapers for both screens", 15.5f,
                Color.rgb(215, 235, 235), false));
        addSpace(headerText, 10);
        headerStatus = text("", 15, Color.WHITE, true);
        headerText.addView(headerStatus);
        addSpace(headerText, 4);
        headerText.addView(text("Build " + BuildInfo.STAMP, 12.5f,
                Color.rgb(195, 205, 225), false));
        header.addView(headerText);
        root.addView(header);

        // ---- Warning banner (only when 2 displays but <2 live engines) ----
        warningBanner = text("", 15, WARN_TEXT, false);
        warningBanner.setBackground(rounded(WARN_BG, WARN_EDGE, 16));
        warningBanner.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams warnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        warnLp.setMargins(0, dp(8), 0, dp(8));
        warningBanner.setLayoutParams(warnLp);
        warningBanner.setVisibility(View.GONE);
        root.addView(warningBanner);

        // ---- Now showing ----
        LinearLayout now = card();
        now.addView(eyebrow("NOW SHOWING"));
        addSpace(now, 6);
        nowName = text("", 24, TEXT, true);
        now.addView(nowName);
        nowDetail = text("", 15, MUTED, false);
        now.addView(nowDetail);
        addSpace(now, 8);
        LinearLayout thumbs = new LinearLayout(this);
        thumbs.setOrientation(LinearLayout.HORIZONTAL);
        int thumbH = widthDp > 700 ? 190 : 140;
        LinearLayout topCol = new LinearLayout(this);
        topCol.setOrientation(LinearLayout.VERTICAL);
        topCol.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1.55f));
        thumbTop = thumbnail(1f, thumbH);
        topCol.addView(thumbTop);
        TextView topLbl = text("TOP SCREEN", 11.5f, FAINT, true);
        topLbl.setGravity(Gravity.CENTER);
        topLbl.setLetterSpacing(0.12f);
        topCol.addView(topLbl);
        LinearLayout bottomCol = new LinearLayout(this);
        bottomCol.setOrientation(LinearLayout.VERTICAL);
        bottomCol.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        thumbBottom = thumbnail(1f, thumbH);
        bottomCol.addView(thumbBottom);
        TextView bottomLbl = text("BOTTOM SCREEN", 11.5f, FAINT, true);
        bottomLbl.setGravity(Gravity.CENTER);
        bottomLbl.setLetterSpacing(0.12f);
        bottomCol.addView(bottomLbl);
        thumbs.addView(topCol);
        thumbs.addView(bottomCol);
        now.addView(thumbs);
        addSpace(now, 8);
        LinearLayout prevNextRow = new LinearLayout(this);
        prevNextRow.setOrientation(LinearLayout.HORIZONTAL);
        Button prev = button("‹  Prev pair", false);
        prev.setTextSize(18);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        prevLp.setMargins(0, dp(6), dp(4), dp(6));
        prev.setLayoutParams(prevLp);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = Store.previous(MainActivity.this, "button-prev");
                DuoWallpaperService.redrawAll("button-prev");
                toast("Now showing: " + prettyName(name));
                refreshAll();
            }
        });
        prevNextRow.addView(prev);
        // Star (v0.3.28 tiers): tap cycles none -> silver -> gold ->
        // none. Gold ★ = gold tier (manual or priority-name auto),
        // silver ★ = silver tier, ☆ = neither.
        favButton = button("☆", false);
        favButton.setTextSize(24);
        LinearLayout.LayoutParams favLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.55f);
        favLp.setMargins(dp(4), dp(6), dp(4), dp(6));
        favButton.setLayoutParams(favLp);
        favButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Store.Entry cur = Store.currentEntry(MainActivity.this);
                Integer tier = Store.cycleTierCurrent(
                        MainActivity.this, "app-star");
                if (tier != null && cur != null) {
                    toast(tier == FavoritesPolicy.TIER_GOLD
                            ? "★ Gold favorite: " + prettyName(cur.displayName())
                                    + " — most beloved, comes up most"
                            : tier == FavoritesPolicy.TIER_SILVER
                                    ? "★ Silver favorite: "
                                            + prettyName(cur.displayName())
                                            + " — tap again for gold"
                                    : "Removed star: "
                                            + prettyName(cur.displayName()));
                }
                refreshAll();
            }
        });
        prevNextRow.addView(favButton);
        Button next = button("Next pair  ›", true);
        next.setTextSize(20);
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f);
        nextLp.setMargins(dp(4), dp(6), 0, dp(6));
        next.setLayoutParams(nextLp);
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = Store.advance(MainActivity.this, "button");
                DuoWallpaperService.redrawAll("button");
                toast("Now showing: " + prettyName(name));
                refreshAll();
            }
        });
        prevNextRow.addView(next);
        now.addView(prevNextRow);
        // Locate / delete the showing picture (v0.3.21).
        LinearLayout locateRow = new LinearLayout(this);
        locateRow.setOrientation(LinearLayout.HORIZONTAL);
        Button openFiles = button("Open in Files", false);
        openFiles.setTextSize(16);
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        openLp.setMargins(0, dp(2), dp(4), dp(6));
        openFiles.setLayoutParams(openLp);
        openFiles.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCurrentInFiles(); }
        });
        locateRow.addView(openFiles);
        Button deletePic = button("Delete picture", false);
        deletePic.setTextSize(16);
        deletePic.setTextColor(Color.rgb(255, 150, 150));
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        delLp.setMargins(dp(4), dp(2), 0, dp(6));
        deletePic.setLayoutParams(delLp);
        deletePic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDeleteCurrent(); }
        });
        locateRow.addView(deletePic);
        now.addView(locateRow);
        root.addView(now);

        // ---- Folder ----
        LinearLayout folder = card();
        folder.addView(eyebrow("WALLPAPER FOLDER"));
        addSpace(folder, 6);
        folderTitle = text("", 19, TEXT, true);
        folder.addView(folderTitle);
        folderDetail = text("", 15, MUTED, false);
        folder.addView(folderDetail);
        addSpace(folder, 8);
        Button pick = button("Choose folder", false);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFolder(); }
        });
        folder.addView(pick);
        Button rescan = button("Rescan folder", false);
        rescan.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { rescanFolder(); }
        });
        folder.addView(rescan);
        Button set = button("Set as live wallpaper", true);
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setWallpaper(); }
        });
        folder.addView(set);
        root.addView(folder);

        // ---- Cycle ----
        LinearLayout cycle = card();
        cycle.addView(eyebrow("CYCLE"));
        addSpace(cycle, 10);
        goldStayTitle = text("★ Gold stay", 16.5f, TEXT, true);
        cycle.addView(goldStayTitle);
        goldStayDetail = text(
                "Most beloved: gold stars + priority-name pictures",
                13.5f, MUTED, false);
        cycle.addView(goldStayDetail);
        favIntervalRow = chipRow();
        cycle.addView(favIntervalRow);
        addSpace(cycle, 10);
        silverStayTitle = text("★ Silver stay", 16.5f, TEXT, true);
        cycle.addView(silverStayTitle);
        cycle.addView(text("Secondary favorites: silver stars", 13.5f, MUTED, false));
        silverIntervalRow = chipRow();
        cycle.addView(silverIntervalRow);
        addSpace(cycle, 10);
        othersTitle = text("Everything else", 16.5f, TEXT, true);
        cycle.addView(othersTitle);
        cycle.addView(text("The rest of the folder — an occasional surprise",
                13.5f, MUTED, false));
        intervalRow = chipRow();
        cycle.addView(intervalRow);
        addSpace(cycle, 10);
        LinearLayout shuffleRow = new LinearLayout(this);
        shuffleRow.setOrientation(LinearLayout.HORIZONTAL);
        shuffleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout shuffleLabels = new LinearLayout(this);
        shuffleLabels.setOrientation(LinearLayout.VERTICAL);
        shuffleLabels.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        shuffleLabels.addView(text("Shuffle", 16.5f, TEXT, true));
        shuffleLabels.addView(text("Random order instead of folder order", 13.5f, MUTED, false));
        shuffleRow.addView(shuffleLabels);
        shuffleSwitch = new Switch(this);
        shuffleSwitch.setShowText(false);
        shuffleSwitch.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, Color.rgb(190, 195, 215)}));
        shuffleSwitch.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PURPLE, Color.rgb(70, 64, 100)}));
        shuffleSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nowOn = shuffleSwitch.isChecked();
                boolean noRepeatWasOn = Store.shuffleNoRepeat(MainActivity.this);
                Store.setShuffle(MainActivity.this, nowOn);
                toast(nowOn ? "Shuffle on"
                        : noRepeatWasOn
                                ? "Shuffle off — folder order (no-repeats off too)"
                                : "Shuffle off — folder order");
                refreshAll();
            }
        });
        shuffleRow.addView(shuffleSwitch);
        cycle.addView(shuffleRow);
        // Shuffle without repeats (v0.3.30): bag draw, every picture
        // once before any repeats. Turning it on turns Shuffle on;
        // turning Shuffle off turns this off.
        addSpace(cycle, 8);
        LinearLayout noRepeatRow = new LinearLayout(this);
        noRepeatRow.setOrientation(LinearLayout.HORIZONTAL);
        noRepeatRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout noRepeatLabels = new LinearLayout(this);
        noRepeatLabels.setOrientation(LinearLayout.VERTICAL);
        noRepeatLabels.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        noRepeatLabels.addView(text("Shuffle without repeats", 16.5f, TEXT, true));
        noRepeatDetail = text(
                "Every picture shows once before any repeats",
                13.5f, MUTED, false);
        noRepeatLabels.addView(noRepeatDetail);
        noRepeatRow.addView(noRepeatLabels);
        noRepeatSwitch = new Switch(this);
        noRepeatSwitch.setShowText(false);
        noRepeatSwitch.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, Color.rgb(190, 195, 215)}));
        noRepeatSwitch.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PURPLE, Color.rgb(70, 64, 100)}));
        noRepeatSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nowOn = noRepeatSwitch.isChecked();
                Store.setShuffleNoRepeat(MainActivity.this, nowOn);
                if (nowOn) {
                    int[] bag = Store.shuffleBagStatus(MainActivity.this);
                    toast("Shuffle without repeats on — bag: " + bag[0]
                            + " of " + bag[1] + " left");
                } else {
                    toast("Shuffle without repeats off — plain shuffle");
                }
                refreshAll();
            }
        });
        noRepeatRow.addView(noRepeatSwitch);
        cycle.addView(noRepeatRow);
        addSpace(cycle, 12);
        // Favorites boost: every Nth advance picks from the boosted
        // pools (gold/silver tiers) so the user's favorite
        // people surface more often in a big folder.
        cycle.addView(text("★ Favorites boost", 16.5f, TEXT, true));
        cycle.addView(text(
                "Every Nth change, DuoCycle picks a favorite instead. "
                        + "Tap the ☆ to cycle a picture silver, then gold. "
                        + "Boost turns favor gold 3-to-1 over silver, so "
                        + "your most beloved pictures come up most, silver "
                        + "favorites still visit, and the rest of the folder "
                        + "cycles normally as an occasional surprise.",
                13.5f, MUTED, false));
        boostRow = chipRow();
        cycle.addView(boostRow);
        favCountsText = text("", 13.5f, MUTED, false);
        cycle.addView(favCountsText);
        // Favorites manager (v0.3.18): see the whole pool, remove
        // stars, exclude name-matches, tap one to show it now.
        viewFavoritesButton = button("★  View favorites", false);
        viewFavoritesButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showFavorites(); }
        });
        cycle.addView(viewFavoritesButton);
        addSpace(cycle, 8);
        LinearLayout autoFavRow = new LinearLayout(this);
        autoFavRow.setOrientation(LinearLayout.HORIZONTAL);
        autoFavRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout autoFavLabels = new LinearLayout(this);
        autoFavLabels.setOrientation(LinearLayout.VERTICAL);
        autoFavLabels.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        autoFavLabels.addView(text("Auto-gold by name", 16.5f, TEXT, true));
        autoFavLabels.addView(text(
                "Pictures whose filename contains one of your priority "
                        + "names below, as a word, become gold favorites "
                        + "automatically.",
                13.5f, MUTED, false));
        autoFavRow.addView(autoFavLabels);
        autoFavSwitch = new Switch(this);
        autoFavSwitch.setShowText(false);
        autoFavSwitch.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, Color.rgb(190, 195, 215)}));
        autoFavSwitch.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PURPLE, Color.rgb(70, 64, 100)}));
        autoFavSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nowOn = autoFavSwitch.isChecked();
                Store.setAutoFavorites(MainActivity.this, nowOn);
                toast(nowOn ? "Auto-gold names on" : "Auto-gold names off");
                refreshAll();
            }
        });
        autoFavRow.addView(autoFavSwitch);
        cycle.addView(autoFavRow);
        addSpace(cycle, 8);
        cycle.addView(text("Priority names", 16.5f, TEXT, true));
        cycle.addView(text(
                "Comma-separated, one word each. Any picture with one of "
                        + "these names in its filename becomes a gold "
                        + "favorite — e.g. Alex, Sam, family.",
                13.5f, MUTED, false));
        priorityNamesInput = new EditText(this);
        priorityNamesInput.setTextSize(17);
        priorityNamesInput.setTextColor(TEXT);
        priorityNamesInput.setHintTextColor(FAINT);
        priorityNamesInput.setHint("e.g. Alex, Sam, family");
        priorityNamesInput.setSingleLine(true);
        priorityNamesInput.setPadding(dp(16), dp(14), dp(16), dp(14));
        priorityNamesInput.setBackground(rounded(Color.rgb(26, 22, 46), CARD_EDGE, 14));
        LinearLayout.LayoutParams priLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        priLp.setMargins(0, dp(4), 0, dp(4));
        priorityNamesInput.setLayoutParams(priLp);
        cycle.addView(priorityNamesInput);
        Button savePriority = button("Save priority names", false);
        savePriority.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Store.setPriorityNames(MainActivity.this,
                        priorityNamesInput.getText().toString());
                priorityNamesInput.setText(Store.priorityNamesText(MainActivity.this));
                if (Store.entriesNeedMatchKeyBackfill(MainActivity.this)) {
                    // Pre-0.3.10 scan: counts would miss subfolder/suffix
                    // names. Rescan (preserving cycle state), then toast
                    // the real count from the backfill completion.
                    pendingPriorityToast = true;
                    toast("Priority names saved — rescanning folder to recount…");
                    maybeBackfillMatchKeys();
                } else {
                    toastPriorityCounts();
                }
                refreshAll();
            }
        });
        cycle.addView(savePriority);
        addSpace(cycle, 10);
        LinearLayout doubleTapRow = new LinearLayout(this);
        doubleTapRow.setOrientation(LinearLayout.HORIZONTAL);
        doubleTapRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout doubleTapLabels = new LinearLayout(this);
        doubleTapLabels.setOrientation(LinearLayout.VERTICAL);
        doubleTapLabels.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        doubleTapLabels.addView(text("Double-tap wallpaper to advance", 16.5f, TEXT, true));
        doubleTapLabels.addView(text(
                "Two quick taps on the wallpaper jump to the next pair. "
                        + "Off by default on single-screen phones, where launcher "
                        + "taps can look like double-taps.",
                13.5f, MUTED, false));
        doubleTapRow.addView(doubleTapLabels);
        doubleTapSwitch = new Switch(this);
        doubleTapSwitch.setShowText(false);
        doubleTapSwitch.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, Color.rgb(190, 195, 215)}));
        doubleTapSwitch.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PURPLE, Color.rgb(70, 64, 100)}));
        doubleTapSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nowOn = doubleTapSwitch.isChecked();
                Store.setDoubleTapEnabled(MainActivity.this, nowOn);
                toast(nowOn ? "Double-tap advance on" : "Double-tap advance off");
                refreshAll();
            }
        });
        doubleTapRow.addView(doubleTapSwitch);
        cycle.addView(doubleTapRow);
        addSpace(cycle, 10);
        cycle.addView(text("Dim behind icons", 16.5f, TEXT, true));
        dimRow = chipRow();
        cycle.addView(dimRow);
        root.addView(cycle);

        // ---- Single screen ----
        LinearLayout single = card();
        single.addView(eyebrow("SINGLE SCREEN"));
        addSpace(single, 6);
        singleNote = text("", 14.5f, MUTED, false);
        single.addView(singleNote);
        addSpace(single, 6);
        sourceRow = chipRow();
        single.addView(sourceRow);
        addSpace(single, 10);
        single.addView(text("Portrait fit", 16.5f, TEXT, true));
        addSpace(single, 4);
        single.addView(text("When a wide photo doesn't fill a tall phone screen: "
                + "Center crops it to fill (the original look), Top shows the whole "
                + "photo up high with gradient below, and Collage pairs it with the "
                + "next wide or square picture in your folder, stacked. Pictures "
                + "with blurred bars baked into the file are trimmed to the sharp "
                + "band first. Portrait pictures whose shape is close to the "
                + "screen's always fill it, whatever this setting says — Top and "
                + "Collage only engage for meaningfully wider pictures.",
                14.5f, MUTED, false));
        addSpace(single, 6);
        fitRow = chipRow();
        single.addView(fitRow);
        root.addView(single);

        // ---- Widget ----
        LinearLayout widget = card();
        widget.addView(eyebrow("HOME-SCREEN WIDGETS"));
        addSpace(widget, 6);
        widget.addView(text("Two widgets: DuoCycle Countdown (about 4×3) — a countdown "
                + "over your active wallpaper, with the current pair and ★ / Prev / Next "
                + "buttons below; and DuoCycle Mini (about 4×1) — just Prev, the picture "
                + "name, and Next. Long-press the home screen → Widgets → DuoCycle to add "
                + "either. Tap a widget to open this screen. Settings below are for the "
                + "Countdown widget.",
                14.5f, MUTED, false));
        addSpace(widget, 10);
        widget.addView(text("Widget photo", 16.5f, TEXT, true));
        photoSourceRow = chipRow();
        widget.addView(photoSourceRow);
        addSpace(widget, 10);
        widget.addView(text("Countdown title", 16.5f, TEXT, true));
        addSpace(widget, 4);
        widgetTitleInput = new EditText(this);
        widgetTitleInput.setTextSize(17);
        widgetTitleInput.setTextColor(TEXT);
        widgetTitleInput.setHintTextColor(FAINT);
        widgetTitleInput.setHint("Countdown title");
        widgetTitleInput.setSingleLine(true);
        widgetTitleInput.setPadding(dp(16), dp(14), dp(16), dp(14));
        widgetTitleInput.setBackground(rounded(Color.rgb(26, 22, 46), CARD_EDGE, 14));
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(0, dp(4), 0, dp(4));
        widgetTitleInput.setLayoutParams(titleLp);
        widget.addView(widgetTitleInput);
        Button saveTitle = button("Save countdown title", false);
        saveTitle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String t = widgetTitleInput.getText().toString().trim();
                if (t.isEmpty()) t = Countdown.DEFAULT_TITLE;
                Store.prefs(MainActivity.this).edit().putString("widgetTitle", t).apply();
                Store.log(MainActivity.this, "widget title set: " + t);
                WidgetProvider.updateAll(MainActivity.this);
                toast("Widget title: " + t);
                refreshAll();
            }
        });
        widget.addView(saveTitle);
        addSpace(widget, 6);
        widgetTargetText = text("", 15, MUTED, false);
        widget.addView(widgetTargetText);
        LinearLayout dateRow = new LinearLayout(this);
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pickDate = button("Pick date", false);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        half.setMargins(0, dp(6), dp(4), dp(6));
        pickDate.setLayoutParams(half);
        pickDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickWidgetDate(); }
        });
        dateRow.addView(pickDate);
        Button pickTime = button("Pick time", false);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        half2.setMargins(dp(4), dp(6), 0, dp(6));
        pickTime.setLayoutParams(half2);
        pickTime.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickWidgetTime(); }
        });
        dateRow.addView(pickTime);
        widget.addView(dateRow);
        Button pickPhoto = button("Pick countdown photo", false);
        pickPhoto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickWidgetPhoto(); }
        });
        widget.addView(pickPhoto);
        Button resetWidget = button("Reset widget to defaults", false);
        resetWidget.setTextColor(MUTED);
        resetWidget.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Store.prefs(MainActivity.this).edit()
                        .remove("widgetTitle").remove("widgetTargetMillis")
                        .remove("widgetPhotoSource").apply();
                boolean deleted = Store.widgetPhotoFile(MainActivity.this).delete();
                Store.log(MainActivity.this, "widget reset to defaults, custom photo deleted="
                        + deleted);
                WidgetProvider.updateAll(MainActivity.this);
                toast("Widget reset: Countdown, 7 days out, active-wallpaper photo");
                refreshAll();
            }
        });
        widget.addView(resetWidget);
        root.addView(widget);

        // ---- Notification controls (v0.3.26) ----
        LinearLayout notif = card();
        notif.addView(eyebrow("NOTIFICATION CONTROLS"));
        addSpace(notif, 6);
        LinearLayout notifRow = new LinearLayout(this);
        notifRow.setOrientation(LinearLayout.HORIZONTAL);
        notifRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout notifLabels = new LinearLayout(this);
        notifLabels.setOrientation(LinearLayout.VERTICAL);
        notifLabels.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        notifLabels.addView(text("Prev / Next in notification shade", 16.5f, TEXT, true));
        notifLabels.addView(text(
                "One quiet ongoing notification naming the current picture, "
                        + "with ‹ Prev, ★ and Next › buttons. It never makes "
                        + "a sound, and it goes away if you switch wallpapers. "
                        + "Off unless you turn it on.",
                13.5f, MUTED, false));
        notifRow.addView(notifLabels);
        notifSwitch = new Switch(this);
        notifSwitch.setShowText(false);
        notifSwitch.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, Color.rgb(190, 195, 215)}));
        notifSwitch.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PURPLE, Color.rgb(70, 64, 100)}));
        notifSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nowOn = notifSwitch.isChecked();
                Store.setNotificationControls(MainActivity.this, nowOn);
                if (!nowOn) {
                    NotificationControls.cancel(MainActivity.this);
                    toast("Notification controls off");
                } else if (NotifyPolicy.needsRuntimePermission(Build.VERSION.SDK_INT)
                        && !NotificationControls.permissionOk(MainActivity.this)) {
                    // Tap-only permission ask: only ever from this switch.
                    requestPermissions(
                            new String[]{"android.permission.POST_NOTIFICATIONS"},
                            REQ_NOTIF);
                } else {
                    NotificationControls.refresh(MainActivity.this);
                    toast(NotificationControls.decision(MainActivity.this)
                                    == NotifyPolicy.SHOW
                            ? "Notification controls on — check your shade"
                            : "Notification controls on");
                }
                refreshAll();
            }
        });
        notifRow.addView(notifSwitch);
        notif.addView(notifRow);
        addSpace(notif, 6);
        notifStatusText = text("", 13.5f, MUTED, false);
        notif.addView(notifStatusText);
        root.addView(notif);

        // ---- Updates ----
        LinearLayout updates = card();
        updates.addView(eyebrow("UPDATES"));
        addSpace(updates, 6);
        updateStatusText = text("", 14.5f, MUTED, false);
        updates.addView(updateStatusText);
        Button checkUpdate = button("Check for updates", false);
        checkUpdate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                UpdateChecker.checkManually(MainActivity.this);
            }
        });
        updates.addView(checkUpdate);
        root.addView(updates);

        // ---- Diagnostics (collapsed) ----
        LinearLayout diag = card();
        diagHeader = text("Diagnostics  ›", 16.5f, MUTED, true);
        diagHeader.setPadding(0, dp(4), 0, dp(4));
        diagHeader.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                diagExpanded = !diagExpanded;
                diagText.setVisibility(diagExpanded ? View.VISIBLE : View.GONE);
                diagHeader.setText(diagExpanded ? "Diagnostics  ⌄" : "Diagnostics  ›");
                if (diagExpanded) refreshDiagnostics();
            }
        });
        diag.addView(diagHeader);
        diagText = text("", 13.5f, MUTED, false);
        diagText.setVisibility(View.GONE);
        diag.addView(diagText);
        root.addView(diag);

        setContentView(scroll);
    }

    // ---------------- refresh ----------------
    private void refreshAll() {
        // Each section guarded: diagnostics (or any section) failing
        // must never take the whole screen down with it.
        try { refreshChips(); } catch (Throwable t) { Store.log(this, "refreshChips failed: " + t); }
        try { refreshStatus(); } catch (Throwable t) { Store.log(this, "refreshStatus failed: " + t); }
        try { refreshWidgetSection(); } catch (Throwable t) { Store.log(this, "refreshWidgetSection failed: " + t); }
        try { refreshDiagnostics(); } catch (Throwable t) { Store.log(this, "refreshDiagnostics failed: " + t); }
        try { refreshWarning(); } catch (Throwable t) { Store.log(this, "refreshWarning failed: " + t); }
    }

    /** Once a second while visible: countdown, warning, pair-change pickup. */
    private void refreshTickUi() {
        int idx = Store.currentIndex(this);
        int phase = Store.phase(this);
        // Pick up star toggles made from the widget while the app is open.
        String favState = favStateKey();
        if (idx != lastSeenIndex || phase != lastSeenPhase
                || !favState.equals(lastSeenFavState)) {
            refreshStatus();
        } else {
            updateNowDetail();
        }
        refreshWarning();
        if (diagExpanded) refreshDiagnostics();
    }

    private boolean isDual() {
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        int displays = dm != null ? dm.getDisplays().length : 1;
        return displays >= 2 || DuoWallpaperService.liveEngineCount() >= 2;
    }

    private void refreshWarning() {
        if (warningBanner == null) return;
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        int displays = dm != null ? dm.getDisplays().length : 1;
        int engines = DuoWallpaperService.liveEngineCount();
        if (displays >= 2 && engines == 1) {
            warningBanner.setText("⚠ Only one screen is getting DuoCycle right now. "
                    + "Tap “Set as live wallpaper” below and confirm DuoCycle again "
                    + "so both screens re-bind.");
            warningBanner.setVisibility(View.VISIBLE);
        } else {
            warningBanner.setVisibility(View.GONE);
        }
    }

    private String prettyName(String prefix) {
        if (prefix == null || prefix.isEmpty()) return "(none)";
        String s = prefix;
        if (s.startsWith("sample-")) s = s.substring("sample-".length());
        s = s.replaceFirst("^\\d+-", "");
        String[] words = s.split("-");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0)));
            if (w.length() > 1) sb.append(w.substring(1));
        }
        return sb.length() == 0 ? prefix : sb.toString();
    }

    /** Current entry + star/auto state, for change detection on the tick. */
    private String favStateKey() {
        Store.Entry cur = Store.currentEntry(this);
        if (cur == null) return "none";
        return cur.prefix + "|" + Store.tierOf(this, cur)
                + "|" + Store.manualTier(this, cur);
    }

    private void updateNowDetail() {
        long remain = Store.nextChange(this) - System.currentTimeMillis();
        if (remain < 0) remain = 0;
        Store.Entry cur = Store.currentEntry(this);
        int tier = Store.tierOf(this, cur);
        String fav = tier == FavoritesPolicy.TIER_GOLD ? "  •  ★ gold"
                : tier == FavoritesPolicy.TIER_SILVER ? "  •  ★ silver" : "";
        nowDetail.setText(String.format(Locale.US,
                "Next change in %d:%02d  •  %s stay %d min%s%s",
                remain / 60000, (remain % 60000) / 1000,
                tier == FavoritesPolicy.TIER_GOLD ? "gold"
                        : tier == FavoritesPolicy.TIER_SILVER ? "silver" : "others",
                Store.scheduledIntervalMin(this),
                Store.shuffleNoRepeat(this) ? "  •  shuffled, no repeats"
                        : Store.shuffle(this) ? "  •  shuffled" : "", fav));
    }

    private void refreshStatus() {
        SharedPreferences p = Store.prefs(this);
        String folderName = p.getString("folderName", "");
        List<Store.Entry> entries = Store.loadEntries(this);
        int pairs = 0, singles = 0;
        for (Store.Entry e : entries) { if (e.isPair()) pairs++; else singles++; }
        Store.Entry cur = Store.currentEntry(this);
        lastSeenIndex = Store.currentIndex(this);
        lastSeenPhase = Store.phase(this);
        boolean dual = isDual();
        boolean noFolder = folderName == null || folderName.isEmpty();

        headerStatus.setText(pairs + (pairs == 1 ? " pair" : " pairs")
                + (singles > 0 ? " + " + singles + " singles" : "")
                + "  •  " + (dual ? "Dual-screen" : "Single-screen")
                + "  •  ★ gold " + Store.goldIntervalMin(this)
                + " / silver " + Store.silverIntervalMin(this)
                + " / others " + Store.intervalMin(this) + " min");

        nowName.setText(cur == null ? "Nothing yet" : prettyName(cur.displayName()));
        updateNowDetail();
        updateThumbnails(cur);
        lastSeenFavState = favStateKey();
        if (favButton != null) {
            int tier = Store.tierOf(this, cur);
            favButton.setText(tier != FavoritesPolicy.TIER_NONE ? "★" : "☆");
            favButton.setTextColor(tier == FavoritesPolicy.TIER_GOLD
                    ? Color.rgb(255, 201, 77)
                    : tier == FavoritesPolicy.TIER_SILVER
                            ? Color.rgb(192, 200, 216) : Color.WHITE);
        }
        Store.FavCounts fc = Store.favCounts(this);
        // Tier counts beside each timer (v0.3.29), live via every
        // refreshStatus: star cycle, priority-names save, rescan,
        // exclude/restore, and the tick's widget-star pickup.
        if (goldStayTitle != null) {
            goldStayTitle.setText("★ Gold stay — "
                    + FavoritesPolicy.pictureCountLabel(fc.gold));
        }
        if (goldStayDetail != null) {
            goldStayDetail.setText(FavoritesPolicy.goldCountDetail(
                    fc.manualGold, fc.autoGold));
        }
        if (silverStayTitle != null) {
            silverStayTitle.setText("★ Silver stay — "
                    + FavoritesPolicy.pictureCountLabel(fc.silver));
        }
        if (othersTitle != null) {
            othersTitle.setText("Everything else — "
                    + FavoritesPolicy.pictureCountLabel(fc.others));
        }
        if (noRepeatDetail != null) {
            if (Store.shuffleNoRepeat(this)) {
                int[] bag = Store.shuffleBagStatus(this);
                noRepeatDetail.setText(
                        "Every picture shows once before any repeats"
                                + "  •  bag: " + bag[0] + " of " + bag[1] + " left");
            } else {
                noRepeatDetail.setText(
                        "Every picture shows once before any repeats");
            }
        }
        if (viewFavoritesButton != null) {
            viewFavoritesButton.setText("★  View favorites"
                    + (fc.boosted > 0 ? " (" + fc.boosted + ")" : ""));
        }
        if (favCountsText != null) {
            favCountsText.setText(fc.boosted == 0
                    ? "No favorites yet — tap the ☆ to make a picture "
                            + "silver (again for gold), or set Priority "
                            + "names below for auto-gold. A name matches "
                            + "when it appears as a word in the filename or "
                            + "its subfolder, e.g. alex-beach.jpg or "
                            + "Alex/IMG_1234.jpg."
                    : "Favorites: ★ " + fc.gold + " gold (" + fc.autoGold
                            + " auto by name), ★ " + fc.silver + " silver"
                            + "  •  " + fc.boosted + " of " + fc.total
                            + (fc.excluded > 0 ? "  •  " + fc.excluded + " excluded" : ""));
        }

        if (noFolder) {
            folderTitle.setText("Start with a folder");
            folderDetail.setText("Pick the folder with your wallpaper pairs and DuoCycle "
                    + "takes it from there. Until then, 2 bundled sample pairs are cycling.");
        } else {
            folderTitle.setText(folderName);
            folderDetail.setText(pairs + (pairs == 1 ? " pair" : " pairs")
                    + (singles > 0 ? ", " + singles + " singles" : "")
                    + " found. Pairs are matched by their top / bottom names. "
                    + "★ " + fc.gold + " gold, ★ " + fc.silver + " silver, "
                    + fc.boosted + " in the boost pools.");
        }

        singleNote.setText(dual
                ? "For a phone with one screen showing this pair folder — which half "
                        + "it shows. Your Duo always shows both."
                : "This device has one screen. Choose which half of each pair it shows.");
    }

    private void updateThumbnails(final Store.Entry cur) {
        final String topUri = Store.uriForRole(this, cur, "top");
        final String bottomUri = Store.uriForRole(this, cur, "bottom");
        String key = topUri + "|" + bottomUri;
        if (key.equals(lastThumbKey)) return;
        lastThumbKey = key;
        final int token = ++thumbToken;
        thumbTop.setImageBitmap(null);
        thumbBottom.setImageBitmap(null);
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap top = Img.decodeCapped(MainActivity.this, topUri, 720, 480);
                final Bitmap bottom = Img.decodeCapped(MainActivity.this, bottomUri, 560, 560);
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        if (token != thumbToken) return; // superseded by a newer pair
                        if (top != null) thumbTop.setImageBitmap(top);
                        if (bottom != null) thumbBottom.setImageBitmap(bottom);
                    }
                });
            }
        }).start();
    }

    private void refreshWidgetSection() {
        if (photoSourceRow != null) {
            photoSourceRow.removeAllViews();
            String[] modes = {"Active wallpaper", "Countdown photo"};
            for (int i = 0; i < modes.length; i++) {
                final int idx = i; // Store.PHOTO_ACTIVE=0, PHOTO_COUNTDOWN=1
                final boolean selected = Store.widgetPhotoSource(this) == i;
                photoSourceRow.addView(chip(modes[i], selected, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (selected) {
                            toast(idx == Store.PHOTO_ACTIVE
                                    ? "Active wallpaper already selected"
                                    : "Countdown photo already selected");
                            return;
                        }
                        Store.prefs(MainActivity.this).edit()
                                .putInt("widgetPhotoSource", idx).apply();
                        Store.log(MainActivity.this, "widget photo source set: "
                                + Store.widgetPhotoSourceName(MainActivity.this));
                        WidgetProvider.updateAll(MainActivity.this);
                        toast(idx == Store.PHOTO_ACTIVE
                                ? "Widget photo: active wallpaper"
                                : "Widget photo: countdown photo");
                        refreshAll();
                    }
                }));
            }
        }
        if (widgetTitleInput != null && !widgetTitleInput.hasFocus()) {
            widgetTitleInput.setText(Store.widgetTitle(this));
        }
        if (widgetTargetText != null) {
            long target = Store.widgetTarget(this);
            String when = new SimpleDateFormat("EEE MMM d, yyyy h:mm a", Locale.US)
                    .format(new Date(target));
            widgetTargetText.setText("Counting down to " + when + "  ("
                    + Countdown.formatRemaining(System.currentTimeMillis(), target) + ")");
        }
    }

    private void refreshChips() {
        favIntervalRow.removeAllViews();
        final int[] favIntervals = {5, 15, 30, 60, 120};
        for (final int mins : favIntervals) {
            final boolean selected = Store.goldIntervalMin(this) == mins;
            favIntervalRow.addView(chip(mins + " min", selected, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (selected) { toast("Gold already stays " + mins + " min"); return; }
                    Store.setGoldIntervalMin(MainActivity.this, mins);
                    toast("Gold favorites stay " + mins + " min");
                    refreshAll();
                }
            }));
        }
        if (silverIntervalRow != null) {
            silverIntervalRow.removeAllViews();
            for (final int mins : favIntervals) {
                final boolean selected = Store.silverIntervalMin(this) == mins;
                silverIntervalRow.addView(chip(mins + " min", selected,
                        new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (selected) { toast("Silver already stays " + mins + " min"); return; }
                        Store.setSilverIntervalMin(MainActivity.this, mins);
                        toast("Silver favorites stay " + mins + " min");
                        refreshAll();
                    }
                }));
            }
        }
        intervalRow.removeAllViews();
        final int[] intervals = {1, 5, 15, 30, 60};
        for (final int mins : intervals) {
            final boolean selected = Store.intervalMin(this) == mins;
            intervalRow.addView(chip(mins + " min", selected, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (selected) { toast("Everything else already " + mins + " min"); return; }
                    Store.setOtherIntervalMin(MainActivity.this, mins);
                    toast("Everything else changes every " + mins + " min");
                    refreshAll();
                }
            }));
        }
        dimRow.removeAllViews();
        final int[] dims = {0, 15, 30, 45};
        for (final int d : dims) {
            final boolean selected = Store.dimPercent(this) == d;
            dimRow.addView(chip(d + "%", selected, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (selected) { toast("Dim " + d + "% already selected"); return; }
                    Store.prefs(MainActivity.this).edit().putInt("dimPercent", d).apply();
                    DuoWallpaperService.redrawAll("dim");
                    refreshAll();
                }
            }));
        }
        sourceRow.removeAllViews();
        String[] sources = {"Top images", "Bottom images", "Alternate"};
        for (int i = 0; i < sources.length; i++) {
            final int idx = i;
            final boolean selected = Store.singleSource(this) == i;
            sourceRow.addView(chip(sources[i], selected, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (selected) { toast("Already selected"); return; }
                    Store.prefs(MainActivity.this).edit()
                            .putInt("singleSource", idx).putInt("phase", 0).apply();
                    Store.log(MainActivity.this, "singleSource=" + idx);
                    DuoWallpaperService.redrawAll("source");
                    WidgetProvider.updateAll(MainActivity.this);
                    refreshAll();
                }
            }));
        }
        if (fitRow != null) {
            fitRow.removeAllViews();
            String[] fits = {"Center", "Top", "Collage"};
            for (int i = 0; i < fits.length; i++) {
                final int idx = i;
                final boolean selected = Store.portraitFit(this) == i;
                fitRow.addView(chip(fits[i], selected, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (selected) { toast("Portrait fit already " + fits[idx]); return; }
                        Store.setPortraitFit(MainActivity.this, idx);
                        DuoWallpaperService.redrawAll("portraitFit");
                        toast("Portrait fit: " + fits[idx]);
                        refreshAll();
                    }
                }));
            }
        }
        shuffleSwitch.setChecked(Store.shuffle(this));
        if (noRepeatSwitch != null)
            noRepeatSwitch.setChecked(Store.shuffleNoRepeat(this));
        if (doubleTapSwitch != null) doubleTapSwitch.setChecked(Store.doubleTapEnabled(this));
        if (boostRow != null) {
            boostRow.removeAllViews();
            final int[] cadences = {0, 4, 3, 2};
            for (final int every : cadences) {
                final boolean selected = Store.boostEvery(this) == every;
                boostRow.addView(chip(FavoritesPolicy.boostLabel(every), selected,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                if (selected) {
                                    toast("Favorites boost already "
                                            + FavoritesPolicy.boostLabel(every));
                                    return;
                                }
                                Store.setBoostEvery(MainActivity.this, every);
                                toast(every == 0
                                        ? "Favorites boost off"
                                        : "Favorites boost: "
                                                + FavoritesPolicy.boostLabel(every)
                                                + " change is a favorite");
                                refreshAll();
                            }
                        }));
            }
        }
        if (autoFavSwitch != null) autoFavSwitch.setChecked(Store.autoFavorites(this));
        if (notifSwitch != null)
            notifSwitch.setChecked(Store.notificationControls(this));
        if (notifStatusText != null)
            notifStatusText.setText(NotifyPolicy.statusLine(
                    NotificationControls.decision(this)));
        if (priorityNamesInput != null && !priorityNamesInput.hasFocus()) {
            priorityNamesInput.setText(Store.priorityNamesText(this));
        }
        if (updateStatusText != null) {
            updateStatusText.setText(UpdateChecker.configured()
                    ? "DuoCycle " + BuildInfo.VERSION + " (build " + BuildInfo.STAMP
                            + "). Updates come from GitHub Releases; DuoCycle "
                            + "also checks quietly about once a day."
                    : "DuoCycle " + BuildInfo.VERSION + " (build " + BuildInfo.STAMP
                            + "). Update checks turn on once DuoCycle is "
                            + "published on GitHub.");
        }
    }

    private void refreshDiagnostics() {
        if (diagText == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("\nBuild ").append(BuildInfo.STAMP).append("\n");
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        Display[] displays = dm != null ? dm.getDisplays() : new Display[0];
        int engines = DuoWallpaperService.liveEngineCount();
        boolean dual = displays.length >= 2 || engines >= 2;
        sb.append("Mode: ").append(dual ? "Dual-screen pair mode" : "Single-screen mode")
          .append("  (displays reported: ").append(displays.length)
          .append(", live wallpaper engines: ").append(engines).append(")\n");
        for (Display d : displays) {
            DisplayMetrics m = new DisplayMetrics();
            d.getRealMetrics(m);
            sb.append("• Display ").append(d.getDisplayId()).append(": ")
              .append(m.widthPixels).append("x").append(m.heightPixels)
              .append(" flags=").append(d.getFlags())
              .append(" name=").append(d.getName()).append("\n");
        }
        sb.append("Live wallpaper engines now (preview excluded): ").append(engines).append("\n");
        java.util.List<String> live = DuoWallpaperService.liveEngineDescriptions();
        if (live.isEmpty()) {
            sb.append("  (none — DuoCycle is not the active live wallpaper)\n");
        } else {
            for (String line : live) sb.append("  • ").append(line).append("\n");
        }
        if (displays.length >= 2 && engines < 2) {
            sb.append("  ⚠ 2 displays but only ").append(engines)
              .append(" live engine(s): re-apply DuoCycle as live wallpaper;\n")
              .append("    if it stays at 1, the firmware isn't creating a second engine.\n");
        }
        String seen = Store.prefs(this).getString("enginesSeen", "");
        sb.append("Wallpaper engines seen since install:\n");
        sb.append(seen == null || seen.isEmpty()
                ? "  (none yet — set DuoCycle as live wallpaper first)\n"
                : indent(seen));
        sb.append("Timers: gold stay ").append(Store.goldIntervalMin(this))
          .append(" min, silver stay ").append(Store.silverIntervalMin(this))
          .append(" min, everything else ").append(Store.intervalMin(this))
          .append(" min; current tier=")
          .append(FavoritesPolicy.tierLabel(Store.currentTier(this)))
          .append(" (scheduled ").append(Store.scheduledIntervalMin(this))
          .append(" min)\n");
        int[] bagStatus = Store.shuffleBagStatus(this);
        sb.append("Shuffle: ").append(Store.shuffle(this) ? "ON" : "OFF")
          .append("; without repeats: ")
          .append(Store.shuffleNoRepeat(this) ? "ON" : "OFF")
          .append("; bag ").append(bagStatus[0])
          .append(" of ").append(bagStatus[1]).append(" remaining\n");
        sb.append("Notification controls: ")
          .append(Store.notificationControls(this) ? "ON" : "OFF")
          .append(" (permission ")
          .append(NotificationControls.permissionOk(this) ? "granted" : "not granted")
          .append(", wallpaper is DuoCycle: ")
          .append(NotificationControls.wallpaperIsOurs(this) ? "yes" : "no")
          .append(")\n");
        sb.append("Portrait fit (single screen): ")
          .append(PortraitLayout.fitLabel(Store.portraitFit(this))).append("\n");
        String lastDraw = Store.lastDraw(this);
        sb.append("Last draw: ")
          .append(lastDraw == null || lastDraw.isEmpty()
                  ? "(none yet)" : lastDraw).append("\n");
        Store.FavCounts fc = Store.favCounts(this);
        sb.append("Favorites boost: ").append(FavoritesPolicy.boostLabel(Store.boostEvery(this)))
          .append("  •  pools ").append(fc.boosted).append(" of ").append(fc.total)
          .append(" (★ gold ").append(fc.gold).append(" [manual ")
          .append(fc.manualGold).append(" + auto ").append(fc.autoGold)
          .append("], ★ silver ").append(fc.silver)
          .append(", auto-gold ").append(Store.autoFavorites(this) ? "ON" : "OFF")
          .append(", excluded ").append(fc.excluded).append(")")
          .append("  •  advance #")
          .append(Store.prefs(this).getInt("advanceCounter", 0)).append("\n");
        if (Store.boostEvery(this) > 0 && fc.boosted == 0) {
            sb.append("  ⚠ Boosted pool is empty: boost turns fall back to normal "
                    + "advance until a picture is starred or priority names match.\n");
        }
        if (fc.auto == 0 && !Store.priorityKeywords(this).isEmpty()) {
            sb.append("  Priority names match 0 of ").append(fc.total)
              .append(": a name must appear as a word in the filename or its ")
              .append("subfolder (e.g. alex-beach.jpg, Alex/IMG_1234.jpg). ")
              .append("Camera names like IMG_1234.jpg in the root folder match nothing.\n");
        }
        int completePairs = 0, halfPairs = 0, singlePics = 0;
        for (Store.Entry e : Store.loadEntries(this)) {
            if (!e.isPair()) singlePics++;
            else if (e.topUri != null && e.bottomUri != null) completePairs++;
            else halfPairs++;
        }
        sb.append("Pictures: ").append(completePairs).append(" complete pairs, ")
          .append(halfPairs).append(" half-pairs (one screen's file only), ")
          .append(singlePics).append(" singles\n");
        Store.Entry curEntry = Store.currentEntry(this);
        if (curEntry != null) {
            sb.append("Current: ").append(curEntry.prefix)
              .append(" tier=").append(FavoritesPolicy.tierLabel(
                      Store.tierOf(this, curEntry)))
              .append(" manual=").append(FavoritesPolicy.tierLabel(
                      Store.manualTier(this, curEntry)))
              .append(Store.isAutoFavorite(this, curEntry) ? " (priority name)" : "")
              .append(Store.isExcluded(this, curEntry) ? " (excluded)" : "")
              .append("\n");
        }
        sb.append("Priority names: \"").append(Store.priorityNamesText(this))
          .append("\"\n");
        sb.append("Double-tap advance: ")
          .append(Store.doubleTapEnabled(this) ? "ON" : "OFF")
          .append(Store.doubleTapExplicit(this) ? " (your choice)" : " (device default)")
          .append("\n");
        long lastAdv = Store.lastAdvanceAt(this);
        sb.append("Last advance: ");
        if (lastAdv > 0) {
            sb.append(new SimpleDateFormat("MMM d h:mm:ss a", Locale.US).format(new Date(lastAdv)))
              .append(" (").append(Store.lastAdvanceReason(this)).append(")\n");
        } else {
            sb.append("(none recorded yet)\n");
        }
        long remain = Store.nextChange(this) - System.currentTimeMillis();
        if (remain < 0) remain = 0;
        sb.append(String.format(Locale.US, "Next change in %d:%02d",
                remain / 60000, (remain % 60000) / 1000));
        if (Store.nextChange(this) > 0) {
            sb.append(" (at ").append(new SimpleDateFormat("h:mm:ss a", Locale.US)
                    .format(new Date(Store.nextChange(this)))).append(")");
        }
        sb.append("\n");
        sb.append("Widget: \"").append(Store.widgetTitle(this)).append("\" -> ")
          .append(new SimpleDateFormat("MMM d h:mm a", Locale.US)
                  .format(new Date(Store.widgetTarget(this))))
          .append(" (").append(Countdown.formatRemaining(
                  System.currentTimeMillis(), Store.widgetTarget(this)))
          .append(", photo: ").append(Store.widgetPhotoSourceName(this)).append(")\n");
        sb.append("Log file: ").append(Store.logFile(this).getAbsolutePath());
        diagText.setText(sb.toString());
    }

    private String indent(String s) {
        return "  " + s.replace("\n", "\n  ") + "\n";
    }

    // ---------------- locate / delete current picture (v0.3.21) ----------------
    /** Open the showing picture in the Files app (or any image viewer),
     *  falling back to opening its parent folder so it can be found
     *  and deleted there. */
    private void openCurrentInFiles() {
        Store.Entry cur = Store.currentEntry(this);
        String uri = Store.widgetActiveUri(this);
        if (cur == null || !DeletePolicy.isDocumentUri(uri)) {
            toast("Pick a wallpaper folder first — the bundled samples "
                    + "don't live in Files");
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(Uri.parse(uri), "image/*");
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(view);
            Store.log(this, "open in Files: " + cur.prefix);
            return;
        } catch (ActivityNotFoundException e) {
            Store.log(this, "no image viewer for " + cur.prefix
                    + ", falling back to parent folder: " + e);
        } catch (Exception e) {
            Store.log(this, "open in Files failed for " + cur.prefix + ": " + e);
        }
        // Fallback: open the parent folder in the system picker/Files
        // at the picture's location.
        try {
            String folder = Store.prefs(this).getString("folderUri", "");
            String docId = DocumentsContract.getDocumentId(Uri.parse(uri));
            String parentId = DeletePolicy.parentDocumentId(docId);
            if (folder != null && !folder.isEmpty() && parentId != null) {
                Uri parent = DocumentsContract.buildDocumentUriUsingTree(
                        Uri.parse(folder), parentId);
                Intent tree = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                tree.putExtra(DocumentsContract.EXTRA_INITIAL_URI, parent);
                tree.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivity(tree);
                return;
            }
        } catch (Exception e) {
            Store.log(this, "parent-folder fallback failed: " + e);
        }
        toast("Couldn't open Files for this picture");
    }

    /** True when the persisted folder grant includes write (needed to
     *  delete). Folders picked before v0.3.21 are read-only. */
    private boolean folderGrantWritable() {
        String folder = Store.prefs(this).getString("folderUri", "");
        if (folder == null || folder.isEmpty()) return false;
        for (UriPermission p : getContentResolver().getPersistedUriPermissions()) {
            if (folder.equals(p.getUri().toString())) {
                return p.isWritePermission();
            }
        }
        return false;
    }

    private void confirmDeleteCurrent() {
        final Store.Entry cur = Store.currentEntry(this);
        if (cur == null) {
            toast("Nothing is showing");
            return;
        }
        final java.util.List<String> files = DeletePolicy.filesFor(
                cur.singleUri, cur.topUri, cur.bottomUri);
        if (files.isEmpty()) {
            toast("Pick a wallpaper folder first — the bundled samples "
                    + "can't be deleted");
            return;
        }
        if (!folderGrantWritable()) {
            // Read-only grant from an older pick: one re-pick of the
            // same folder upgrades it; position/history are preserved.
            new AlertDialog.Builder(this)
                    .setTitle("One-time folder re-pick")
                    .setMessage("Your wallpaper folder was picked "
                            + "read-only, so DuoCycle can't delete from "
                            + "it yet. Re-pick the same folder once to "
                            + "grant write access — your place, stars "
                            + "and history are kept. Or use \"Open in "
                            + "Files\" and delete it there.")
                    .setPositiveButton("Re-pick folder",
                            new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(
                                android.content.DialogInterface d, int w) {
                            pendingDeleteAfterPick = true;
                            pickFolder();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Delete picture?")
                .setMessage(DeletePolicy.confirmMessage(
                        prettyName(cur.displayName()), files.size()))
                .setPositiveButton("Delete",
                        new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(
                            android.content.DialogInterface d, int w) {
                        deleteCurrent(cur, files);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Delete the entry's file(s) off-thread, then rescan preserving
     *  cycle state and land on the following picture. */
    private void deleteCurrent(final Store.Entry cur,
                               final java.util.List<String> files) {
        final int oldIndex = Store.currentIndex(this);
        final String folder = Store.prefs(this).getString("folderUri", "");
        toast("Deleting…");
        new Thread(new Runnable() {
            @Override public void run() {
                int deleted = 0;
                String failure = null;
                for (String f : files) {
                    try {
                        if (DocumentsContract.deleteDocument(
                                getContentResolver(), Uri.parse(f))) {
                            deleted++;
                        } else if (failure == null) {
                            failure = "provider refused";
                        }
                    } catch (Exception e) {
                        if (failure == null) failure = String.valueOf(e);
                        Store.log(MainActivity.this,
                                "delete failed " + f + ": " + e);
                    }
                }
                Store.log(MainActivity.this, "delete " + cur.prefix + ": "
                        + deleted + "/" + files.size() + " file(s)"
                        + (failure != null ? " failure=" + failure : ""));
                if (deleted == 0) {
                    final String why = failure;
                    uiHandler.post(new Runnable() {
                        @Override public void run() {
                            toast("Couldn't delete (" + why + "). "
                                    + "Try \"Open in Files\" and delete "
                                    + "it there.");
                        }
                    });
                    return;
                }
                Store.clearStarExclude(MainActivity.this, cur.prefix);
                // Rescan so the deleted entry leaves the cycle; the
                // preserving resave remaps history/resume by prefix.
                Scanner.ScanResult res = (folder == null || folder.isEmpty())
                        ? null : Scanner.scan(MainActivity.this, Uri.parse(folder));
                if (res != null) {
                    Store.resaveEntriesPreservingState(MainActivity.this, res.entries);
                }
                java.util.List<Store.Entry> entries =
                        Store.loadEntries(MainActivity.this);
                int idx = DeletePolicy.indexAfterDelete(oldIndex, entries.size());
                Store.prefs(MainActivity.this).edit()
                        .putInt("currentIndex", Math.max(idx, 0))
                        .putInt("phase", 0)
                        .commit();
                Store.rescheduleCurrent(MainActivity.this, "picture deleted");
                final int deletedCount = deleted;
                final int totalFiles = files.size();
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        DuoWallpaperService.redrawAll("delete");
                        WidgetProvider.updateAll(MainActivity.this);
                        Store.Entry now = Store.currentEntry(MainActivity.this);
                        toast(deletedCount == totalFiles
                                ? "Deleted " + prettyName(cur.displayName())
                                        + (now != null
                                                ? " — now showing "
                                                        + prettyName(now.displayName())
                                                : " — folder is empty")
                                : "Deleted " + deletedCount + " of "
                                        + totalFiles + " files for "
                                        + prettyName(cur.displayName())
                                        + " — check Files for the rest");
                        refreshAll();
                    }
                });
            }
        }).start();
    }

    // ---------------- actions ----------------
    private void pickFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        // Write too (v0.3.21): delete needs it; read-only picks from
        // older builds are upgraded by re-picking the same folder.
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_FOLDER);
        } catch (Exception e) {
            Store.log(this, "folder picker failed: " + e);
            toast("No folder picker available: " + e.getMessage());
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PHOTO && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            saveWidgetPhoto(data.getData());
            return;
        }
        if (requestCode != REQ_FOLDER || resultCode != RESULT_OK || data == null) return;
        final Uri tree = data.getData();
        if (tree == null) return;
        try {
            int take = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (take == 0) take = Intent.FLAG_GRANT_READ_URI_PERMISSION;
            getContentResolver().takePersistableUriPermission(tree, take);
            Store.log(this, "persisted folder grant flags=" + take
                    + " writable=" + ((take
                            & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0));
        } catch (Exception e) {
            Store.log(this, "takePersistableUriPermission failed: " + e);
        }
        String name = tree.getLastPathSegment();
        String previousFolder = Store.prefs(this).getString("folderUri", "");
        boolean sameFolder = tree.toString().equals(previousFolder);
        Store.prefs(this).edit()
                .putString("folderUri", tree.toString())
                .putString("folderName", name != null ? name : tree.toString())
                .apply();
        Store.log(this, "folder picked: " + tree
                + (sameFolder ? " (same folder — preserving cycle state)" : ""));
        if (sameFolder) {
            // Re-pick (e.g. upgrading a read-only grant for delete):
            // rescan without resetting position/history/stars.
            rescanPreservingAsync(tree);
        } else {
            Store.prefs(this).edit()
                    .putInt("currentIndex", 0).putInt("phase", 0).apply();
            scanAsync(tree);
        }
    }

    private void rescanFolder() {
        String folder = Store.prefs(this).getString("folderUri", "");
        if (folder == null || folder.isEmpty()) {
            toast("Pick a folder first");
            return;
        }
        scanAsync(Uri.parse(folder));
    }

    /** Save-priority-names result toast; counts agree with Diagnostics. */
    private void toastPriorityCounts() {
        Store.FavCounts fc = Store.favCounts(this);
        Store.log(this, "priority names saved: " + fc.auto + " of " + fc.total
                + " match by name (pool " + fc.boosted + ")");
        toast(fc.auto > 0
                ? "Priority names saved — " + fc.auto + " of " + fc.total
                        + " pictures match by name"
                : "Priority names saved — 0 of " + fc.total + " match. "
                        + "A name must appear as a word in the filename or "
                        + "its subfolder, e.g. alex-beach.jpg");
    }

    /**
     * One-time v0.3.10 backfill: entries scanned before matchKey existed
     * only matched on the pair prefix, missing names after -top/-bottom
     * and in subfolder names. Rescan silently, preserving cycle state.
     */
    private void maybeBackfillMatchKeys() {
        if (backfillRunning || !Store.entriesNeedMatchKeyBackfill(this)) return;
        final String folder = Store.prefs(this).getString("folderUri", "");
        if (folder == null || folder.isEmpty()) return;
        backfillRunning = true;
        Store.log(this, "matchKey backfill rescan starting");
        new Thread(new Runnable() {
            @Override public void run() {
                final Scanner.ScanResult res =
                        Scanner.scan(MainActivity.this, Uri.parse(folder));
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        backfillRunning = false;
                        if (res.entries.isEmpty()) {
                            Store.log(MainActivity.this,
                                    "matchKey backfill: scan empty, keeping old entries");
                            if (pendingPriorityToast) {
                                pendingPriorityToast = false;
                                toastPriorityCounts();
                            }
                            return;
                        }
                        Store.resaveEntriesPreservingState(MainActivity.this, res.entries);
                        WidgetProvider.updateAll(MainActivity.this);
                        refreshAll();
                        if (pendingPriorityToast) {
                            pendingPriorityToast = false;
                            toastPriorityCounts();
                        }
                    }
                });
            }
        }).start();
    }

    private void scanAsync(final Uri tree) {
        toast("Scanning folder…");
        new Thread(new Runnable() {
            @Override public void run() {
                final Scanner.ScanResult res = Scanner.scan(MainActivity.this, tree);
                Store.saveEntries(MainActivity.this, res.entries);
                Store.prefs(MainActivity.this).edit()
                        .putInt("currentIndex", 0).putInt("phase", 0)
                        .commit();
                Store.rescheduleCurrent(MainActivity.this, "folder scanned");
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        toast("Found " + res.summary);
                        DuoWallpaperService.redrawAll("scan");
                        WidgetProvider.updateAll(MainActivity.this);
                        refreshAll();
                    }
                });
            }
        }).start();
    }

    /** Same-folder re-pick rescan (v0.3.21): preserving, and if the
     *  re-pick was to grant write for a delete, reopen that confirm. */
    private void rescanPreservingAsync(final Uri tree) {
        toast("Scanning folder…");
        new Thread(new Runnable() {
            @Override public void run() {
                final Scanner.ScanResult res = Scanner.scan(MainActivity.this, tree);
                if (!res.entries.isEmpty()) {
                    Store.resaveEntriesPreservingState(MainActivity.this, res.entries);
                }
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        toast("Found " + res.summary);
                        DuoWallpaperService.redrawAll("rescan");
                        WidgetProvider.updateAll(MainActivity.this);
                        refreshAll();
                        if (pendingDeleteAfterPick) {
                            pendingDeleteAfterPick = false;
                            confirmDeleteCurrent();
                        }
                    }
                });
            }
        }).start();
    }

    // ---------------- favorites manager (v0.3.18, tiers v0.3.28) ----------------
    private static final class FavItem {
        int index;
        Store.Entry entry;
        int manualTier;      // FavoritesPolicy.TIER_*
        int tier;            // effective tier
        boolean auto, excluded;
        String keyword;
        String section;      // Gold / Silver / Auto-gold / Excluded
        String header;       // non-null = section header row
    }

    /** Sections in order: manual Gold, manual Silver, Auto-gold
     *  (priority name, no manual tier), Excluded last; folder order
     *  within each. Auto items show even when the auto toggle is off
     *  (labeled), so the list always explains the pools. */
    private java.util.List<FavItem> favoriteItems() {
        java.util.List<Store.Entry> entries = Store.loadEntries(this);
        java.util.Set<String> silver = Store.favoriteKeys(this);
        java.util.Set<String> gold = Store.goldKeys(this);
        java.util.Set<String> excluded = Store.excludedKeys(this);
        java.util.List<String> keywords = Store.priorityKeywords(this);
        boolean autoOn = Store.autoFavorites(this);
        java.util.Map<String, java.util.List<FavItem>> bySection =
                new java.util.LinkedHashMap<>();
        for (String name : new String[]{"Gold", "Silver", "Auto-gold", "Excluded"}) {
            bySection.put(name, new java.util.ArrayList<FavItem>());
        }
        for (int i = 0; i < entries.size(); i++) {
            Store.Entry e = entries.get(i);
            FavItem it = new FavItem();
            it.index = i;
            it.entry = e;
            boolean ms = e.prefix != null && silver.contains(e.prefix);
            boolean mg = e.prefix != null && gold.contains(e.prefix);
            it.manualTier = mg ? FavoritesPolicy.TIER_GOLD
                    : ms ? FavoritesPolicy.TIER_SILVER : FavoritesPolicy.TIER_NONE;
            it.excluded = e.prefix != null && excluded.contains(e.prefix);
            it.keyword = FavoritesPolicy.matchedKeyword(e.matchText(), keywords);
            it.auto = it.keyword != null;
            it.tier = FavoritesPolicy.tierOf(ms, mg, it.auto, it.excluded, autoOn);
            if (mg) it.section = "Gold";
            else if (ms) it.section = "Silver";
            else if (it.auto && it.excluded) it.section = "Excluded";
            else if (it.auto) it.section = "Auto-gold";
            else continue;
            bySection.get(it.section).add(it);
        }
        java.util.List<FavItem> out = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, java.util.List<FavItem>> sec
                : bySection.entrySet()) {
            if (sec.getValue().isEmpty()) continue;
            FavItem head = new FavItem();
            head.header = sec.getKey() + "  (" + sec.getValue().size() + ")";
            out.add(head);
            out.addAll(sec.getValue());
        }
        return out;
    }

    private void showFavorites() {
        final Dialog dialog = new Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(rounded(Color.rgb(22, 19, 42), CARD_EDGE, 20));
        root.setPadding(dp(18), dp(16), dp(18), dp(14));
        root.addView(text("★ Favorites", 22, TEXT, true));
        final TextView header = text("", 13.5f, MUTED, false);
        root.addView(header);
        addSpace(root, 6);
        final ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(dp(6));
        final FavAdapter adapter = new FavAdapter(dialog, header);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        Button close = button("Close", false);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        root.addView(close);
        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = getResources().getDisplayMetrics().widthPixels;
            int h = getResources().getDisplayMetrics().heightPixels;
            dialog.getWindow().setLayout(
                    Math.min(w - dp(24), dp(640)), Math.round(h * 0.88f));
        }
        adapter.reload();
        dialog.show();
        Store.log(this, "favorites manager opened: " + adapter.getCount() + " rows");
    }

    private final class FavAdapter extends BaseAdapter {
        private final Dialog dialog;
        private final TextView header;
        private java.util.List<FavItem> items = new java.util.ArrayList<>();
        private final java.util.Map<String, Bitmap> thumbCache =
                new java.util.HashMap<>();
        private final java.util.Set<String> thumbLoading =
                new java.util.HashSet<>();
        private final java.util.concurrent.ExecutorService thumbPool =
                java.util.concurrent.Executors.newFixedThreadPool(2);

        FavAdapter(Dialog dialog, TextView header) {
            this.dialog = dialog;
            this.header = header;
        }

        void reload() {
            items = favoriteItems();
            Store.FavCounts fc = Store.favCounts(MainActivity.this);
            header.setText(items.isEmpty()
                    ? "No favorites yet — tap the ☆ to make a picture "
                            + "silver (again for gold), or set Priority "
                            + "names and matching pictures become auto-gold."
                    : "★ " + fc.gold + " gold (" + fc.autoGold
                            + " auto by name)  •  ★ " + fc.silver + " silver"
                            + "  •  " + fc.boosted + " of " + fc.total
                            + (fc.excluded > 0 ? "  •  " + fc.excluded + " excluded" : "")
                            + (Store.autoFavorites(MainActivity.this)
                                    ? "" : "  •  auto-gold is OFF")
                            + "\nBoost turns favor gold 3-to-1 over silver. "
                            + "Tap a picture to show it now.");
            notifyDataSetChanged();
        }

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return pos; }
        @Override public boolean isEnabled(int pos) {
            return items.get(pos).header == null;
        }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            final FavItem it = items.get(pos);
            if (it.header != null) {
                TextView head;
                if (convert instanceof TextView
                        && "favHeader".equals(convert.getTag())) {
                    head = (TextView) convert;
                } else {
                    head = text("", 15, TEXT, true);
                    head.setTag("favHeader");
                    head.setPadding(dp(4), dp(12), dp(4), dp(2));
                }
                boolean goldSec = it.header.startsWith("Gold")
                        || it.header.startsWith("Auto-gold");
                head.setText((goldSec ? "★ " : it.header.startsWith("Silver")
                        ? "★ " : "") + it.header);
                head.setTextColor(it.header.startsWith("Gold")
                        ? Color.rgb(255, 201, 77)
                        : it.header.startsWith("Silver")
                                ? Color.rgb(192, 200, 216)
                                : it.header.startsWith("Auto-gold")
                                        ? Color.rgb(255, 201, 77) : FAINT);
                return head;
            }
            LinearLayout row;
            ImageView thumb;
            TextView name, reason;
            Button action, action2;
            if (convert instanceof LinearLayout
                    && convert.getTag() instanceof Object[]) {
                row = (LinearLayout) convert;
                Object[] parts = (Object[]) convert.getTag();
                thumb = (ImageView) parts[0];
                name = (TextView) parts[1];
                reason = (TextView) parts[2];
                action = (Button) parts[3];
                action2 = (Button) parts[4];
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(rounded(Color.rgb(32, 28, 56), CARD_EDGE, 14));
                row.setPadding(dp(10), dp(8), dp(10), dp(8));
                thumb = new ImageView(MainActivity.this);
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setBackground(gradient(
                        Color.rgb(0, 90, 95), Color.rgb(70, 36, 130), 10));
                thumb.setClipToOutline(true);
                thumb.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(),
                                view.getHeight(), dp(10));
                    }
                });
                LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(
                        dp(76), dp(56));
                thumbLp.setMargins(0, 0, dp(12), 0);
                thumb.setLayoutParams(thumbLp);
                row.addView(thumb);
                LinearLayout labels = new LinearLayout(MainActivity.this);
                labels.setOrientation(LinearLayout.VERTICAL);
                labels.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                name = text("", 15.5f, TEXT, true);
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                labels.addView(name);
                reason = text("", 12.5f, MUTED, false);
                labels.addView(reason);
                row.addView(labels);
                LinearLayout buttons = new LinearLayout(MainActivity.this);
                buttons.setOrientation(LinearLayout.VERTICAL);
                action = button("", false);
                action2 = button("", false);
                for (Button b : new Button[]{action, action2}) {
                    b.setTextSize(13f);
                    b.setMinHeight(dp(40));
                    b.setPadding(dp(10), dp(4), dp(10), dp(4));
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    blp.setMargins(dp(8), dp(2), 0, dp(2));
                    b.setLayoutParams(blp);
                    buttons.addView(b);
                }
                row.addView(buttons);
                row.setTag(new Object[]{thumb, name, reason, action, action2});
            }
            boolean dimmed = "Excluded".equals(it.section);
            row.setAlpha(dimmed ? 0.55f : 1f);
            name.setText(prettyName(it.entry.displayName()));
            String kw = it.keyword == null ? "" : " “" + it.keyword + "”";
            if ("Gold".equals(it.section)) {
                reason.setText("★ Gold — starred by you"
                        + (it.auto ? "  •  also matches" + kw : ""));
                reason.setTextColor(Color.rgb(255, 201, 77));
            } else if ("Silver".equals(it.section)) {
                reason.setText("★ Silver — starred by you"
                        + (it.auto ? "  •  also matches" + kw : ""));
                reason.setTextColor(Color.rgb(192, 200, 216));
            } else if ("Auto-gold".equals(it.section)) {
                reason.setText("★ Auto-gold — filename matches" + kw
                        + (Store.autoFavorites(MainActivity.this)
                                ? "" : " (auto-gold OFF)"));
                reason.setTextColor(Color.rgb(255, 201, 77));
            } else {
                reason.setText("Excluded — matches" + kw
                        + " but kept out of the pools");
                reason.setTextColor(FAINT);
            }
            // Tier buttons per section: promote/demote + remove/exclude.
            final String pretty = prettyName(it.entry.displayName());
            if ("Gold".equals(it.section)) {
                action.setText("Silver");
                action.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setTier(MainActivity.this, it.entry,
                                FavoritesPolicy.TIER_SILVER, false,
                                "favorites-manager");
                        toast("★ Silver favorite: " + pretty);
                        reload(); refreshAll();
                    }
                });
                action2.setText("Remove");
                action2.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setTier(MainActivity.this, it.entry,
                                FavoritesPolicy.TIER_NONE, false,
                                "favorites-manager");
                        toast("Removed star: " + pretty
                                + (it.auto && !it.excluded
                                        ? " (still auto-gold by name)" : ""));
                        reload(); refreshAll();
                    }
                });
            } else if ("Silver".equals(it.section)) {
                action.setText("Gold");
                action.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setTier(MainActivity.this, it.entry,
                                FavoritesPolicy.TIER_GOLD, false,
                                "favorites-manager");
                        toast("★ Gold favorite: " + pretty);
                        reload(); refreshAll();
                    }
                });
                action2.setText("Remove");
                action2.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setTier(MainActivity.this, it.entry,
                                FavoritesPolicy.TIER_NONE, false,
                                "favorites-manager");
                        toast("Removed star: " + pretty
                                + (it.auto && !it.excluded
                                        ? " (still auto-gold by name)" : ""));
                        reload(); refreshAll();
                    }
                });
            } else if ("Auto-gold".equals(it.section)) {
                action.setText("Silver");
                action.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setTier(MainActivity.this, it.entry,
                                FavoritesPolicy.TIER_SILVER, false,
                                "favorites-manager");
                        toast("★ Silver favorite: " + pretty
                                + " (demoted from auto-gold)");
                        reload(); refreshAll();
                    }
                });
                action2.setText("Exclude");
                action2.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setExcluded(MainActivity.this, it.entry, true,
                                "favorites-manager");
                        toast("Excluded from favorites: " + pretty);
                        reload(); refreshAll();
                    }
                });
            } else { // Excluded
                action.setText("Restore");
                action.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setExcluded(MainActivity.this, it.entry, false,
                                "favorites-manager");
                        toast("Restored to auto-gold: " + pretty);
                        reload(); refreshAll();
                    }
                });
                action2.setText("Silver");
                action2.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Store.setTier(MainActivity.this, it.entry,
                                FavoritesPolicy.TIER_SILVER, false,
                                "favorites-manager");
                        toast("★ Silver favorite: " + pretty);
                        reload(); refreshAll();
                    }
                });
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String shown = Store.showEntry(MainActivity.this,
                            it.index, "favorites-manager");
                    DuoWallpaperService.redrawAll("favorites-manager");
                    toast("Now showing: " + prettyName(shown));
                    dialog.dismiss();
                    refreshAll();
                }
            });
            loadThumb(thumb, Store.uriForRole(MainActivity.this, it.entry, "top"));
            return row;
        }

        /** Lazy capped thumbnails: decode off-thread at <=192px, cache
         *  by URI, ignore results for rows recycled to another picture. */
        private void loadThumb(final ImageView thumb, final String uri) {
            thumb.setTag(uri);
            if (uri == null) { thumb.setImageBitmap(null); return; }
            Bitmap cached;
            synchronized (thumbCache) { cached = thumbCache.get(uri); }
            if (cached != null) { thumb.setImageBitmap(cached); return; }
            thumb.setImageBitmap(null);
            synchronized (thumbLoading) {
                if (!thumbLoading.add(uri)) return;
            }
            thumbPool.execute(new Runnable() {
                @Override public void run() {
                    Bitmap bmp = null;
                    try {
                        bmp = Img.decodeCapped(MainActivity.this, uri, 192, 144);
                    } catch (Throwable ignored) { }
                    final Bitmap result = bmp;
                    synchronized (thumbCache) {
                        if (result != null) {
                            if (thumbCache.size() > 160) thumbCache.clear();
                            thumbCache.put(uri, result);
                        }
                    }
                    synchronized (thumbLoading) { thumbLoading.remove(uri); }
                    if (result != null) {
                        uiHandler.post(new Runnable() {
                            @Override public void run() {
                                if (uri.equals(thumb.getTag())) {
                                    thumb.setImageBitmap(result);
                                } else {
                                    notifyDataSetChanged();
                                }
                            }
                        });
                    }
                }
            });
        }
    }

    // ---------------- widget settings ----------------
    private void pickWidgetDate() {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(Store.widgetTarget(this));
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker view, int year, int month, int day) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(Store.widgetTarget(MainActivity.this));
                c.set(Calendar.YEAR, year);
                c.set(Calendar.MONTH, month);
                c.set(Calendar.DAY_OF_MONTH, day);
                saveWidgetTarget(c.getTimeInMillis());
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickWidgetTime() {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(Store.widgetTarget(this));
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker view, int hour, int minute) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(Store.widgetTarget(MainActivity.this));
                c.set(Calendar.HOUR_OF_DAY, hour);
                c.set(Calendar.MINUTE, minute);
                c.set(Calendar.SECOND, 0);
                saveWidgetTarget(c.getTimeInMillis());
            }
        }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show();
    }

    private void saveWidgetTarget(long millis) {
        Store.prefs(this).edit().putLong("widgetTargetMillis", millis).apply();
        Store.log(this, "widget target set: "
                + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis)));
        WidgetProvider.updateAll(this);
        refreshAll();
    }

    private void pickWidgetPhoto() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(i, REQ_PHOTO);
        } catch (Exception e) {
            Store.log(this, "photo picker failed: " + e);
            toast("No photo picker available: " + e.getMessage());
        }
    }

    /** Copy the picked photo into app-private storage (downscaled), so the
     *  widget keeps it even if the SAF grant is later lost. */
    private void saveWidgetPhoto(final Uri uri) {
        toast("Saving widget photo\u2026");
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                try {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    InputStream in1 = getContentResolver().openInputStream(uri);
                    BitmapFactory.decodeStream(in1, null, bounds);
                    if (in1 != null) in1.close();
                    int sample = 1;
                    while (bounds.outWidth / (sample * 2) >= 1024 && sample < 16) sample *= 2;
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    InputStream in2 = getContentResolver().openInputStream(uri);
                    Bitmap bmp = BitmapFactory.decodeStream(in2, null, opts);
                    if (in2 != null) in2.close();
                    if (bmp != null) {
                        FileOutputStream out =
                                new FileOutputStream(Store.widgetPhotoFile(MainActivity.this));
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out);
                        out.close();
                        bmp.recycle();
                        ok = true;
                    }
                } catch (Exception e) {
                    Store.log(MainActivity.this, "widget photo save failed: " + e);
                }
                final boolean success = ok;
                Store.log(MainActivity.this, "widget photo saved=" + success);
                uiHandler.post(new Runnable() {
                    @Override public void run() {
                        toast(success
                                ? (Store.widgetPhotoSource(MainActivity.this)
                                        == Store.PHOTO_COUNTDOWN
                                        ? "Countdown photo updated"
                                        : "Countdown photo saved \u2014 switch Widget photo "
                                                + "to Countdown photo to show it")
                                : "Could not read that photo \u2014 widget unchanged");
                        WidgetProvider.updateAll(MainActivity.this);
                        refreshAll();
                    }
                });
            }
        }).start();
    }

    private void setWallpaper() {
        ComponentName comp = new ComponentName(this, DuoWallpaperService.class);
        try {
            Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
            i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, comp);
            startActivity(i);
            Store.log(this, "launched ACTION_CHANGE_LIVE_WALLPAPER");
        } catch (Exception e) {
            Store.log(this, "change-live-wallpaper failed, trying chooser: " + e);
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (Exception e2) {
                Store.log(this, "live wallpaper chooser failed: " + e2);
                toast("Open Settings → Wallpaper → Live wallpapers → DuoCycle");
            }
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}
