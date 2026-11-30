package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;

/** One clipped existing bitmap and a bounded dust field; no layers, shaders or frame bitmaps. */
final class DustTransitionView extends View {
    static final String PREFERENCE = "saver_dust_transition";
    private final DustTransition field = new DustTransition();
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dustPaint = new Paint();
    private final Path remaining = new Path();
    private final RectF destination = new RectF();
    private final int[] colors = new int[DustTransition.PARTICLES];
    private Bitmap outgoing;
    private long started, previousFrame;
    private int slowFrames;
    private boolean running;

    DustTransitionView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(INVISIBLE); // Keep measured bounds available before the first transition.
    }

    private boolean allowed() {
        if (PerformancePrefs.economy(getContext())) return false;
        if (!isHardwareAccelerated() || !isAttachedToWindow() || getWindowVisibility() != VISIBLE
                || !ValueAnimator.areAnimatorsEnabled()) return false;
        ActivityManager memory = (ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE);
        if (memory == null || memory.isLowRamDevice()) return false;
        PowerManager power = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        return power == null || (!power.isPowerSaveMode()
                && (Build.VERSION.SDK_INT < 29 || power.getCurrentThermalStatus() < PowerManager.THERMAL_STATUS_MODERATE));
    }

    void begin(Bitmap bitmap) {
        cancel();
        if (bitmap == null || bitmap.isRecycled() || getWidth() <= 0 || getHeight() <= 0 || !allowed()) return;
        float scale = Math.max(getWidth() / (float) bitmap.getWidth(), getHeight() / (float) bitmap.getHeight());
        float width = bitmap.getWidth() * scale, height = bitmap.getHeight() * scale;
        destination.set((getWidth() - width) / 2f, (getHeight() - height) / 2f,
                (getWidth() + width) / 2f, (getHeight() + height) / 2f);
        field.prepare(SystemClock.uptimeMillis());
        try {
            for (int i = 0; i < colors.length; i++) {
                int x = Math.max(0, Math.min(bitmap.getWidth() - 1, (int) ((field.x[i] * getWidth() - destination.left) / scale)));
                int y = Math.max(0, Math.min(bitmap.getHeight() - 1, (int) ((field.y[i] * getHeight() - destination.top) / scale)));
                colors[i] = bitmap.getPixel(x, y) | 0xff000000;
            }
        } catch (RuntimeException unavailablePixels) { return; }
        outgoing = bitmap; // Reuse the existing photograph, never copy a full-screen frame.
        started = SystemClock.uptimeMillis();
        previousFrame = started;
        slowFrames = 0;
        running = true;
        setVisibility(VISIBLE);
        invalidate();
        postDelayed(frame, DustTransition.FRAME_MS);
    }

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = SystemClock.uptimeMillis();
            if (now - previousFrame > 125) slowFrames++;
            previousFrame = now;
            if (now - started >= DustTransition.DURATION_MS || !isShown() || slowFrames >= 2) {
                cancel();
                return;
            }
            invalidate();
            postDelayed(this, DustTransition.FRAME_MS);
        }
    };

    void cancel() {
        running = false;
        removeCallbacks(frame);
        outgoing = null;
        remaining.rewind();
        setVisibility(INVISIBLE);
    }

    @Override protected void onDraw(Canvas canvas) {
        Bitmap bitmap = outgoing;
        if (!running || bitmap == null || bitmap.isRecycled()) return;
        float progress = DustTransition.progress(SystemClock.uptimeMillis() - started);
        float width = getWidth(), height = getHeight();
        if (progress < .72f) {
            remaining.rewind();
            remaining.moveTo(width, 0);
            for (int row = 0; row <= DustTransition.WAVE_ROWS; row++) {
                float y = row / (float) DustTransition.WAVE_ROWS;
                remaining.lineTo(field.edge(y, progress) * width, y * height);
            }
            remaining.lineTo(width, height);
            remaining.close();
            int saved = canvas.save();
            canvas.clipPath(remaining);
            canvas.drawBitmap(bitmap, null, destination, imagePaint);
            canvas.restoreToCount(saved);
        }
        for (int i = 0; i < DustTransition.PARTICLES; i++) {
            float age = field.age(i, progress);
            if (age < 0 || age >= 1) continue;
            float drift = age * (.4f + .6f * age);
            float x = (field.x[i] + field.dx[i] * drift) * width;
            float y = field.y[i] * height + field.dy[i] * width * drift;
            float size = field.size[i] * width * (1f - .6f * age);
            dustPaint.setColor(colors[i]);
            dustPaint.setAlpha(Math.round(255 * (1f - age * age)));
            canvas.drawRect(x, y, x + size, y + size, dustPaint);
        }
    }

    @Override protected void onDetachedFromWindow() { cancel(); super.onDetachedFromWindow(); }
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) cancel();
    }
}
