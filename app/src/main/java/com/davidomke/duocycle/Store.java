package com.davidomke.duocycle;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/** Shared state + logging. Both wallpaper engines read the same prefs, so pairs advance in sync. */
public final class Store {
    public static final String PREFS = "duocycle";
    public static final int SOURCE_TOP = 0, SOURCE_BOTTOM = 1, SOURCE_ALTERNATE = 2;

    public static final class Entry {
        public String prefix;      // sort/display key, e.g. 01-moonlit-hills
        public String topUri;      // content:// or asset:// URI, may be null
        public String bottomUri;   // may be null
        public String singleUri;   // unpaired image used on every screen, may be null
        public String matchKey;    // full filename(s)+subfolder for priority-name
                                   // matching (v0.3.10); null on pre-0.3.10 scans
        public String folder;      // subfolder name, "" at root (v0.3.16
                                   // collage matching); null on older scans
        public boolean isPair() { return singleUri == null; }
        public String displayName() { return prefix; }
        /** Text priority names match against; prefix until a rescan fills matchKey. */
        public String matchText() {
            return matchKey != null && !matchKey.isEmpty() ? matchKey : prefix;
        }
    }

    private Store() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- logging ----------
    public static File logFile(Context c) {
        File dir = c.getExternalFilesDir(null);
        if (dir == null) dir = c.getFilesDir();
        return new File(dir, "SEND-ME.log");
    }

