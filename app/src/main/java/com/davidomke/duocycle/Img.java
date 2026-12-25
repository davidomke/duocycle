package com.davidomke.duocycle;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.net.Uri;

import java.io.InputStream;

/** Bitmap decode (downsampled) + center-crop draw + gradient fallback. */
public final class Img {
    private Img() {}

    public static Bitmap decode(Context ctx, String uriStr, int targetW, int targetH) {
        if (uriStr == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in1 = open(ctx, uriStr);
            if (in1 == null) return null;
            BitmapFactory.decodeStream(in1, null, bounds);
            in1.close();
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= targetW
                    && bounds.outHeight / (sample * 2) >= targetH
                    && sample < 16) {
                sample *= 2;
            }
            // v0.3.13: hard pixel cap. The loop above stops as soon as ONE
            // dimension is small, so a panorama/tall-strip file decoded at
            // full size (tens of MB) and OOM is an Error the old
            // catch(Exception) never saw. ~10MP covers every real screen.
            while (bounds.outWidth > 0 && bounds.outHeight > 0
                    && (long) (bounds.outWidth / sample)
                            * (bounds.outHeight / sample) > 10_000_000L
                    && sample < 64) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            InputStream in2 = open(ctx, uriStr);
            if (in2 == null) return null;
            Bitmap bmp = BitmapFactory.decodeStream(in2, null, opts);
            in2.close();
            return bmp;
        } catch (Throwable e) {
            Store.log(ctx, "decode failed " + uriStr + ": " + e);
            return null;
        }
    }

    /**
     * Widget-safe decode: result is at most maxW x maxH in RGB_565, so the
     * RemoteViews parcel stays well under binder transaction limits even for
     * tall portrait phone wallpapers. Accepts asset://, content:// and
     * file:// URIs. Returns null on any failure (caller falls back).
     */
    public static Bitmap decodeCapped(Context ctx, String uriStr, int maxW, int maxH) {
        if (uriStr == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in1 = open(ctx, uriStr);
            if (in1 == null) return null;
            BitmapFactory.decodeStream(in1, null, bounds);
            in1.close();
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while ((bounds.outWidth / (sample * 2) >= maxW
                    || bounds.outHeight / (sample * 2) >= maxH) && sample < 32) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            InputStream in2 = open(ctx, uriStr);
            if (in2 == null) return null;
            Bitmap bmp = BitmapFactory.decodeStream(in2, null, opts);
            in2.close();
            if (bmp == null) return null;
            if (bmp.getWidth() > maxW || bmp.getHeight() > maxH) {
                float s = Math.min((float) maxW / bmp.getWidth(),
                        (float) maxH / bmp.getHeight());
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * s)),
                        Math.max(1, Math.round(bmp.getHeight() * s)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }
            return bmp;
        } catch (Throwable e) {
            Store.log(ctx, "widget decode failed " + uriStr + ": " + e);
            return null;
        }
    }

    /** Image dimensions without decoding pixels; null on any failure. */
    public static int[] bounds(Context ctx, String uriStr) {
        if (uriStr == null) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = open(ctx, uriStr);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            return new int[]{o.outWidth, o.outHeight};
        } catch (Throwable e) {
            return null;
        }
    }

    private static InputStream open(Context ctx, String uriStr) throws Exception {
        if (uriStr.startsWith("file://")) {
            return new java.io.FileInputStream(uriStr.substring("file://".length()));
        }
        if (uriStr.startsWith("asset://")) {
            return ctx.getAssets().open(uriStr.substring("asset://".length()));
        }
        return ctx.getContentResolver().openInputStream(Uri.parse(uriStr));
    }

    /** Center-crop fill draw with optional alpha (0-255) and dim overlay percent. */
    public static void drawFill(Canvas canvas, Bitmap bmp, int w, int h, int alpha, int dimPercent) {
        drawFillCentered(canvas, bmp, w, h, w / 2, h / 2, alpha, dimPercent);
    }

    /** Cover-crop fill centred on (cx,cy) — the VISIBLE window centre
     *  when the launcher gives a scrolling surface wider than the
     *  display (v0.3.27) — clamped to cover the whole canvas so no
     *  stale strip survives at either edge. */
    public static void drawFillCentered(Canvas canvas, Bitmap bmp, int w, int h,
                                        int cx, int cy, int alpha, int dimPercent) {
        if (bmp == null) return;
        int[] r = WallpaperLayout.coverRect(bmp.getWidth(), bmp.getHeight(),
                w, h, cx, cy);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(alpha);
        canvas.drawBitmap(bmp, null, new Rect(r[0], r[1], r[2], r[3]), p);
        if (dimPercent > 0) {
            Paint dim = new Paint();
            dim.setColor(Color.argb((int) (255 * dimPercent / 100f * alpha / 255f), 0, 0, 0));
            canvas.drawRect(0, 0, w, h, dim);
        }
    }

    /** DuoCycle teal-to-purple gradient, the backdrop behind portrait-fit
     *  panels so spare screen reads as intentional, not letterbox black.
     *  v0.3.15: richer stops matching the app header / widget frame
     *  palette (the old rgb(8,47,58)->(38,16,66) read as flat navy in
     *  collage gaps), on a subtle diagonal. Still dark enough for white
     *  icons/text; the dim overlay applies on top as before. */
    static final int[] GRADIENT_STOPS = {
            Color.rgb(0, 96, 102),    // teal, top-left
            Color.rgb(16, 58, 104),   // teal-blue blend, middle
            Color.rgb(66, 30, 124),   // deep purple, bottom
    };
    static final float[] GRADIENT_POS = {0f, 0.48f, 1f};

    public static void drawGradient(Canvas canvas, int w, int h, int alpha) {
        drawBackdrop(canvas, w, h, alpha, null);
    }

    /** Adaptive backdrop (v0.3.24): gradient stops derived from the
     *  picture's own border colour (Backdrop.stops), so spare screen
     *  continues a white product shot instead of seaming against
     *  the fixed teal-purple. Null stops = identity gradient. */
    public static void drawBackdrop(Canvas canvas, int w, int h, int alpha,
                                    int[] stopsRgb) {
        int[] stops = GRADIENT_STOPS;
        if (stopsRgb != null && stopsRgb.length == 3) {
            stops = new int[]{
                    Color.rgb((stopsRgb[0] >> 16) & 0xff,
                            (stopsRgb[0] >> 8) & 0xff, stopsRgb[0] & 0xff),
                    Color.rgb((stopsRgb[1] >> 16) & 0xff,
                            (stopsRgb[1] >> 8) & 0xff, stopsRgb[1] & 0xff),
                    Color.rgb((stopsRgb[2] >> 16) & 0xff,
                            (stopsRgb[2] >> 8) & 0xff, stopsRgb[2] & 0xff),
            };
        }
        Paint grad = new Paint();
        grad.setShader(new LinearGradient(0, 0, w * 0.38f, h,
                stops, GRADIENT_POS, Shader.TileMode.CLAMP));
        grad.setAlpha(alpha);
        canvas.drawRect(0, 0, w, h, grad);
    }

    /** Border colour of a bitmap (or its src crop): strided samples
     *  along all four edges, robust mean via Backdrop.edgeMean.
     *  Returns -1 on any failure; caller keeps identity gradient. */
    public static int sampleEdge(Bitmap bmp, Rect src) {
        if (bmp == null || bmp.isRecycled()) return -1;
        try {
            int l = src != null ? src.left : 0;
            int t = src != null ? src.top : 0;
            int r = src != null ? src.right : bmp.getWidth();
            int b = src != null ? src.bottom : bmp.getHeight();
            l = Math.max(0, Math.min(l, bmp.getWidth() - 1));
            t = Math.max(0, Math.min(t, bmp.getHeight() - 1));
            r = Math.max(l + 1, Math.min(r, bmp.getWidth()));
            b = Math.max(t + 1, Math.min(b, bmp.getHeight()));
            int stepX = Math.max(1, (r - l) / 64);
            int stepY = Math.max(1, (b - t) / 64);
            java.util.ArrayList<Integer> px = new java.util.ArrayList<>();
            for (int x = l; x < r; x += stepX) {
                px.add(bmp.getPixel(x, t));
                px.add(bmp.getPixel(x, b - 1));
            }
            for (int y = t; y < b; y += stepY) {
                px.add(bmp.getPixel(l, y));
                px.add(bmp.getPixel(r - 1, y));
            }
            int[] arr = new int[px.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = px.get(i);
            return Backdrop.edgeMean(arr);
        } catch (Throwable e) {
            return -1;
        }
    }

    /** Draw a bitmap into an exact rect (contain/top panel), with alpha. */
    public static void drawInto(Canvas canvas, Bitmap bmp, int[] r, int alpha) {
        if (bmp == null || r == null) return;
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(alpha);
        canvas.drawBitmap(bmp, null, new Rect(r[0], r[1], r[2], r[3]), p);
    }

    /** Draw a source rect of a bitmap (baked-bar crop) into a dest rect. */
    public static void drawIntoSrc(Canvas canvas, Bitmap bmp, Rect src,
                                   int[] r, int alpha) {
        if (bmp == null || r == null || bmp.isRecycled()) return;
        Rect use = src;
        if (use != null && (use.left < 0 || use.top < 0
                || use.right > bmp.getWidth() || use.bottom > bmp.getHeight()
                || use.width() <= 0 || use.height() <= 0)) {
            use = null; // invalid crop: whole bitmap beats a crash
        }
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(alpha);
        canvas.drawBitmap(bmp, use, new Rect(r[0], r[1], r[2], r[3]), p);
    }

    /** Centre-crop (cover) a source rect into a panel rect, clipped
     *  to the panel so overflow never paints over the divider or the
     *  other collage panel. Smart zoom (v0.3.19) draws this way. */
    public static void drawCoverIntoSrc(Canvas canvas, Bitmap bmp, Rect src,
                                        int[] panel, int alpha) {
        if (bmp == null || panel == null || bmp.isRecycled()) return;
        Rect use = src;
        if (use != null && (use.left < 0 || use.top < 0
                || use.right > bmp.getWidth() || use.bottom > bmp.getHeight()
                || use.width() <= 0 || use.height() <= 0)) {
            use = null;
        }
        int sw = use != null ? use.width() : bmp.getWidth();
        int sh = use != null ? use.height() : bmp.getHeight();
        int pw = panel[2] - panel[0], ph = panel[3] - panel[1];
        if (sw <= 0 || sh <= 0 || pw <= 0 || ph <= 0) return;
        float scale = Math.max((float) pw / sw, (float) ph / sh);
        int dw = Math.round(sw * scale), dh = Math.round(sh * scale);
        int left = panel[0] + (pw - dw) / 2;
        int top = panel[1] + (ph - dh) / 2;
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(alpha);
        int save = canvas.save();
        canvas.clipRect(panel[0], panel[1], panel[2], panel[3]);
        canvas.drawBitmap(bmp, use, new Rect(left, top, left + dw, top + dh), p);
        canvas.restoreToCount(save);
    }

    /** Thin divider line between collage panels. */
    public static void drawDivider(Canvas canvas, int w, int y, int divH, int alpha) {
        if (divH <= 0) return;
        Paint p = new Paint();
        p.setColor(Color.argb(alpha, 45, 212, 191));
        canvas.drawRect(0, y, w, y + divH, p);
    }

    /** Dim overlay over the whole surface, alpha-scaled for crossfade. */
    public static void drawDim(Canvas canvas, int w, int h, int alpha, int dimPercent) {
        if (dimPercent <= 0) return;
        Paint dim = new Paint();
        dim.setColor(Color.argb((int) (255 * dimPercent / 100f * alpha / 255f), 0, 0, 0));
        canvas.drawRect(0, 0, w, h, dim);
    }

    public static void drawFallback(Canvas canvas, int w, int h, String role) {
        Paint grad = new Paint();
        grad.setShader(new LinearGradient(0, 0, w * 0.38f, h,
                GRADIENT_STOPS, GRADIENT_POS, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, grad);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        float size = Math.max(28f, w / 22f);
        text.setTextSize(size);
        canvas.drawText("DuoCycle", w / 2f, h / 2f - size, text);
        text.setTextSize(size * 0.62f);
        canvas.drawText("Open the DuoCycle app to pick", w / 2f, h / 2f + size * 0.4f, text);
        canvas.drawText("a wallpaper folder (" + role + " screen)", w / 2f, h / 2f + size * 1.3f, text);
    }
}
