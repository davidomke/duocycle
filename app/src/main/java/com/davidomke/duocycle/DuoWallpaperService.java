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
                        || "singleSource".equals(key)) {
                    redrawAll("prefs:" + key);
                }
                if ("nextChange".equals(key) || "intervalMin".equals(key)) scheduleTick();
            }
        };
        Store.prefs(this).registerOnSharedPreferenceChangeListener(prefListener);
        scheduleTick();
    }

    @Override public void onDestroy() {
        Store.log(this, "service onDestroy");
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
                        + " role=" + e.role + (e.visible ? " visible" : ""));
            }
        }
        return out;
    }

    final class DuoEngine extends Engine {
        boolean preview;
        int width, height;
        String role = "single";
        int displayId = -1;
        boolean visible;
        Bitmap curBitmap;
        String curKey = "";
        Bitmap prevBitmap;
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
            recycle(curBitmap); recycle(prevBitmap);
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
            role = roleFor(w, h);
            String rec = "engine displayId=" + displayId + " surface=" + w + "x" + h
                    + " role=" + role + " liveEngines=" + liveEngineCount()
                    + (preview ? " (preview)" : "");
            Store.log(DuoWallpaperService.this, rec);
            if (!preview) Store.recordEngine(DuoWallpaperService.this, rec);
            curKey = ""; // force redecode at new size
            draw();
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
                @Override public void run() { draw(); }
            });
        }

        void draw() {
            if (width <= 0 || height <= 0) return;
            Context ctx = DuoWallpaperService.this;
            Store.Entry entry = Store.currentEntry(ctx);
            String uri = Store.uriForRole(ctx, entry, role);
            String key = (entry == null ? "none" : entry.prefix) + "|" + role + "|"
                    + Store.phase(ctx) + "|" + uri + "|" + width + "x" + height;
            if (!key.equals(curKey)) {
                Bitmap next = Img.decode(ctx, uri, width, height);
                if (next != null) {
                    recycle(prevBitmap);
                    prevBitmap = curBitmap;
                    curBitmap = next;
                    fadeStart = System.currentTimeMillis();
                    Store.log(ctx, "draw role=" + role + " entry="
                            + (entry == null ? "none" : entry.prefix) + " uri=" + uri);
                } else {
                    Store.log(ctx, "draw role=" + role + " decode failed, fallback gradient uri=" + uri);
                    recycle(prevBitmap); prevBitmap = null;
                    recycle(curBitmap); curBitmap = null;
                }
                curKey = key;
            }
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas == null) return;
                int dim = Store.dimPercent(ctx);
                long elapsed = System.currentTimeMillis() - fadeStart;
                if (prevBitmap != null && curBitmap != null && elapsed < 600) {
                    int alpha = (int) (255 * elapsed / 600);
                    Img.drawFill(canvas, prevBitmap, width, height, 255, dim);
                    Img.drawFill(canvas, curBitmap, width, height, alpha, dim);
                    if (handler != null) handler.postDelayed(fadeFrame, 33);
                } else {
                    if (prevBitmap != null) { recycle(prevBitmap); prevBitmap = null; }
                    if (curBitmap != null) {
                        Img.drawFill(canvas, curBitmap, width, height, 255, dim);
                    } else {
                        Img.drawFallback(canvas, width, height, role);
                    }
                }
            } catch (Exception e) {
                Store.log(ctx, "draw error role=" + role + ": " + e);
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas); } catch (Exception ignored) { }
                }
            }
        }

        private void recycle(Bitmap b) {
            if (b != null && !b.isRecycled()) b.recycle();
        }
    }
}