    public static synchronized void log(Context c, String msg) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        String line = stamp + " " + msg + "\n";
        try {
            File f = logFile(c);
            if (f.length() > 512 * 1024) { // keep it bounded
                File old = new File(f.getParentFile(), "SEND-ME.old.log");
                if (old.exists()) old.delete();
                f.renameTo(old);
            }
            FileWriter w = new FileWriter(f, true);
            w.write(line);
            w.close();
        } catch (Exception ignored) { }
        android.util.Log.i("DuoCycle", msg);
    }

    /** Uncaught-crash stack to SEND-ME.log (v0.3.13). Deliberately NOT
     *  synchronized on log(): the crashing thread may already hold it. */
    public static void logCrash(Context c, Thread t, Throwable e) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(new Date());
            FileWriter w = new FileWriter(logFile(c), true);
            w.write(stamp + " CRASH build=" + BuildInfo.STAMP
                    + " thread=" + (t == null ? "?" : t.getName()) + "\n" + sw + "\n");
            w.close();
        } catch (Throwable ignored) { }
    }

    // ---------- entries ----------
    public static List<Entry> sampleEntries() {
        List<Entry> out = new ArrayList<>();
        Entry a = new Entry();
        a.prefix = "sample-moonlit-hills";
        a.topUri = "asset://samples/sample-moonlit-hills-top-1920x1080.jpg";
        a.bottomUri = "asset://samples/sample-moonlit-hills-bottom-1280x960.jpg";
        out.add(a);
        Entry b = new Entry();
        b.prefix = "sample-aurora-lake";
        b.topUri = "asset://samples/sample-aurora-lake-top-1920x1080.jpg";
        b.bottomUri = "asset://samples/sample-aurora-lake-bottom-1280x960.jpg";
        out.add(b);
        return out;
    }

    public static synchronized void saveEntries(Context c, List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : entries) {
            sb.append(nz(e.prefix)).append('\t')
              .append(nz(e.topUri)).append('\t')
              .append(nz(e.bottomUri)).append('\t')
              .append(nz(e.singleUri)).append('\t')
              .append(nz(e.matchKey)).append('\t')
              .append(nz(e.folder)).append('\n');
        }
        // Indices may shift with a new/rescanned folder, so the Previous
        // back-stack (stored indices) is no longer trustworthy. Same for
        // the favorites-boost cadence counter + sequential resume index.
        // Starred keys are entry prefixes, so stars survive rescans.
        SharedPreferences.Editor ed = prefs(c).edit()
                .putString("entries", sb.toString())
                .remove("historyStack")
                .remove("advanceCounter")
                .remove("seqResumeIndex");
        // Shuffle bag (v0.3.30): reconcile with the scanned folder —
        // vanished keys drop, new keys join the remaining bag. The
        // scan flow lands on index 0, so that entry counts as showing.
        if (shuffleNoRepeat(c)) {
            List<String> all = entryKeys(entries);
            List<String> bag = ShuffleBag.reconcile(
                    ShuffleBag.decode(prefs(c).getString("shuffleBag", "")),
                    ShuffleBag.decode(prefs(c).getString("shuffleBagKnown", "")),
                    all, entries.isEmpty() ? null : entries.get(0).prefix,
                    new Random());
            ed.putString("shuffleBag", ShuffleBag.encode(bag))
              .putString("shuffleBagKnown", ShuffleBag.encode(all));
            log(c, "shuffle bag reconciled on scan: " + bag.size()
                    + " of " + all.size() + " left");
        }
        ed.apply();
    }

    /** Entry keys (prefixes) in scan order, for the shuffle bag. */
    private static List<String> entryKeys(List<Entry> entries) {
        List<String> keys = new ArrayList<>();
        for (Entry e : entries) keys.add(e.prefix);
        return keys;
    }

    /**
     * Replace entries after a rescan WITHOUT resetting the cycle
     * (v0.3.10 matchKey backfill): current picture, phase, schedule,
     * Previous history, boost counter and sequential-resume all carry
     * over, remapped by prefix in case indices shifted. Unlike
     * saveEntries, which is for a user-picked/rescanned folder.
     */
    public static synchronized void resaveEntriesPreservingState(
            Context c, List<Entry> entries) {
        List<Entry> old = loadEntries(c);
        SharedPreferences p = prefs(c);
        int cur = currentIndex(c);
        String curPrefix = cur >= 0 && cur < old.size() ? old.get(cur).prefix : null;
        int resume = p.getInt("seqResumeIndex", -1);
        String resumePrefix = resume >= 0 && resume < old.size()
                ? old.get(resume).prefix : null;
        java.util.Map<String, Integer> newIndex = new java.util.HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            if (!newIndex.containsKey(entries.get(i).prefix)) {
                newIndex.put(entries.get(i).prefix, i);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Entry e : entries) {
            sb.append(nz(e.prefix)).append('\t')
              .append(nz(e.topUri)).append('\t')
              .append(nz(e.bottomUri)).append('\t')
              .append(nz(e.singleUri)).append('\t')
              .append(nz(e.matchKey)).append('\t')
              .append(nz(e.folder)).append('\n');
        }
        SharedPreferences.Editor ed = p.edit().putString("entries", sb.toString());
        Integer mappedCur = curPrefix != null ? newIndex.get(curPrefix) : null;
        if (mappedCur != null) ed.putInt("currentIndex", mappedCur);
        Integer mappedResume = resumePrefix != null ? newIndex.get(resumePrefix) : null;
        if (mappedResume != null) ed.putInt("seqResumeIndex", mappedResume);
        else ed.remove("seqResumeIndex");
        // Remap Previous history indices by prefix; drop vanished entries.
        String history = p.getString("historyStack", "");
        if (history != null && !history.isEmpty()) {
            StringBuilder hb = new StringBuilder();
            for (String token : history.split(",")) {
                String[] parts = token.split(":");
                if (parts.length != 2) continue;
                try {
                    int oi = Integer.parseInt(parts[0]);
                    if (oi < 0 || oi >= old.size()) continue;
                    Integer ni = newIndex.get(old.get(oi).prefix);
                    if (ni == null) continue;
                    if (hb.length() > 0) hb.append(',');
                    hb.append(ni).append(':').append("1".equals(parts[1]) ? 1 : 0);
                } catch (NumberFormatException ignored) { }
            }
            ed.putString("historyStack", hb.toString());
        }
        // Shuffle bag (v0.3.30): same reconcile as a fresh scan, but
        // the showing picture is the preserved current entry. This
        // path also serves delete (the deleted key drops out).
        if (shuffleNoRepeat(c)) {
            List<String> all = entryKeys(entries);
            List<String> bag = ShuffleBag.reconcile(
                    ShuffleBag.decode(p.getString("shuffleBag", "")),
                    ShuffleBag.decode(p.getString("shuffleBagKnown", "")),
                    all, mappedCur != null ? curPrefix : null, new Random());
            ed.putString("shuffleBag", ShuffleBag.encode(bag))
              .putString("shuffleBagKnown", ShuffleBag.encode(all));
            log(c, "shuffle bag reconciled on preserving rescan: "
                    + bag.size() + " of " + all.size() + " left");
        }
        ed.commit();
        log(c, "entries resaved preserving state: " + entries.size()
                + " entries, current " + curPrefix + " -> index " + mappedCur);
    }

    /** True when entries predate matchKey (pre-0.3.10) or folder
     *  (pre-0.3.16); a preserving rescan backfills both. */
    public static boolean entriesNeedMatchKeyBackfill(Context c) {
        String folder = prefs(c).getString("folderUri", "");
        if (folder == null || folder.isEmpty()) return false;
        for (Entry e : loadEntries(c)) {
            if (e.matchKey == null || e.folder == null) return true;
        }
        return false;
    }

    public static List<Entry> loadEntries(Context c) {
        String folder = prefs(c).getString("folderUri", "");
        if (folder == null || folder.isEmpty()) return sampleEntries();
        String raw = prefs(c).getString("entries", "");
        List<Entry> out = new ArrayList<>();
        if (raw != null) {
            for (String line : raw.split("\n")) {
                if (line.trim().isEmpty()) continue;
                String[] p = line.split("\t", -1);
                if (p.length < 4) continue;
                Entry e = new Entry();
                e.prefix = p[0];
                e.topUri = emptyToNull(p[1]);
                e.bottomUri = emptyToNull(p[2]);
                e.singleUri = emptyToNull(p[3]);
                e.matchKey = p.length >= 5 ? emptyToNull(p[4]) : null;
                // Col 6 absent on pre-0.3.16 scans -> null (unknown),
                // present-but-empty -> "" (root). Backfill keys off null.
                e.folder = p.length >= 6 ? p[5] : null;
                out.add(e);
            }
        }
        return out;
    }

    private static String nz(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' '); }
    private static String emptyToNull(String s) { return (s == null || s.isEmpty()) ? null : s; }

    // ---------- settings ----------
    /** "Everything else" timer: the original interval pref, chips
     *  {1,5,15,30,60}; corrupt/0 reads as 15. */
    public static int intervalMin(Context c) {
        return AdvancePolicy.clampIntervalMin(prefs(c).getInt("intervalMin", 15));
    }
    /** "Gold stay" timer (v0.3.20 favorites timer, renamed for tiers
     *  in v0.3.28; same pref, so the setting carries over). Absent
     *  pref migrates to the current interval. */
    public static int favoriteIntervalMin(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("favoriteIntervalMin")) return intervalMin(c);
        return AdvancePolicy.clampFavoriteIntervalMin(
                p.getInt("favoriteIntervalMin", 15));
    }
    public static int goldIntervalMin(Context c) { return favoriteIntervalMin(c); }
    /** "Silver stay" timer (v0.3.28). Absent pref defaults to the old
     *  favorites (now gold) timer, so silver pictures keep exactly
     *  the stay they had as plain stars until the user separates
     *  the tiers. */
    public static int silverIntervalMin(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("silverIntervalMin")) return favoriteIntervalMin(c);
        return AdvancePolicy.clampFavoriteIntervalMin(
                p.getInt("silverIntervalMin", 15));
    }
    /** Interval governing the currently scheduled picture, stored
     *  alongside nextChange so the advance guard uses the class that
     *  was showing, not whichever timer was edited since. Legacy
     *  schedules (pref absent) read as the everything-else timer. */
    public static int scheduledIntervalMin(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("scheduledIntervalMin")) return intervalMin(c);
        return AdvancePolicy.clampScheduledIntervalMin(
                p.getInt("scheduledIntervalMin", 15));
    }
    /** Timer that applies to an entry, by its favorite tier. */
    public static int intervalForEntry(Context c, Entry e) {
        return AdvancePolicy.intervalForTier(tierOf(c, e),
                goldIntervalMin(c), silverIntervalMin(c), intervalMin(c));
    }
    public static boolean currentIsFavorite(Context c) {
        return isBoosted(c, currentEntry(c));
    }
    public static int currentTier(Context c) {
        return tierOf(c, currentEntry(c));
    }
    /** Reschedule the showing picture from now by its (possibly new)
     *  class. Used when timers, stars, excludes, priority names or the
     *  auto toggle change what class the current picture is in. */
    public static synchronized void rescheduleCurrent(Context c, String reason) {
        Entry cur = currentEntry(c);
        int mins = intervalForEntry(c, cur);
        long next = System.currentTimeMillis() + mins * 60000L;
        prefs(c).edit().putLong("nextChange", next)
                .putInt("scheduledIntervalMin", mins).commit();
        log(c, "rescheduled (" + reason + "): current tier="
                + FavoritesPolicy.tierLabel(tierOf(c, cur))
                + ", next in " + mins + " min");
        WidgetProvider.updateAll(c);
    }
    public static void setFavoriteIntervalMin(Context c, int mins) {
        setGoldIntervalMin(c, mins);
    }
    public static void setGoldIntervalMin(Context c, int mins) {
        int m = AdvancePolicy.clampFavoriteIntervalMin(mins);
        prefs(c).edit().putInt("favoriteIntervalMin", m).commit();
        log(c, "gold-stay interval set to " + m + " min");
        if (currentTier(c) == FavoritesPolicy.TIER_GOLD)
            rescheduleCurrent(c, "gold timer changed");
        else WidgetProvider.updateAll(c);
    }
    public static void setSilverIntervalMin(Context c, int mins) {
        int m = AdvancePolicy.clampFavoriteIntervalMin(mins);
        prefs(c).edit().putInt("silverIntervalMin", m).commit();
        log(c, "silver-stay interval set to " + m + " min");
        if (currentTier(c) == FavoritesPolicy.TIER_SILVER)
            rescheduleCurrent(c, "silver timer changed");
        else WidgetProvider.updateAll(c);
    }
    public static void setOtherIntervalMin(Context c, int mins) {
        int m = AdvancePolicy.clampIntervalMin(mins);
        prefs(c).edit().putInt("intervalMin", m).commit();
        log(c, "everything-else interval set to " + m + " min");
        if (currentTier(c) == FavoritesPolicy.TIER_NONE)
            rescheduleCurrent(c, "everything-else timer changed");
        else WidgetProvider.updateAll(c);
    }
    public static long lastAdvanceAt(Context c) { return prefs(c).getLong("lastAdvanceAt", 0L); }
    public static String lastAdvanceReason(Context c) {
        String r = prefs(c).getString("lastAdvanceReason", "");
        return r == null ? "" : r;
    }
    public static long lastIntervalAdvanceAt(Context c) {
        return prefs(c).getLong("lastIntervalAdvanceAt", 0L);
    }
    /**
     * Double-tap-to-advance toggle (v0.3.2). Until the user flips it,
     * the default is by device class: ON for dual-screen, OFF for a
     * single-screen phone — some phone launchers deliver
     * ordinary tap/swipe touch-ups to the wallpaper, which the old loose
     * double-tap check mistook for advance gestures.
     */
    public static boolean doubleTapEnabled(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains("doubleTapAdvance")) return p.getBoolean("doubleTapAdvance", false);
        return isDualScreen(c);
    }
    public static boolean doubleTapExplicit(Context c) {
        return prefs(c).contains("doubleTapAdvance");
    }
    public static void setDoubleTapEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean("doubleTapAdvance", on).commit();
        log(c, "doubleTapAdvance=" + on + " (explicit)");
    }
    public static boolean isDualScreen(Context c) {
        if (engineCount(c) >= 2) return true;
        try {
            DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
            return dm != null && dm.getDisplays().length >= 2;
        } catch (Exception e) {
            return false;
        }
    }

    // Global double-tap cooldown across engines (single process: the
    // manifest declares no android:process, so a static is authoritative).
    private static long lastDoubleTapAdvanceAt = 0L;
    public static synchronized boolean claimDoubleTapAdvance() {
        long now = System.currentTimeMillis();
        if (!AdvancePolicy.doubleTapCooldownElapsed(now, lastDoubleTapAdvanceAt)) return false;
        lastDoubleTapAdvanceAt = now;
        return true;
    }

    // Rejected-gesture logging, capped so normal phone use can't spam the log.
    private static long lastRejectLogAt = 0L;
    private static int suppressedRejects = 0;
    public static synchronized void logRejectedTap(Context c, String reason) {
        long now = System.currentTimeMillis();
        if (now - lastRejectLogAt < 10000L) { suppressedRejects++; return; }
        String extra = suppressedRejects > 0 ? " (+" + suppressedRejects + " suppressed)" : "";
        suppressedRejects = 0;
        lastRejectLogAt = now;
        log(c, "double-tap rejected: " + reason + extra);
    }
    /**
     * Notification-shade controls toggle (v0.3.26). Default OFF: an
     * ongoing notification must be asked for, never sprung on the user.
     * Turning it on asks for POST_NOTIFICATIONS (Android 13+) tap-only
     * from the settings card; NotifyPolicy decides show/hide.
     */
    public static boolean notificationControls(Context c) {
        return prefs(c).getBoolean("notificationControls", false);
    }
    public static void setNotificationControls(Context c, boolean on) {
        prefs(c).edit().putBoolean("notificationControls", on).commit();
        log(c, "notificationControls=" + on);
    }
    public static boolean shuffle(Context c) { return prefs(c).getBoolean("shuffle", false); }
    /**
     * Shuffle without repeats (v0.3.30): shuffle draws come from a
     * persisted bag, so every picture shows once before any repeats
     * (boost picks leave the bag too). Default OFF — plain shuffle
     * is unchanged until asked for. Turning it on also turns Shuffle
     * on (it is a kind of shuffle); turning Shuffle off turns this
     * off. The bag itself is kept while off, so re-enabling resumes
     * the round, reconciled against the folder as it stands then.
     */
    public static boolean shuffleNoRepeat(Context c) {
        return prefs(c).getBoolean("shuffleNoRepeat", false);
    }
    public static synchronized void setShuffle(Context c, boolean on) {
        SharedPreferences.Editor ed = prefs(c).edit().putBoolean("shuffle", on);
        if (!on && shuffleNoRepeat(c)) {
            ed.putBoolean("shuffleNoRepeat", false);
            log(c, "shuffleNoRepeat=false (shuffle turned off)");
        }
        ed.commit();
        log(c, "shuffle=" + on);
    }
    public static synchronized void setShuffleNoRepeat(Context c, boolean on) {
        SharedPreferences.Editor ed = prefs(c).edit()
                .putBoolean("shuffleNoRepeat", on);
        if (on) {
            ed.putBoolean("shuffle", true);
            // Start (or resume) the round against the folder as it
            // stands: reconcile keeps an existing bag's remaining
            // pictures, drops vanished ones, slots new ones in.
            List<Entry> entries = loadEntries(c);
            List<String> all = entryKeys(entries);
            Entry cur = currentEntry(c);
            List<String> bag = ShuffleBag.reconcile(
                    ShuffleBag.decode(prefs(c).getString("shuffleBag", "")),
                    ShuffleBag.decode(prefs(c).getString("shuffleBagKnown", "")),
                    all, cur != null ? cur.prefix : null, new Random());
            ed.putString("shuffleBag", ShuffleBag.encode(bag))
              .putString("shuffleBagKnown", ShuffleBag.encode(all));
            log(c, "shuffleNoRepeat=true, bag " + bag.size()
                    + " of " + all.size() + " left");
        } else {
            log(c, "shuffleNoRepeat=false (bag kept for re-enable)");
        }
        ed.commit();
    }
    /** Bag status for UI/diagnostics: {remaining in bag, folder total}.
     *  Remaining counts only keys still in the folder. */
    public static int[] shuffleBagStatus(Context c) {
        List<Entry> entries = loadEntries(c);
        Set<String> valid = new HashSet<>(entryKeys(entries));
        int remaining = 0;
        for (String k : ShuffleBag.decode(prefs(c).getString("shuffleBag", ""))) {
            if (valid.contains(k)) remaining++;
        }
        return new int[]{remaining, entries.size()};
    }
    public static int dimPercent(Context c) { return prefs(c).getInt("dimPercent", 15); }
    public static int singleSource(Context c) { return prefs(c).getInt("singleSource", SOURCE_TOP); }
    /**
     * Portrait fit (v0.3.11): what a single portrait screen does with a
     * photo too wide to fill it. Default Center = the original
     * centre-crop fill, so existing installs see no change until the
     * user picks Top or Collage in the Single Screen card.
     */
    public static int portraitFit(Context c) {
        return PortraitLayout.clampFit(prefs(c).getInt("portraitFit", PortraitLayout.FIT_CENTER));
    }
    public static void setPortraitFit(Context c, int fit) {
        int f = PortraitLayout.clampFit(fit);
        prefs(c).edit().putInt("portraitFit", f).commit();
        log(c, "portraitFit=" + PortraitLayout.fitLabel(f));
    }
    public static int currentIndex(Context c) { return prefs(c).getInt("currentIndex", 0); }
    public static int phase(Context c) { return prefs(c).getInt("phase", 0); }
    public static long nextChange(Context c) { return prefs(c).getLong("nextChange", 0L); }
    public static int engineCount(Context c) { return prefs(c).getInt("engineCount", 0); }
    /** Last wallpaper draw decision (v0.3.12), for Diagnostics. */
    public static void recordLastDraw(Context c, String line) {
        prefs(c).edit().putString("lastDraw", line).apply();
    }
    public static String lastDraw(Context c) {
        return prefs(c).getString("lastDraw", "");
    }

    // ---------- public defaults migration (v0.3.6+) ----------
    /**
     * One-time defaults seeding. Priority names start empty for every
     * install (the user types their own in the CYCLE card); explicit
     * countdown title/target prefs are kept as-is, and absent ones fall
     * back to the generic defaults lazily. Runs once, guarded by a
     * flag; explicit user prefs are never overwritten.
     */
    public static synchronized void ensurePublicDefaults(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean("publicDefaultsMigrated", false)) return;
        SharedPreferences.Editor ed = p.edit().putBoolean("publicDefaultsMigrated", true);
        if (!p.contains("priorityNames")) ed.putString("priorityNames", "");
        ed.commit();
        log(c, "public defaults migration done");
    }

    /** User's priority-names text as stored (seeded by the migration). */
    public static String priorityNamesText(Context c) {
        ensurePublicDefaults(c);
        String s = prefs(c).getString("priorityNames", "");
        return s == null ? "" : s;
    }
    /** Parsed priority keywords used for auto-favorite matching. */
    public static java.util.List<String> priorityKeywords(Context c) {
        return FavoritesPolicy.parseKeywords(priorityNamesText(c));
    }
    /** Save edited priority names; pool counts + widget star repaint. */
    public static void setPriorityNames(Context c, String text) {
        ensurePublicDefaults(c);
        String clean = FavoritesPolicy.keywordsToText(
                FavoritesPolicy.parseKeywords(text));
        prefs(c).edit().putString("priorityNames", clean).commit();
        log(c, "priority names set: \"" + clean + "\"");
        // Class of the showing picture may have flipped with the names.
        rescheduleCurrent(c, "priority names changed");
    }

    // ---------- home-screen widget countdown ----------
    public static final int PHOTO_ACTIVE = 0, PHOTO_COUNTDOWN = 1;
    /**
     * Widget photo source. Default (pref absent, incl. installs migrating
     * from build 20261219-2006 which had no such pref) is the active
     * wallpaper; the countdown photo stays available as an option.
     */
    public static int widgetPhotoSource(Context c) {
        return prefs(c).getInt("widgetPhotoSource", PHOTO_ACTIVE);
    }
    public static String widgetPhotoSourceName(Context c) {
        return widgetPhotoSource(c) == PHOTO_COUNTDOWN ? "countdown-photo" : "active-wallpaper";
    }
    /**
     * URI of the background currently on screen, for the widget photo:
     * dual-screen (2+ engines) -> the pair's top image; single-screen ->
     * whatever that screen shows (single image, or pair image per the
     * top/bottom/alternate source picker + phase). Bundled sample pair
     * before a folder is picked.
     */
    public static String widgetActiveUri(Context c) {
        Entry e = currentEntry(c);
        if (e == null) return null;
        return uriForRole(c, e, engineCount(c) >= 2 ? "top" : "single");
    }
    public static String widgetTitle(Context c) {
        ensurePublicDefaults(c);
        return prefs(c).getString("widgetTitle", Countdown.DEFAULT_TITLE);
    }
    public static long widgetTarget(Context c) {
        ensurePublicDefaults(c);
        SharedPreferences p = prefs(c);
        if (!p.contains("widgetTargetMillis")) {
            // Fresh install / after reset: 7 days out, persisted so it
            // counts down instead of rolling forward on every read.
            long target = Countdown.defaultTargetMillis();
            p.edit().putLong("widgetTargetMillis", target).commit();
            return target;
        }
        return p.getLong("widgetTargetMillis", Countdown.defaultTargetMillis());
    }
    /** App-private copy of the user-picked widget photo (survives SAF grant loss). */
    public static File widgetPhotoFile(Context c) {
        return new File(c.getFilesDir(), "widget-photo.jpg");
    }

    // ---------- favorites boost (v0.3.4) ----------
    /**
     * Manual SILVER entry keys (pair prefix / single filename; the
     * pre-tier star set). Prefixes are
     * stable across rescans, so stars survive folder re-picks; a star
     * whose file leaves the folder simply stops matching until it
     * returns. Always a copy — the set from getStringSet must not be
     * mutated.
     */
    public static Set<String> favoriteKeys(Context c) {
        Set<String> raw = prefs(c).getStringSet("favoriteKeys", null);
        return raw == null ? new HashSet<String>() : new HashSet<>(raw);
    }
    /** Manual GOLD keys (v0.3.28). favoriteKeys above is the manual
     *  SILVER set — pre-tier stars migrate to silver untouched, since
     *  that pref already holds exactly them. Sets stay disjoint:
     *  setTier moves a key between them. Always a copy. */
    public static Set<String> goldKeys(Context c) {
        Set<String> raw = prefs(c).getStringSet("goldKeys", null);
        return raw == null ? new HashSet<String>() : new HashSet<>(raw);
    }
    /** Auto-favorite by priority name (user-editable list). Default ON. */
    public static boolean autoFavorites(Context c) {
        return prefs(c).getBoolean("autoFavorites", true);
    }
    public static void setAutoFavorites(Context c, boolean on) {
        prefs(c).edit().putBoolean("autoFavorites", on).commit();
        log(c, "autoFavorites=" + on);
        // Star colour + current picture's timer class both follow.
        rescheduleCurrent(c, "auto-favorites toggled");
    }
    /** Boost cadence: 0=off, else every Nth advance. Default every 3rd. */
    public static int boostEvery(Context c) {
        return FavoritesPolicy.clampBoostEvery(
                prefs(c).getInt("boostEvery", FavoritesPolicy.DEFAULT_BOOST_EVERY));
    }
    public static void setBoostEvery(Context c, int every) {
        int e = FavoritesPolicy.clampBoostEvery(every);
        prefs(c).edit().putInt("boostEvery", e).commit();
        log(c, "favorites boost=" + FavoritesPolicy.boostLabel(e));
    }
    /** Manual tier only (silver/gold/none), ignoring auto-gold. */
    public static int manualTier(Context c, Entry e) {
        if (e == null || e.prefix == null) return FavoritesPolicy.TIER_NONE;
        if (goldKeys(c).contains(e.prefix)) return FavoritesPolicy.TIER_GOLD;
        if (favoriteKeys(c).contains(e.prefix)) return FavoritesPolicy.TIER_SILVER;
        return FavoritesPolicy.TIER_NONE;
    }
    /** Any manual star, either tier. */
    public static boolean isStarred(Context c, Entry e) {
        return manualTier(c, e) != FavoritesPolicy.TIER_NONE;
    }
    /** Effective tier: manual wins, else priority-name auto-gold
     *  (suppressed by exclude / auto toggle off). */
    public static int tierOf(Context c, Entry e) {
        if (e == null) return FavoritesPolicy.TIER_NONE;
        int manual = manualTier(c, e);
        return FavoritesPolicy.tierOf(
                manual == FavoritesPolicy.TIER_SILVER,
                manual == FavoritesPolicy.TIER_GOLD,
                isAutoFavorite(c, e), isExcluded(c, e), autoFavorites(c));
    }
    public static boolean isAutoFavorite(Context c, Entry e) {
        return e != null && FavoritesPolicy.isAutoFavorite(e.matchText(), priorityKeywords(c));
    }
    /** Priority name this entry matched, or null (favorites list label). */
    public static String matchedKeyword(Context c, Entry e) {
        return e == null ? null
                : FavoritesPolicy.matchedKeyword(e.matchText(), priorityKeywords(c));
    }
    /** Per-picture auto-favorite excludes (v0.3.18), keyed by prefix
     *  like stars, so they survive rescans. Always a copy. */
    public static Set<String> excludedKeys(Context c) {
        Set<String> raw = prefs(c).getStringSet("excludedKeys", null);
        return raw == null ? new HashSet<String>() : new HashSet<>(raw);
    }
    public static boolean isExcluded(Context c, Entry e) {
        return e != null && e.prefix != null && excludedKeys(c).contains(e.prefix);
    }
    /** In a boost pool right now: effective tier silver or gold. */
    public static boolean isBoosted(Context c, Entry e) {
        return tierOf(c, e) != FavoritesPolicy.TIER_NONE;
    }

    /**
     * Set an entry's manual tier (favorites manager / star cycle).
     * Silver and gold sets stay disjoint. A manual tier clears any
     * exclude (explicit beats exclude). Setting NONE with
     * suppressAuto also excludes a priority-name match, so cycling
     * an auto-gold picture to none really leaves the pools; manager
     * "Remove star" passes suppressAuto=false, so the picture falls
     * back to auto-gold instead.
     */
    public static synchronized void setTier(Context c, Entry e, int tier,
                                            boolean suppressAuto, String source) {
        if (e == null || e.prefix == null) return;
        Set<String> silver = favoriteKeys(c);
        Set<String> gold = goldKeys(c);
        Set<String> excluded = excludedKeys(c);
        silver.remove(e.prefix);
        gold.remove(e.prefix);
        if (tier == FavoritesPolicy.TIER_SILVER) {
            silver.add(e.prefix);
            excluded.remove(e.prefix);
        } else if (tier == FavoritesPolicy.TIER_GOLD) {
            gold.add(e.prefix);
            excluded.remove(e.prefix);
        } else if (suppressAuto && isAutoFavorite(c, e)) {
            excluded.add(e.prefix);
        }
        prefs(c).edit().putStringSet("favoriteKeys", silver)
                .putStringSet("goldKeys", gold)
                .putStringSet("excludedKeys", excluded).commit();
        log(c, "favorite tier=" + FavoritesPolicy.tierLabel(tier)
                + (tier == FavoritesPolicy.TIER_NONE && suppressAuto
                        && isAutoFavorite(c, e) ? " (auto-gold excluded)" : "")
                + " (" + source + "): " + e.prefix);
        Entry cur = currentEntry(c);
        if (cur != null && e.prefix.equals(cur.prefix)) {
            rescheduleCurrent(c, "tier changed on current");
        } else {
            WidgetProvider.updateAll(c);
        }
    }

    /** Star/unstar a specific entry (legacy boolean form): on=silver. */
    public static synchronized void setStarred(Context c, Entry e, boolean on,
                                               String source) {
        setTier(c, e, on ? FavoritesPolicy.TIER_SILVER
                : FavoritesPolicy.TIER_NONE, false, source);
    }

    /** Exclude/restore an auto-favorite (favorites manager). Excluding
     *  keeps any star (star still wins); restore just drops the exclude. */
    public static synchronized void setExcluded(Context c, Entry e, boolean on,
                                                String source) {
        if (e == null || e.prefix == null) return;
        Set<String> excluded = excludedKeys(c);
        if (on) excluded.add(e.prefix); else excluded.remove(e.prefix);
        prefs(c).edit().putStringSet("excludedKeys", excluded).commit();
        log(c, "favorite " + (on ? "excluded from auto pool" : "exclude removed")
                + " (" + source + "): " + e.prefix);
        Entry cur = currentEntry(c);
        if (cur != null && e.prefix.equals(cur.prefix)) {
            rescheduleCurrent(c, "exclude changed on current");
        } else {
            WidgetProvider.updateAll(c);
        }
    }

    /** Drop star + exclude for a deleted entry (v0.3.21), so a future
     *  file reusing the name doesn't inherit them. */
    public static synchronized void clearStarExclude(Context c, String prefix) {
        if (prefix == null) return;
        Set<String> stars = favoriteKeys(c);
        Set<String> gold = goldKeys(c);
        Set<String> excluded = excludedKeys(c);
        boolean changed = stars.remove(prefix) | gold.remove(prefix)
                | excluded.remove(prefix);
        if (changed) {
            prefs(c).edit().putStringSet("favoriteKeys", stars)
                    .putStringSet("goldKeys", gold)
                    .putStringSet("excludedKeys", excluded).commit();
            log(c, "cleared star/exclude for deleted entry: " + prefix);
        }
    }

    public static final class FavCounts {
        public int total, starred, auto, boosted, excluded;
        /** Effective tier totals (gold includes auto-gold). */
        public int gold, silver, others;
        /** Manual-only totals, and auto-gold (gold with no manual tier). */
        public int manualGold, manualSilver, autoGold;
    }
    /** Counts over the current folder's entries (samples before a pick). */
    public static FavCounts favCounts(Context c) {
        List<Entry> entries = loadEntries(c);
        Set<String> silver = favoriteKeys(c);
        Set<String> gold = goldKeys(c);
        Set<String> excluded = excludedKeys(c);
        boolean autoOn = autoFavorites(c);
        java.util.List<String> keywords = priorityKeywords(c);
        FavCounts fc = new FavCounts();
        fc.total = entries.size();
        for (Entry e : entries) {
            boolean ms = e.prefix != null && silver.contains(e.prefix);
            boolean mg = e.prefix != null && gold.contains(e.prefix);
            boolean x = e.prefix != null && excluded.contains(e.prefix);
            boolean a = FavoritesPolicy.isAutoFavorite(e.matchText(), keywords);
            int tier = FavoritesPolicy.tierOf(ms, mg, a, x, autoOn);
            if (ms || mg) fc.starred++;
            if (ms) fc.manualSilver++;
            if (mg) fc.manualGold++;
            if (a) fc.auto++;
            if (tier == FavoritesPolicy.TIER_GOLD) {
                fc.gold++;
                if (!ms && !mg) fc.autoGold++;
            }
            if (tier == FavoritesPolicy.TIER_SILVER) fc.silver++;
            if (x && a && !ms && !mg) fc.excluded++;
            if (tier != FavoritesPolicy.TIER_NONE) fc.boosted++;
        }
        fc.others = FavoritesPolicy.othersCount(fc.total, fc.gold, fc.silver);
        return fc;
    }

    /**
     * Cycle the showing picture's tier (star tap in app/widget/shade):
     * none -> silver -> gold -> none. Cycling an auto-gold picture
     * to none excludes it, so none really means out of the pools;
     * the next tap brings it back as manual silver. Returns the new
     * effective tier, or null if nothing is showing. Reschedules by
     * the new tier's timer and repaints widgets + notification.
     */
    public static synchronized Integer cycleTierCurrent(Context c, String source) {
        Entry cur = currentEntry(c);
        if (cur == null || cur.prefix == null) {
            log(c, "tier cycle (" + source + ") but no current entry");
            return null;
        }
        int next = FavoritesPolicy.nextTier(tierOf(c, cur));
        setTier(c, cur, next, true, source);
        return next;
    }

    /** @deprecated pre-tier toggle; true when now in a tier. */
    public static synchronized Boolean toggleFavoriteCurrent(Context c, String source) {
        Integer tier = cycleTierCurrent(c, source);
        return tier == null ? null : tier != FavoritesPolicy.TIER_NONE;
    }

    public static Entry currentEntry(Context c) {
        List<Entry> entries = loadEntries(c);
        if (entries.isEmpty()) return null;
        int i = currentIndex(c);
        if (i < 0 || i >= entries.size()) i = 0;
        return entries.get(i);
    }

    /** Which image URI an engine role should draw for the current entry. role: top|bottom|single */
    public static String uriForRole(Context c, Entry e, String role) {
        if (e == null) return null;
        if (e.singleUri != null) return e.singleUri;
        if ("top".equals(role)) return e.topUri != null ? e.topUri : e.bottomUri;
        if ("bottom".equals(role)) return e.bottomUri != null ? e.bottomUri : e.topUri;
        // single-screen device showing a pair folder
        int src = singleSource(c);
        if (src == SOURCE_BOTTOM) return e.bottomUri != null ? e.bottomUri : e.topUri;
        if (src == SOURCE_ALTERNATE && phase(c) == 1)
            return e.bottomUri != null ? e.bottomUri : e.topUri;
        return e.topUri != null ? e.topUri : e.bottomUri;
    }

    public static synchronized void ensureSchedule(Context c) {
        if (nextChange(c) == 0L) {
            int mins = intervalForEntry(c, currentEntry(c));
            long next = System.currentTimeMillis() + mins * 60000L;
            prefs(c).edit().putLong("nextChange", next)
                    .putInt("scheduledIntervalMin", mins).commit();
            log(c, "schedule initialized, next change in " + mins + " min");
        }
    }

    /** Advance to the next pair/single. Returns new entry display name or null. */
    public static synchronized String advance(Context c, String reason) {
        List<Entry> entries = loadEntries(c);
        if (entries.isEmpty()) {
            log(c, "advance (" + reason + ") but no entries");
            return null;
        }
        int cur = currentIndex(c);
        if (cur < 0 || cur >= entries.size()) cur = 0;
        int phase = phase(c);
        boolean alternateStep = singleSource(c) == SOURCE_ALTERNATE
                && engineCount(c) <= 1
                && entries.get(cur).isPair()
                && phase == 0;
        int nextIdx = cur;
        int nextPhase = 0;
        // Favorites boost (v0.3.4): every Nth entry-changing advance
        // picks from the boosted pool (gold/silver tiers, weighted 3:1) instead
        // of the normal next. Alternate phase steps don't count toward
        // the cadence — they show the same pair's other half. In
        // shuffle mode non-boosted turns still draw from the full pool
        // (favorites can appear there too; the boost is extra turns).
        // In sequential mode a boosted pick is an insert: the sequence
        // position it interrupted is remembered and the next sequential
        // advance resumes there. Empty boosted pool = normal advance.
        boolean boostedPick = false;
        boolean boostTurnEmptyPool = false;
        // Shuffle bag (v0.3.30): non-null when this advance changes
        // the bag (draw, or a boost pick leaving it); persisted with
        // the advance commit below so bag and index move together.
        List<String> newBag = null;
        boolean bagRefilled = false;
        int advanceCounter = prefs(c).getInt("advanceCounter", 0);
        int seqResume = prefs(c).getInt("seqResumeIndex", -1);
        boolean clearResume = false;
        if (alternateStep) {
            nextPhase = 1; // same pair, show its bottom image this step
        } else if (entries.size() > 1) {
            advanceCounter++;
            int every = boostEvery(c);
            if (FavoritesPolicy.isBoostedAdvance(advanceCounter, every)) {
                List<String> keys = new ArrayList<>();
                List<String> matchKeys = new ArrayList<>();
                for (Entry e : entries) { keys.add(e.prefix); matchKeys.add(e.matchText()); }
                int[] goldPool = FavoritesPolicy.tierPool(
                        keys, matchKeys, favoriteKeys(c), goldKeys(c),
                        excludedKeys(c), autoFavorites(c), priorityKeywords(c),
                        FavoritesPolicy.TIER_GOLD);
                int[] silverPool = FavoritesPolicy.tierPool(
                        keys, matchKeys, favoriteKeys(c), goldKeys(c),
                        excludedKeys(c), autoFavorites(c), priorityKeywords(c),
                        FavoritesPolicy.TIER_SILVER);
                Random boostRandom = new Random();
                int pick = FavoritesPolicy.pickWeighted(goldPool, silverPool,
                        cur, boostRandom.nextInt(), boostRandom.nextInt());
                int[] pool = new int[goldPool.length + silverPool.length];
                if (pick >= 0 && pick != cur) {
                    nextIdx = pick;
                    boostedPick = true;
                    if (!shuffle(c)) {
                        // Resume the sequence after this insert.
                        seqResume = (cur + 1) % entries.size();
                    }
                } else {
                    // Empty pool (or only the current entry is boosted):
                    // fall through to the normal advance below.
                    boostTurnEmptyPool = pool.length == 0;
                }
            }
            if (boostedPick && shuffleNoRepeat(c)) {
                // A favorite shown by the boost has shown this round:
                // take it out of the bag so shuffle doesn't serve it
                // again before the bag refills.
                newBag = ShuffleBag.removeKey(
                        ShuffleBag.decode(prefs(c).getString("shuffleBag", "")),
                        entries.get(nextIdx).prefix);
            }
            if (!boostedPick) {
                if (shuffle(c) && shuffleNoRepeat(c)) {
                    // Draw from the bag: every picture once before any
                    // repeats. Manual Next and interval alike.
                    ShuffleBag.Draw d = ShuffleBag.draw(
                            ShuffleBag.decode(prefs(c).getString("shuffleBag", "")),
                            entryKeys(entries), entries.get(cur).prefix,
                            new Random());
                    int drawn = -1;
                    if (d.key != null) {
                        for (int i = 0; i < entries.size(); i++) {
                            if (d.key.equals(entries.get(i).prefix) && i != cur) {
                                drawn = i;
                                break;
                            }
                        }
                    }
                    if (drawn >= 0) {
                        nextIdx = drawn;
                        newBag = d.bag;
                        bagRefilled = d.refilled;
                    } else {
                        // Bag could not serve (shouldn't happen with
                        // >1 entries): plain shuffle fallback.
                        Random r = new Random();
                        do { nextIdx = r.nextInt(entries.size()); } while (nextIdx == cur);
                        log(c, "shuffle bag draw fell back to plain shuffle");
                    }
                } else if (shuffle(c)) {
                    Random r = new Random();
                    do { nextIdx = r.nextInt(entries.size()); } while (nextIdx == cur);
                } else if (seqResume >= 0 && seqResume < entries.size()) {
                    nextIdx = seqResume;
                    if (nextIdx == cur) nextIdx = (nextIdx + 1) % entries.size();
                    clearResume = true;
                } else {
                    nextIdx = (cur + 1) % entries.size();
                }
            }
        }
        long now = System.currentTimeMillis();
        // Separate timers (v0.3.20): the incoming picture's class sets
        // how long it stays.
        int stayMins = intervalForEntry(c, entries.get(nextIdx));
        long next = now + stayMins * 60000L;
        // commit(), not apply(): index+phase+schedule+last-advance must be
        // visible to every reader (service tick, widget, activity) at once,
        // so no caller can act on a stale nextChange and re-advance.
        SharedPreferences.Editor ed = prefs(c).edit()
                .putInt("currentIndex", nextIdx)
                .putInt("phase", nextPhase)
                .putLong("nextChange", next)
                .putInt("scheduledIntervalMin", stayMins)
                .putLong("lastAdvanceAt", now)
                .putString("lastAdvanceReason", reason);
        // Previous (v0.3.3): remember what was actually shown before this
        // advance (interval/manual/double-tap alike), so Previous walks
        // back through real history — essential under shuffle, where
        // index-1 was never on screen. Bounded at HISTORY_MAX.
        if (nextIdx != cur || nextPhase != phase) {
            ed.putString("historyStack", AdvancePolicy.pushHistory(
                    prefs(c).getString("historyStack", ""), cur, phase));
        }
        if ("interval".equals(reason)) ed.putLong("lastIntervalAdvanceAt", now);
        if (!alternateStep && entries.size() > 1) {
            ed.putInt("advanceCounter", advanceCounter);
            if (boostedPick && !shuffle(c)) {
                ed.putInt("seqResumeIndex", seqResume);
            } else if (clearResume) {
                ed.remove("seqResumeIndex");
            }
        }
        if (newBag != null) {
            ed.putString("shuffleBag", ShuffleBag.encode(newBag));
        }
        ed.commit();
        String name = entries.get(nextIdx).displayName();
        log(c, "advance (" + reason + ") -> [" + nextIdx + "/" + entries.size() + "] "
                + name + " phase=" + nextPhase + " next in " + stayMins + " min"
                + (isBoosted(c, entries.get(nextIdx))
                        ? " [" + FavoritesPolicy.tierLabel(
                                tierOf(c, entries.get(nextIdx))) + " favorite]" : "")
                + (boostedPick ? " [favorites boost " + FavoritesPolicy.boostLabel(boostEvery(c))
                        + ", advance #" + advanceCounter + "]" : "")
                + (boostTurnEmptyPool ? " [boost turn but boosted pool empty — star a "
                        + "picture or enable auto-favorite names]" : "")
                + (newBag != null ? " [shuffle bag: " + newBag.size()
                        + " of " + entries.size() + " left"
                        + (bagRefilled ? ", refilled" : "") + "]" : ""));
        // Keep any home-screen widget in sync no matter who advanced
        // (interval tick, double-tap, in-app button, widget Next).
        // Engines redraw via the service's prefs listener + redrawAll callers.
        WidgetProvider.updateAll(c);
        return name;
    }

    /**
     * Jump straight to an entry (favorites manager tap, v0.3.18):
     * pushes the outgoing picture onto Previous history, resets the
     * interval timer, drops any sequential-resume. Returns the entry
     * display name, or null for a bad index.
     */
    public static synchronized String showEntry(Context c, int index, String reason) {
        List<Entry> entries = loadEntries(c);
        if (index < 0 || index >= entries.size()) {
            log(c, "showEntry (" + reason + ") bad index " + index
                    + "/" + entries.size());
            return null;
        }
        int cur = currentIndex(c);
        if (cur < 0 || cur >= entries.size()) cur = 0;
        int phase = phase(c);
        long now = System.currentTimeMillis();
        int stayMins = intervalForEntry(c, entries.get(index));
        SharedPreferences.Editor ed = prefs(c).edit()
                .putInt("currentIndex", index)
                .putInt("phase", 0)
                .remove("seqResumeIndex")
                .putLong("nextChange", now + stayMins * 60000L)
                .putInt("scheduledIntervalMin", stayMins)
                .putLong("lastAdvanceAt", now)
                .putString("lastAdvanceReason", reason);
        if (index != cur || phase != 0) {
            ed.putString("historyStack", AdvancePolicy.pushHistory(
                    prefs(c).getString("historyStack", ""), cur, phase));
        }
        if (shuffleNoRepeat(c)) {
            // Shown by hand counts as shown this round (v0.3.30).
            ed.putString("shuffleBag", ShuffleBag.encode(ShuffleBag.removeKey(
                    ShuffleBag.decode(prefs(c).getString("shuffleBag", "")),
                    entries.get(index).prefix)));
        }
        ed.commit();
        String name = entries.get(index).displayName();
        log(c, "showEntry (" + reason + ") -> [" + index + "/" + entries.size()
                + "] " + name + " next in " + stayMins + " min");
        WidgetProvider.updateAll(c);
        return name;
    }

    /**
     * Step back to the previously shown pair/single (v0.3.3). Pops the
     * history back-stack advance() maintains, so under shuffle Previous
     * returns to what was actually on screen; with empty history it falls
     * back to the sequential mirror of advance() (index-1 wrap, alternate
     * phase 1 -> 0 same pair, phase 0 -> previous pair's phase 1).
     * Previous does not push onto history (repeated taps keep walking
     * back); the next advance pushes the then-current state again, so
     * Prev -> Next -> Prev returns here. Under shuffle that Next may pick
     * a new random entry rather than redoing — by design.
     * Resets the interval timer like a manual Next. Returns the new entry
     * display name or null.
     */
    public static synchronized String previous(Context c, String reason) {
        List<Entry> entries = loadEntries(c);
        if (entries.isEmpty()) {
            log(c, "previous (" + reason + ") but no entries");
            return null;
        }
        int cur = currentIndex(c);
        if (cur < 0 || cur >= entries.size()) cur = 0;
        int phase = phase(c);

        String history = prefs(c).getString("historyStack", "");
        int targetIdx = -1, targetPhase = 0;
        String remaining = history == null ? "" : history;
        while (true) {
            int[] top = AdvancePolicy.historyTop(remaining);
            if (top == null) break;
            remaining = AdvancePolicy.historyAfterPop(remaining);
            if (top[0] >= entries.size()) continue;      // stale index
            if (top[0] == cur && top[1] == phase) continue; // already here
            targetIdx = top[0];
            targetPhase = top[1];
            break;
        }
        boolean fromHistory = targetIdx >= 0;
        if (!fromHistory) {
            boolean alternate = singleSource(c) == SOURCE_ALTERNATE
                    && engineCount(c) <= 1;
            int prevIdx = (cur - 1 + entries.size()) % entries.size();
            int[] t = AdvancePolicy.previousTarget(cur, phase, entries.size(),
                    alternate, entries.get(cur).isPair(),
                    entries.get(prevIdx).isPair());
            targetIdx = t[0];
            targetPhase = t[1];
            remaining = "";
        }

        long now = System.currentTimeMillis();
        int stayMins = intervalForEntry(c, entries.get(targetIdx));
        long next = now + stayMins * 60000L;
        prefs(c).edit()
                .putInt("currentIndex", targetIdx)
                .putInt("phase", targetPhase)
                .putString("historyStack", remaining)
                // Stepping back is a user override: drop any pending
                // sequential-resume from a boosted insert so the next
                // advance is predictable from what's now showing. The
                // boost cadence counter is not rewound.
                .remove("seqResumeIndex")
                .putLong("nextChange", next)
                .putInt("scheduledIntervalMin", stayMins)
                .putLong("lastAdvanceAt", now)
                .putString("lastAdvanceReason", reason)
                .commit();
        String name = entries.get(targetIdx).displayName();
        log(c, "previous (" + reason + ") -> [" + targetIdx + "/" + entries.size()
                + "] " + name + " phase=" + targetPhase
                + (fromHistory ? " (history)" : " (sequential fallback)")
                + " next in " + stayMins + " min");
        WidgetProvider.updateAll(c);
        return name;
    }

    /**
     * If the scheduled time has passed, advance once. Returns true if
     * advanced. Re-reads nextChange inside the lock (advance() is
     * synchronized on the same monitor, and commit() makes the new
     * schedule visible immediately), and the AdvancePolicy guard makes a
     * second interval advance inside the interval impossible even with a
     * stale schedule — the v0.3.2 rapid-advance fix.
     */
    public static synchronized boolean advanceIfDue(Context c) {
        long now = System.currentTimeMillis();
        long next = nextChange(c);
        if (!AdvancePolicy.isDue(now, next)) return false;
        // Guard uses the interval that governed the showing picture
        // (stored with the schedule), so a 60-min favorite is not cut
        // short by a 15-min everything-else timer or vice versa.
        int scheduled = scheduledIntervalMin(c);
        if (!AdvancePolicy.intervalAdvanceAllowed(now, lastIntervalAdvanceAt(c), scheduled)) {
            long reschedule = lastIntervalAdvanceAt(c) + scheduled * 60000L;
            prefs(c).edit().putLong("nextChange", reschedule).commit();
            log(c, "interval advance blocked by guard (last interval advance "
                    + ((now - lastIntervalAdvanceAt(c)) / 1000) + "s ago, scheduled interval "
                    + scheduled + " min); rescheduled");
            return false;
        }
        advance(c, "interval");
        return true;
    }

    public static void recordEngine(Context c, String record) {
        SharedPreferences p = prefs(c);
        String prev = p.getString("enginesSeen", "");
        String merged = (prev == null || prev.isEmpty()) ? record : prev + "\n" + record;
        String[] lines = merged.split("\n");
        if (lines.length > 12) {
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - 12; i < lines.length; i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(lines[i]);
            }
            merged = sb.toString();
        }
        p.edit().putString("enginesSeen", merged).apply();
    }
}
