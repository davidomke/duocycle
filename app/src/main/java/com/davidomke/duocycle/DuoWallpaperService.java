package com.davidomke.duocycle;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.MotionEvent;
import android.view.SurfaceHolder;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Live wallpaper with one engine per display. Android creates a separate
 * Engine for each physical display the wallpaper is shown on; each engine
 * works out top/bottom/single from its surface aspect and draws that half
 * of the current pair. Shared prefs keep both engines on the same pair.
 */
public class DuoWallpaperService extends WallpaperService {
    private static final List<DuoEngine> ENGINES = new ArrayList<>();
    private Handler handler;
    private SharedPreferences.OnSharedPreferenceChangeListener prefListener;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Context ctx = DuoWallpaperService.this;
            if (Store.advanceIfDue(ctx)) redrawAll("interval");
            scheduleTick();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        Store.log(this, "service onCreate build=" + BuildInfo.STAMP
                + " supportsMultipleDisplays=true (declared in wallpaper.xml)");
        Store.ensureSchedule(this);
        prefListener = new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
                if ("currentIndex".equals(key) || "phase".equals(key)
                        || "dimPercent".equals(key) || "entries".equals(key)
                        || "singleSource".equals(key) || "portraitFit".equals(key)) {
                    redrawAll("prefs:" + key);
                }
                if ("nextChange".equals(key) || "intervalMin".equals(key)
                        || "favoriteIntervalMin".equals(key)
                        || "silverIntervalMin".equals(key)) scheduleTick();
            }
        };
        Store.prefs(this).registerOnSharedPreferenceChangeListener(prefListener);
        scheduleTick();
        // v0.3.26: (re)post shade controls after engine/service restart
        // (install-over included) if the toggle is on.
        NotificationControls.refresh(this);
    }

    @Override public void onDestroy() {
        Store.log(this, "service onDestroy");
        // Wallpaper switched away / service ending: no stale controls.
        // A plain restart reposts from onCreate above.
        NotificationControls.cancel(this);
        if (handler != null) handler.removeCallbacks(tick);
        if (prefListener != null)
            Store.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener);
        super.onDestroy();
    }

    private void scheduleTick() {
        if (handler == null) return;
        handler.removeCallbacks(tick);
        long delay = Store.nextChange(this) - System.currentTimeMillis();
        if (delay < 1000) delay = 1000;
        if (delay > 60000) delay = 60000; // re-check at least once a minute
        handler.postDelayed(tick, delay);
    }

    @Override public Engine onCreateEngine() {
        return new DuoEngine();
    }

    public static void redrawAll(String reason) {
        List<DuoEngine> copy;
        synchronized (ENGINES) { copy = new ArrayList<>(ENGINES); }
        for (DuoEngine e : copy) e.requestDraw(reason);
    }

    /** Live (non-preview) engines only: the picker's preview engine must
     *  never inflate the count diagnostics/widget logic rely on. */
    public static int liveEngineCount() {
        synchronized (ENGINES) {
            int n = 0;
            for (DuoEngine e : ENGINES) if (!e.preview) n++;
            return n;
        }
    }

    /** One line per live engine, for Diagnostics: proves whether the
     *  framework actually created an engine per display. */
    public static List<String> liveEngineDescriptions() {
        List<String> out = new ArrayList<>();
        synchronized (ENGINES) {
            for (DuoEngine e : ENGINES) {
                if (e.preview) continue;
                out.add("displayId=" + e.displayId + " surface=" + e.width + "x" + e.height
                        + " desired=" + e.desiredW + "x" + e.desiredH
                        + " offset=" + e.xOffset + "," + e.yOffset
                        + " role=" + e.role + (e.visible ? " visible" : ""));
            }
        }
        return out;
    }

    /**
     * One rendered wallpaper state: the main photo plus, for Portrait
     * fit Collage on a single portrait screen, a partner photo for the
     * bottom panel. effectiveFit is what actually draws (Collage with
     * no partner found degrades to Top; portrait-enough photos and all
     * dual-screen surfaces stay Center fill).
     */
    static final class Frame {
        Bitmap main;
        Bitmap partner;
        // Source rects (bitmap coords) when baked-in letterbox bars are
        // trimmed (v0.3.12); null = whole bitmap.
        android.graphics.Rect mainSrc;
        android.graphics.Rect partnerSrc;
        int effectiveFit = PortraitLayout.FIT_CENTER;
        boolean smartZoom;   // v0.3.19: near-full photo zoom-cropped to fill
        int[] backdropStops; // v0.3.24: adaptive backdrop from border colour
        String info = "";   // one-line draw decision, for log+Diagnostics
        void recycle() {
            if (main != null && !main.isRecycled()) main.recycle();
            if (partner != null && !partner.isRecycled()) partner.recycle();
            main = null; partner = null;
        }
    }

    // Bounds cache for collage partner search: uri -> {w,h} (or empty
    // array for unreadable). Bounded; a folder rescan just refills it.
    private static final java.util.Map<String, int[]> BOUNDS_CACHE =
            new java.util.LinkedHashMap<String, int[]>(128, 0.75f, true) {
                @Override protected boolean removeEldestEntry(
                        java.util.Map.Entry<String, int[]> e) {
                    return size() > 512;
                }
            };

    private static int[] cachedBounds(Context ctx, String uri) {
        if (uri == null) return null;
        synchronized (BOUNDS_CACHE) {
            int[] hit = BOUNDS_CACHE.get(uri);
            if (hit != null) return hit.length == 2 ? hit : null;
        }
        int[] b = Img.bounds(ctx, uri);
        synchronized (BOUNDS_CACHE) {
            BOUNDS_CACHE.put(uri, b != null ? b : new int[0]);
        }
        return b;
    }

    // Collage partner choice cache: entriesHash|prefix -> {uri, info}
    // (uri may be null = no partner). Ranking the whole folder is
    // cheap, but bounds-checking candidates opens files; cache the
    // verdict per picture so repeat draws never redo it (v0.3.16).
    private static final java.util.Map<String, String[]> PARTNER_CACHE =
            new java.util.LinkedHashMap<String, String[]>(64, 0.75f, true) {
                @Override protected boolean removeEldestEntry(
                        java.util.Map.Entry<String, String[]> e) {
                    return size() > 256;
                }
            };

    // Baked-letterbox cache: uri -> {topPermille,bottomPermille} or
    // empty array for "checked, none". Bounded like BOUNDS_CACHE.
    private static final java.util.Map<String, int[]> LETTERBOX_CACHE =
            new java.util.LinkedHashMap<String, int[]>(128, 0.75f, true) {
                @Override protected boolean removeEldestEntry(
                        java.util.Map.Entry<String, int[]> e) {
                    return size() > 512;
                }
            };

    /** Detect baked-in blurred/solid bars on a tiny decode of uri.
     *  v0.3.13: fully guarded — this runs inside the wallpaper engine,
     *  where any throw (HARDWARE-config bitmap getPixels, OOM Error,
     *  decoder quirks on odd formats) used to kill the whole process.
     *  Failure caches a negative so a bad file is never retried. */
    private static int[] cachedLetterbox(Context ctx, String uri) {
        if (uri == null) return null;
        synchronized (LETTERBOX_CACHE) {
            int[] hit = LETTERBOX_CACHE.get(uri);
            if (hit != null) return hit.length == 2 ? hit : null;
        }
        int[] band = null;
        Bitmap small = null;
        try {
            small = Img.decodeCapped(ctx, uri, 128, 256);
            if (small != null && !small.isRecycled()) {
                int w = small.getWidth(), h = small.getHeight();
                if (w >= 16 && h >= 32 && (long) w * h <= 128L * 256L
                        && small.getConfig() != Bitmap.Config.HARDWARE) {
                    int[] px = new int[w * h];
                    small.getPixels(px, 0, w, 0, 0, w, h);
                    // v0.3.23: colour in — a bar needs positive
                    // baked-padding evidence (solid fill, or mean
                    // colour tracking the band), not just low
                    // detail, so dark scene background around a
                    // bright subject is never trimmed.
                    band = Letterbox.detectBandRgb(px, w, h);
                }
            }
        } catch (Throwable t) {
            band = null;
            try { Store.log(ctx, "letterbox detect failed uri=" + uri + ": " + t); }
            catch (Throwable ignored) { }
        } finally {
            if (small != null && !small.isRecycled()) {
                try { small.recycle(); } catch (Throwable ignored) { }
            }
        }
        synchronized (LETTERBOX_CACHE) {
            LETTERBOX_CACHE.put(uri, band != null ? band : new int[0]);
        }
        return band;
    }

    // Colour-profile cache for collage harmony fallback (v0.3.17):
    // uri -> {hue, saturation*1000, brightness*1000} or empty array
    // for "checked, unreadable". Bounded like the other caches.
    private static final java.util.Map<String, int[]> COLOR_CACHE =
            new java.util.LinkedHashMap<String, int[]>(128, 0.75f, true) {
                @Override protected boolean removeEldestEntry(
                        java.util.Map.Entry<String, int[]> e) {
                    return size() > 512;
                }
            };

    /** Colour profile from a tiny (<=48px) decode; fully guarded like
     *  cachedLetterbox — failure caches a negative, never throws. */
    private static ColorHarmony.Profile cachedColorProfile(Context ctx,
                                                           String uri) {
        if (uri == null) return null;
        synchronized (COLOR_CACHE) {
            int[] hit = COLOR_CACHE.get(uri);
            if (hit != null) {
                return hit.length == 3
                        ? new ColorHarmony.Profile(hit[0], hit[1] / 1000f,
                                hit[2] / 1000f)
                        : null;
            }
        }
        ColorHarmony.Profile profile = null;
        Bitmap small = null;
        try {
            small = Img.decodeCapped(ctx, uri, 48, 48);
            if (small != null && !small.isRecycled()) {
                int w = small.getWidth(), h = small.getHeight();
                if (w >= 4 && h >= 4 && (long) w * h <= 48L * 48L
                        && small.getConfig() != Bitmap.Config.HARDWARE) {
                    int[] px = new int[w * h];
                    small.getPixels(px, 0, w, 0, 0, w, h);
                    profile = ColorHarmony.summarize(px);
                }
            }
        } catch (Throwable t) {
            profile = null;
            try { Store.log(ctx, "colour profile failed uri=" + uri + ": " + t); }
            catch (Throwable ignored) { }
        } finally {
            if (small != null && !small.isRecycled()) {
                try { small.recycle(); } catch (Throwable ignored) { }
            }
        }
        synchronized (COLOR_CACHE) {
            COLOR_CACHE.put(uri, profile != null
                    ? new int[]{profile.hue,
                            Math.round(profile.saturation * 1000),
                            Math.round(profile.brightness * 1000)}
                    : new int[0]);
        }
        return profile;
    }

    final class DuoEngine extends Engine {
        boolean preview;
        int width, height;
        // v0.3.27: launcher scrolling surface may be wider than the
        // display; desired* is the visible window size and x/yOffset
        // (0..1) say where that window sits in the surface.
        int desiredW, desiredH;
        float xOffset, yOffset;
        String role = "single";
        int displayId = -1;
        boolean visible;
        Frame curFrame;
        String curKey = "";
        Frame prevFrame;
        long fadeStart = 0;
        // Strict double-tap tracking (v0.3.2): current press + first tap.
        long downEventMs = 0;
        float downX = 0, downY = 0;
        boolean pressValid = false;
        long firstTapUpMs = 0;
        float firstTapXDp = 0, firstTapYDp = 0;
        boolean touchLogged = false;

        private final Runnable fadeFrame = new Runnable() {
            @Override public void run() { draw(); }
        };

        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            preview = isPreview();
            setTouchEventsEnabled(true);
            displayId = resolveDisplayId();
            synchronized (ENGINES) { ENGINES.add(this); }
            updateEngineCount();
            Store.log(DuoWallpaperService.this,
                    "engine created preview=" + preview + " displayId=" + displayId
                            + " liveEngines=" + liveEngineCount());
        }

        @Override public void onDestroy() {
            synchronized (ENGINES) { ENGINES.remove(this); }
            updateEngineCount();
            Store.log(DuoWallpaperService.this,
                    "engine destroyed preview=" + preview + " displayId=" + displayId
                            + " role=" + role + " liveEngines=" + liveEngineCount());
            if (curFrame != null) curFrame.recycle();
            if (prevFrame != null) prevFrame.recycle();
            super.onDestroy();
        }

        private void updateEngineCount() {
            Store.prefs(DuoWallpaperService.this).edit()
                    .putInt("engineCount", liveEngineCount()).apply();
        }

        private int resolveDisplayId() {
            // Engine.getDisplayContext() exists on API 30+; use reflection so
            // minSdk 29 devices simply report -1 instead of crashing.
            try {
                Method m = Engine.class.getMethod("getDisplayContext");
                Object ctx = m.invoke(this);
                if (ctx instanceof Context) {
                    Method gd = Context.class.getMethod("getDisplayId");
                    Object id = gd.invoke(ctx);
                    if (id instanceof Integer) return (Integer) id;
                }
            } catch (Exception ignored) { }
            return -1;
        }

        @Override public void onSurfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            super.onSurfaceChanged(holder, format, w, h);
            width = w; height = h;
            try {
                desiredW = getDesiredMinimumWidth();
                desiredH = getDesiredMinimumHeight();
            } catch (Throwable ignored) { desiredW = 0; desiredH = 0; }
            role = roleFor(WallpaperLayout.visibleSize(w, desiredW),
                    WallpaperLayout.visibleSize(h, desiredH));
            String rec = "engine displayId=" + displayId + " surface=" + w + "x" + h
                    + " desired=" + desiredW + "x" + desiredH
                    + " offset=" + xOffset + "," + yOffset
                    + " role=" + role + " liveEngines=" + liveEngineCount()
                    + (preview ? " (preview)" : "");
            Store.log(DuoWallpaperService.this, rec);
            if (!preview) Store.recordEngine(DuoWallpaperService.this, rec);
            curKey = ""; // force redecode at new size
            draw();
        }

        @Override public void onOffsetsChanged(float xOffset, float yOffset,
                float xOffsetStep, float yOffsetStep,
                int xPixelOffset, int yPixelOffset) {
            // Scrolling launcher moved the visible window: recentre
            // the composition on it (v0.3.27). Cheap redraw, no
            // redecode — curKey does not include the offset.
            if (xOffset != this.xOffset || yOffset != this.yOffset) {
                this.xOffset = xOffset;
                this.yOffset = yOffset;
                draw("offset");
            }
        }

        @Override public void onDesiredSizeChanged(int desiredWidth,
                int desiredHeight) {
            desiredW = desiredWidth;
            desiredH = desiredHeight;
            role = roleFor(WallpaperLayout.visibleSize(width, desiredW),
                    WallpaperLayout.visibleSize(height, desiredH));
            curKey = ""; // role may have changed: redecode
            draw("desired-size");
        }

        private String roleFor(int w, int h) {
            if (w <= 0 || h <= 0) return "single";
            float aspect = (float) w / h;
            if (aspect >= 1.55f) return "top";     // Duo top 1920x1080 = 1.78
            if (aspect >= 1.10f) return "bottom";  // Duo bottom 1280x960 = 1.33
            return "single";                        // portrait phone etc.
        }

        @Override public void onVisibilityChanged(boolean visible) {
            this.visible = visible;
            if (visible) {
                if (Store.advanceIfDue(DuoWallpaperService.this)) {
                    redrawAll("interval-on-visible");
                } else {
                    draw();
                }
            }
        }

        @Override public void onTouchEvent(MotionEvent event) {
            super.onTouchEvent(event);
            if (!touchLogged) {
                touchLogged = true;
                Store.log(DuoWallpaperService.this,
                        "touch events ARE delivered to wallpaper (role=" + role
                                + " preview=" + preview + ")");
            }
            // Preview engines never advance; toggle off = touches ignored.
            if (preview) return;
            Context ctx = DuoWallpaperService.this;
            if (!Store.doubleTapEnabled(ctx)) return;

            float density = getResources().getDisplayMetrics().density;
            if (density <= 0) density = 1f;
            int action = event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    pressValid = event.getPointerCount() == 1;
                    downEventMs = event.getEventTime();
                    downX = event.getX();
                    downY = event.getY();
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    pressValid = false; // multi-touch is never a tap
                    firstTapUpMs = 0;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (pressValid && moveDp(event, density) >= AdvancePolicy.TAP_MAX_MOVE_DP) {
                        pressValid = false; // swipe/scroll, not a tap
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    pressValid = false;
                    firstTapUpMs = 0;
                    break;
                case MotionEvent.ACTION_UP: {
                    long upMs = event.getEventTime();
                    if (!pressValid || event.getPointerCount() != 1) {
                        // Includes stray ACTION_UPs with no matching DOWN —
                        // exactly what launchers deliver for icon taps.
                        Store.logRejectedTap(ctx, "no clean press (role=" + role + ")");
                        pressValid = false;
                        break;
                    }
                    pressValid = false;
                    float move = moveDp(event, density);
                    if (!AdvancePolicy.isCleanTap(downEventMs, upMs, move)) {
                        Store.logRejectedTap(ctx, "not a clean tap dur="
                                + (upMs - downEventMs) + "ms move="
                                + Math.round(move) + "dp (role=" + role + ")");
                        firstTapUpMs = 0;
                        break;
                    }
                    float xDp = event.getX() / density;
                    float yDp = event.getY() / density;
                    long wallUpMs = System.currentTimeMillis();
                    if (AdvancePolicy.completesDoubleTap(firstTapUpMs, firstTapXDp, firstTapYDp,
                            wallUpMs, xDp, yDp)) {
                        firstTapUpMs = 0;
                        if (!Store.claimDoubleTapAdvance()) {
                            Store.logRejectedTap(ctx, "double-tap cooldown (role=" + role + ")");
                            break;
                        }
                        Store.log(ctx, "double-tap advance (role=" + role + ")");
                        Store.advance(ctx, "double-tap");
                        redrawAll("double-tap");
                    } else {
                        firstTapUpMs = wallUpMs;
                        firstTapXDp = xDp;
                        firstTapYDp = yDp;
                    }
                    break;
                }
                default:
                    break;
            }
        }

        private float moveDp(MotionEvent event, float density) {
            float dx = (event.getX() - downX) / density;
            float dy = (event.getY() - downY) / density;
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        void requestDraw(final String reason) {
            if (handler == null) return;
            handler.post(new Runnable() {
                @Override public void run() { draw(reason); }
            });
        }

        void draw() { draw("draw"); }

        void draw(String reason) {
            if (width <= 0 || height <= 0) return;
            Context ctx = DuoWallpaperService.this;
            Store.Entry entry = Store.currentEntry(ctx);
            String uri = Store.uriForRole(ctx, entry, role);
            int fit = Store.portraitFit(ctx);
            String key = (entry == null ? "none" : entry.prefix) + "|" + role + "|"
                    + Store.phase(ctx) + "|" + uri + "|" + width + "x" + height
                    + "|fit" + fit;
            if (!key.equals(curKey)) {
                Frame next = null;
                try {
                    next = buildFrame(ctx, entry, uri, fit);
                } catch (Throwable t) {
                    // v0.3.13: a decode/detect failure must degrade to the
                    // fallback gradient, never crash the wallpaper process.
                    try { Store.log(ctx, "buildFrame failed role=" + role
                            + " uri=" + uri + ": " + t); } catch (Throwable ignored) { }
                    next = null;
                }
                if (next != null) {
                    if (prevFrame != null) prevFrame.recycle();
                    prevFrame = curFrame;
                    curFrame = next;
                    fadeStart = System.currentTimeMillis();
                } else {
                    Store.log(ctx, "draw role=" + role + " decode failed, fallback gradient uri=" + uri);
                    if (prevFrame != null) { prevFrame.recycle(); prevFrame = null; }
                    if (curFrame != null) { curFrame.recycle(); curFrame = null; }
                }
                curKey = key;
            }
            boolean fading = prevFrame != null && curFrame != null
                    && System.currentTimeMillis() - fadeStart < 600;
            if (!fading) {
                String line = "draw[" + reason + "] role=" + role
                        + " surface=" + width + "x" + height
                        + " desired=" + desiredW + "x" + desiredH
                        + " offset=" + xOffset + "," + yOffset
                        + " entry=" + (entry == null ? "none" : entry.prefix)
                        + " fit=" + PortraitLayout.fitLabel(fit)
                        + " " + (curFrame != null ? curFrame.info
                                : "effective=fallback-gradient");
                try {
                    Store.log(ctx, line);
                    if (!preview) Store.recordLastDraw(ctx, line);
                } catch (Throwable ignored) { }
            }
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas == null) return;
                int dim = Store.dimPercent(ctx);
                long elapsed = System.currentTimeMillis() - fadeStart;
                if (prevFrame != null && curFrame != null && elapsed < 600) {
                    int alpha = (int) (255 * elapsed / 600);
                    drawFrame(canvas, prevFrame, 255, dim);
                    drawFrame(canvas, curFrame, alpha, dim);
                    if (handler != null) handler.postDelayed(fadeFrame, 33);
                } else {
                    if (prevFrame != null) { prevFrame.recycle(); prevFrame = null; }
                    if (curFrame != null) {
                        drawFrame(canvas, curFrame, 255, dim);
                    } else {
                        Img.drawFallback(canvas, canvas.getWidth(), canvas.getHeight(), role);
                    }
                }
            } catch (Throwable e) {
                try { Store.log(ctx, "draw error role=" + role + ": " + e); }
                catch (Throwable ignored) { }
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas); } catch (Exception ignored) { }
                }
            }
        }

        /**
         * Decode the frame for the current entry. Portrait fit applies
         * only to the single portrait engine. Two wide-photo shapes:
         * (a) the file itself is wide/square — leavesVerticalSpace;
         * (b) the file is a portrait canvas with the wide picture and
         * blurred bars BAKED IN (v0.3.12) — aspect says "fills the
         * screen", so without letterbox detection Top/Collage never
         * engaged and the band+blur showed in every mode. For (b) we
         * crop to the sharp band and then treat it as the wide photo.
         * Everything else is the original centre-crop fill.
         */
        private Frame buildFrame(Context ctx, Store.Entry entry, String uri, int fit) {
            Frame f = new Frame();
            // Layout against the VISIBLE window, not a possibly
            // wider scrolling surface (v0.3.27).
            int width = WallpaperLayout.visibleSize(this.width, desiredW);
            int height = WallpaperLayout.visibleSize(this.height, desiredH);
            boolean applies = "single".equals(role)
                    && fit != PortraitLayout.FIT_CENTER && height > width;
            int[] bounds = cachedBounds(ctx, uri);
            String imgDesc = bounds != null
                    ? "image=" + bounds[0] + "x" + bounds[1]
                      + " aspect=" + String.format(java.util.Locale.US, "%.2f",
                            (float) bounds[0] / bounds[1])
                    : "image=unknown";
            boolean wide = bounds != null && PortraitLayout.leavesVerticalSpace(
                    bounds[0], bounds[1], width, height);
            int[] band = null;
            if (applies && !wide && bounds != null) band = cachedLetterbox(ctx, uri);
            if (!applies || (!wide && band == null)) {
                f.main = Img.decode(ctx, uri, width, height);
                if (f.main == null) { f.info = imgDesc + " effective=decode-failed"; return null; }
                f.effectiveFit = PortraitLayout.FIT_CENTER;
                f.info = imgDesc + " effective=Center("
                        + (!applies ? (fit == PortraitLayout.FIT_CENTER
                                ? "mode Center" : "not single-portrait")
                            : "portrait fills screen, no baked bars")
                        + ")";
                return f;
            }
            // Smart zoom (v0.3.19): a photo (or trimmed baked band)
            // that nearly fills the portrait screen — contain spare
            // <=18% — zoom-crops to fill it instead of showing small
            // bars / engaging Top/Collage for a sliver of gradient.
            int effW = bounds[0];
            int effH = band != null
                    ? Math.max(1, bounds[1] * (band[1] - band[0]) / 1000)
                    : bounds[1];
            float spare = PortraitLayout.containSpareFraction(
                    effW, effH, width, height);
            // Near-matching portrait (v0.3.25): spare 18-28% fills
            // outright too — Top was pushing aspect-matching art up
            // with gradient below. Trimmed band aspect decides here,
            // so a wide baked band still contains.
            if (!PortraitLayout.smartZoom(effW, effH, width, height)
                    && PortraitLayout.fillPortrait(effW, effH, width, height)) {
                f.main = Img.decode(ctx, uri, width, height);
                if (f.main == null) { f.info = imgDesc + " effective=decode-failed"; return null; }
                if (band != null) f.mainSrc = srcRect(f.main, band);
                f.effectiveFit = PortraitLayout.FIT_CENTER;
                f.info = imgDesc
                        + (band != null ? " bakedBars=trimmed band=" + band[0] / 10
                                + "-" + band[1] / 10 + "%" : "")
                        + " effective=fillPortrait spare="
                        + Math.round(spare * 100) + "%";
                return f;
            }
            if (PortraitLayout.smartZoom(effW, effH, width, height)) {
                f.main = Img.decode(ctx, uri, width, height);
                if (f.main == null) { f.info = imgDesc + " effective=decode-failed"; return null; }
                if (band != null) f.mainSrc = srcRect(f.main, band);
                f.effectiveFit = PortraitLayout.FIT_CENTER;
                f.smartZoom = true;
                f.info = imgDesc
                        + (band != null ? " bakedBars=trimmed band=" + band[0] / 10
                                + "-" + band[1] / 10 + "%" : "")
                        + " effective=smartZoom spare="
                        + Math.round(spare * 100) + "%";
                return f;
            }
            int panelH = Math.max(1, height / 2);
            f.main = Img.decode(ctx, uri, width, panelH);
            if (f.main == null) { f.info = imgDesc + " effective=decode-failed"; return null; }
            String bandDesc = "";
            if (band != null) {
                f.mainSrc = srcRect(f.main, band);
                bandDesc = " bakedBars=trimmed band=" + band[0] / 10 + "-"
                        + band[1] / 10 + "%";
                // Band bitmap may be short; decode is by width already,
                // crop rect carries the geometry.
            }
            if (fit == PortraitLayout.FIT_COLLAGE) {
                String[] partnerInfo = new String[1];
                String partnerUri = findPartnerUri(ctx, entry, partnerInfo);
                if (partnerUri != null) {
                    f.partner = Img.decode(ctx, partnerUri, width, panelH);
                    if (f.partner != null) {
                        int[] pb = cachedLetterbox(ctx, partnerUri);
                        if (pb != null) f.partnerSrc = srcRect(f.partner, pb);
                    }
                }
                if (f.partner != null) {
                    f.effectiveFit = PortraitLayout.FIT_COLLAGE;
                    String bd = applyBackdrop(f, true);
                    f.info = imgDesc + bandDesc + " effective=Collage partner="
                            + partnerInfo[0] + bd;
                    return f;
                }
                f.effectiveFit = PortraitLayout.FIT_TOP;
                String bd = applyBackdrop(f, false);
                f.info = imgDesc + bandDesc
                        + " effective=Top(collage fallback: " + partnerInfo[0] + ")"
                        + bd;
                return f;
            }
            f.effectiveFit = PortraitLayout.FIT_TOP;
            f.info = imgDesc + bandDesc + " effective=Top"
                    + applyBackdrop(f, false);
            return f;
        }

        /** Adaptive backdrop (v0.3.24): spare screen continues the
         *  picture's own border colour instead of the fixed gradient
         *  seaming against e.g. a white product shot. Collage blends
         *  both panels' borders. Returns the Diagnostics suffix. */
        private String applyBackdrop(Frame f, boolean withPartner) {
            try {
                int edge = Img.sampleEdge(f.main, f.mainSrc);
                if (withPartner && f.partner != null) {
                    edge = Backdrop.average(edge,
                            Img.sampleEdge(f.partner, f.partnerSrc));
                }
                if (edge < 0) return " backdrop=identity";
                f.backdropStops = Backdrop.stops(edge);
                return " backdrop=" + Backdrop.hex(edge);
            } catch (Throwable t) {
                return " backdrop=identity";
            }
        }

        private android.graphics.Rect srcRect(Bitmap bmp, int[] band) {
            if (bmp == null || band == null || band.length != 2) return null;
            int h = bmp.getHeight(), w = bmp.getWidth();
            if (w <= 0 || h <= 0) return null;
            int top = Math.max(0, Math.min(h - 1, h * band[0] / 1000));
            int bottom = Math.max(top + 1, Math.min(h, h * band[1] / 1000));
            return new android.graphics.Rect(0, top, w, bottom);
        }

        /**
         * Collage partner (v0.3.16 smarter matching): rank the WHOLE
         * folder by shared filename tokens / same subfolder / numeric
         * proximity (CollageMatch), then bounds-check the best matches
         * in order for a wide/square (or baked-band) picture. Only
         * when nothing matches by name does it fall back to the old
         * behaviour — first suitable picture scanning forward — so a
         * Switchfoot live photo pairs with Switchfoot art anywhere in
         * the folder instead of whatever band happens to be next.
         * Deterministic; choice cached per entry. Prev/Next/history/
         * filename still refer to the current entry only.
         */
        private String findPartnerUri(Context ctx, Store.Entry entry,
                                      String[] partnerInfo) {
            List<Store.Entry> entries = Store.loadEntries(ctx);
            int count = entries.size();
            int cur = Store.currentIndex(ctx);
            if (entry != null && entry.prefix != null) {
                for (int i = 0; i < count; i++) {
                    if (entry.prefix.equals(entries.get(i).prefix)) { cur = i; break; }
                }
            }
            if (cur < 0 || cur >= count) cur = 0;
            if (count <= 1) {
                partnerInfo[0] = "no other entries in folder";
                return null;
            }
            long hash = count;
            for (Store.Entry e : entries) {
                hash = hash * 31 + (e.prefix == null ? 0 : e.prefix.hashCode());
            }
            String cacheKey = hash + "|" + entries.get(cur).prefix;
            synchronized (PARTNER_CACHE) {
                String[] hit = PARTNER_CACHE.get(cacheKey);
                if (hit != null) {
                    partnerInfo[0] = hit[1];
                    return hit[0];
                }
            }
            String result = null;
            String info = null;
            // 1) Name-matched candidates, best score first. Scoring is
            // pure string work over the whole folder; only the top
            // candidates get a bounds check (file open), capped.
            try {
                List<String> names = new ArrayList<>(count);
                List<String> prefixes = new ArrayList<>(count);
                List<String> folders = new ArrayList<>(count);
                for (Store.Entry e : entries) {
                    names.add(e.matchText());
                    prefixes.add(e.prefix);
                    folders.add(e.folder);
                }
                List<CollageMatch.Ranked> ranked =
                        CollageMatch.rank(names, prefixes, folders, cur);
                int checked = 0;
                for (CollageMatch.Ranked r : ranked) {
                    if (r.score < CollageMatch.MATCH_MIN_SCORE) break;
                    if (checked >= 60) break;
                    Store.Entry cand = entries.get(r.index);
                    String candUri = Store.uriForRole(ctx, cand, "single");
                    int[] b = cachedBounds(ctx, candUri);
                    checked++;
                    // v0.3.17: name matches may be somewhat portrait
                    // (character art usually is); only truly tall
                    // files need the baked-band path.
                    boolean baked = b != null
                            && !PortraitLayout.isSuitableNameMatchPartner(b[0], b[1])
                            && cachedLetterbox(ctx, candUri) != null;
                    if (b != null && (PortraitLayout.isSuitableNameMatchPartner(b[0], b[1])
                            || baked)) {
                        result = candUri;
                        info = cand.prefix + " (" + b[0] + "x" + b[1]
                                + (baked ? ", baked bars trimmed" : "")
                                + ", match score " + r.score
                                + (r.shared.isEmpty() ? ", same subfolder"
                                        : ", shared " + r.shared) + ")";
                        break;
                    }
                }
            } catch (Throwable t) {
                try { Store.log(ctx, "collage match failed: " + t); }
                catch (Throwable ignored) { }
                result = null;
            }
            // 2) Fallback (v0.3.17 visual harmony): no name match, so
            // score nearby suitable pictures by colour harmony with
            // the current one instead of taking the next in line
            // (Rosalina galaxy art over a Relient K band photo).
            // Bounded: scan at most 240 entries forward, collect at
            // most 72 suitable, tiny-decode colour profiles are
            // cached per URI, and the verdict is cached per entry —
            // so the cost is paid once per picture, not per draw.
            if (result == null) {
                try {
                    String curUri = Store.uriForRole(ctx, entries.get(cur),
                            "single");
                    ColorHarmony.Profile curProfile =
                            cachedColorProfile(ctx, curUri);
                    int scan = Math.min(count - 1, 240);
                    int checked = 0;
                    int suitable = 0;
                    int bakedChecks = 0;
                    String bestUri = null;
                    String bestInfo = null;
                    int bestScore = -1;
                    for (int offset = 1; offset <= scan && suitable < 72;
                            offset++) {
                        int idx = PortraitLayout.partnerIndexAt(cur, offset,
                                count);
                        if (idx < 0) continue;
                        Store.Entry cand = entries.get(idx);
                        if (entry != null && cand.prefix != null
                                && cand.prefix.equals(entry.prefix)) continue;
                        String candUri = Store.uriForRole(ctx, cand, "single");
                        int[] b = cachedBounds(ctx, candUri);
                        checked++;
                        if (b == null) continue;
                        boolean baked = false;
                        if (!PortraitLayout.isSuitablePartner(b[0], b[1])) {
                            if (bakedChecks >= 24) continue;
                            bakedChecks++;
                            baked = cachedLetterbox(ctx, candUri) != null;
                            if (!baked) continue;
                        }
                        suitable++;
                        if (curProfile == null) {
                            // No colour read on the current picture:
                            // old behaviour, first suitable wins.
                            bestUri = candUri;
                            bestInfo = cand.prefix + " (" + b[0] + "x" + b[1]
                                    + (baked ? ", baked bars trimmed" : "")
                                    + ", next suitable, no name match)";
                            break;
                        }
                        ColorHarmony.Profile p =
                                cachedColorProfile(ctx, candUri);
                        if (p == null) continue;
                        int harmony = ColorHarmony.score(curProfile, p);
                        // Strictly greater: ties keep the nearer
                        // picture, so the choice is deterministic.
                        if (harmony > bestScore) {
                            bestScore = harmony;
                            bestUri = candUri;
                            bestInfo = cand.prefix + " (" + b[0] + "x" + b[1]
                                    + (baked ? ", baked bars trimmed" : "")
                                    + ", colour harmony " + harmony
                                    + " hue " + curProfile.hue + "->" + p.hue
                                    + ", no name match)";
                        }
                    }
                    result = bestUri;
                    info = bestInfo != null ? bestInfo
                            : "no matched or wide/square/baked-band partner in next "
                                    + checked + " of " + count + " entries";
                } catch (Throwable t) {
                    try { Store.log(ctx, "collage harmony failed: " + t); }
                    catch (Throwable ignored) { }
                    result = null;
                    info = "collage partner search failed: " + t;
                }
            }
            partnerInfo[0] = info;
            synchronized (PARTNER_CACHE) {
                PARTNER_CACHE.put(cacheKey, new String[]{result, info});
            }
            return result;
        }

        private int srcW(Bitmap b, android.graphics.Rect r) {
            return r != null ? r.width() : b.getWidth();
        }
        private int srcH(Bitmap b, android.graphics.Rect r) {
            return r != null ? r.height() : b.getHeight();
        }

        private void drawPanel(Canvas canvas, Bitmap bmp,
                               android.graphics.Rect src, int[] panel, int alpha) {
            // Panel smart zoom: small contain spare in a collage half
            // zoom-crops to fill the panel instead of gradient slivers.
            if (PortraitLayout.smartZoom(srcW(bmp, src), srcH(bmp, src),
                    panel[2] - panel[0], panel[3] - panel[1])) {
                Img.drawCoverIntoSrc(canvas, bmp, src, panel, alpha);
            } else {
                Img.drawIntoSrc(canvas, bmp, src,
                        PortraitLayout.containRect(srcW(bmp, src),
                                srcH(bmp, src), panel[0], panel[1],
                                panel[2] - panel[0], panel[3] - panel[1]),
                        alpha);
            }
        }

        private void drawFrame(Canvas canvas, Frame f, int alpha, int dim) {
            // Actual canvas dims, not the cached surface size: if the
            // framework resized the surface without (or before) a
            // callback, drawing to stale dims leaves an uncovered
            // strip showing a previous frame (v0.3.27 blue column).
            int cw = canvas.getWidth() > 0 ? canvas.getWidth() : width;
            int ch = canvas.getHeight() > 0 ? canvas.getHeight() : height;
            int visW = WallpaperLayout.visibleSize(cw, desiredW);
            int visH = WallpaperLayout.visibleSize(ch, desiredH);
            int visL = WallpaperLayout.visibleLeft(cw, desiredW, xOffset);
            int visT = WallpaperLayout.visibleTop(ch, desiredH, yOffset);
            int cx = visL + visW / 2;
            int cy = visT + visH / 2;
            // Paint the backdrop over the FULL canvas first, every
            // frame, so nothing stale can survive at an edge.
            Img.drawBackdrop(canvas, cw, ch, alpha, f.backdropStops);
            if (f.smartZoom && f.main != null) {
                Img.drawCoverIntoSrc(canvas, f.main, f.mainSrc,
                        new int[]{visL, visT, visL + visW, visT + visH}, alpha);
                Img.drawDim(canvas, cw, ch, alpha, dim);
                return;
            }
            if (f.effectiveFit == PortraitLayout.FIT_CENTER || f.main == null) {
                Img.drawFillCentered(canvas, f.main, cw, ch, cx, cy, alpha, dim);
                return;
            }
            if (f.effectiveFit == PortraitLayout.FIT_COLLAGE && f.partner != null) {
                int dividerH = Math.max(2, visW / 180);
                int[] panels = PortraitLayout.collagePanels(visH, dividerH);
                drawPanel(canvas, f.main, f.mainSrc,
                        new int[]{visL, visT, visL + visW, visT + panels[0]}, alpha);
                Img.drawDivider(canvas, cw, visT + panels[1], panels[2], alpha);
                int bottomY = visT + panels[1] + panels[2];
                drawPanel(canvas, f.partner, f.partnerSrc,
                        new int[]{visL, bottomY, visL + visW, visT + visH}, alpha);
            } else {
                int[] r = PortraitLayout.topRect(srcW(f.main, f.mainSrc),
                        srcH(f.main, f.mainSrc), visW, visH);
                Img.drawIntoSrc(canvas, f.main, f.mainSrc,
                        new int[]{visL + r[0], visT + r[1],
                                visL + r[2], visT + r[3]}, alpha);
            }
            Img.drawDim(canvas, cw, ch, alpha, dim);
        }
    }
}
