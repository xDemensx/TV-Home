package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

/**
 * "Liquid glass": surfaces that show a blurred copy of the wallpaper behind them. One blurred
 * screen-space bitmap is built per wallpaper and shared by every surface, so a glass tile costs a
 * shader draw instead of a blur. The backdrop is downscaled by {@link #RATIO}, which is what makes
 * the frost cheap enough for a 1 GB TV.
 */
final class Glass {
    private static final String TAG = "DMLauncher.Glass";
    /** Screen pixels per backdrop pixel; 6 gives a 320x180 frost on a 1080p screen. */
    static final int RATIO = 6;
    private static Bitmap backdrop;
    private static int version;

    private Glass() {
    }

    /** Bumped every time a new backdrop lands, so drawables know to rebuild their shader. */
    static int version() {
        return version;
    }

    static boolean ready() {
        return backdrop != null && !backdrop.isRecycled();
    }

    /**
     * Blurs a wallpaper into the screen's shape (centre-cropped, like the wallpaper view). Safe to
     * call off the main thread; install with {@link #install(Bitmap)} on the main thread.
     */
    static Bitmap frost(Bitmap wallpaper, int screenW, int screenH) {
        if (wallpaper == null || wallpaper.isRecycled() || screenW <= 0 || screenH <= 0) return null;
        int w = Math.max(48, screenW / RATIO);
        int h = Math.max(27, screenH / RATIO);
        Bitmap small;
        try {
            small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError failure) {
            Log.w(TAG, "No room for the glass backdrop", failure);
            return null;
        }
        Canvas canvas = new Canvas(small);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        float scale = Math.max((float) w / wallpaper.getWidth(), (float) h / wallpaper.getHeight());
        float dw = wallpaper.getWidth() * scale, dh = wallpaper.getHeight() * scale;
        canvas.drawBitmap(wallpaper, new Rect(0, 0, wallpaper.getWidth(), wallpaper.getHeight()),
                new RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), paint);
        int[] pixels = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] scratch = new int[w * h];
        blur(pixels, scratch, w, h, 4);
        blur(pixels, scratch, w, h, 3);
        small.setPixels(pixels, 0, w, 0, 0, w, h);
        return small;
    }

    /** Installs a frost from {@link #frost}. The previous bitmap is left to the GC: a draw may still hold it. */
    static void install(Bitmap frost) {
        backdrop = frost;
        version++;
    }

    /**
     * Redraws every view under root. Invalidating root alone replays the children's recorded
     * display lists, which still hold the old frost; a new wallpaper has to reach each glass plate.
     */
    static void invalidateTree(View view) {
        view.invalidate();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) invalidateTree(group.getChildAt(i));
        }
    }

    static Bitmap shaderSource() {
        return ready() ? backdrop : null;
    }

    /** A shader for the backdrop over a surface at (screenX, screenY); null before one is ready. */
    static Shader shader(float screenX, float screenY, Matrix matrix) {
        Bitmap source = shaderSource();
        if (source == null) return null;
        android.graphics.BitmapShader shader = new android.graphics.BitmapShader(source,
                Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        matrix.setScale(RATIO, RATIO);
        matrix.postTranslate(-screenX, -screenY);
        shader.setLocalMatrix(matrix);
        return shader;
    }

    /** Two box passes over each axis: a smooth frost without a render-script dependency. */
    private static void blur(int[] pixels, int[] scratch, int w, int h, int radius) {
        blurAxis(pixels, scratch, w, h, radius, true);
        blurAxis(pixels, scratch, w, h, radius, false);
    }

    private static void blurAxis(int[] pixels, int[] scratch, int w, int h, int radius, boolean horizontal) {
        int length = horizontal ? w : h;
        int lines = horizontal ? h : w;
        int div = 2 * radius + 1;
        for (int line = 0; line < lines; line++) {
            int base = horizontal ? line * w : line;
            int step = horizontal ? 1 : w;
            int a = 0, r = 0, g = 0, b = 0;
            for (int i = -radius; i <= radius; i++) {
                int p = pixels[base + clamp(i, length) * step];
                a += p >>> 24;
                r += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
            for (int i = 0; i < length; i++) {
                scratch[base + i * step] = (a / div << 24) | ((r / div) << 16) | ((g / div) << 8) | (b / div);
                int add = pixels[base + clamp(i + radius + 1, length) * step];
                int sub = pixels[base + clamp(i - radius, length) * step];
                a += (add >>> 24) - (sub >>> 24);
                r += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                g += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                b += (add & 0xFF) - (sub & 0xFF);
            }
        }
        System.arraycopy(scratch, 0, pixels, 0, pixels.length);
    }

    private static int clamp(int i, int length) {
        return i < 0 ? 0 : i >= length ? length - 1 : i;
    }
}
