package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ProgressBar;

/** Pixel-inspired media timeline; animation follows playback, without adding a seek target. */
final class WavyTrackProgress extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final float density;
    private long position, duration, anchor, lastFrame;
    private float speed, phase, heightFraction;
    private boolean playing, hostActive, attached, framePending;

    WavyTrackProgress(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setMinimumHeight(Math.round(12 * density));
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("Прогресс воспроизведения");
    }

    void setPlayback(long positionMs, long durationMs, boolean isPlaying, float playbackSpeed) {
        duration = Math.max(0, durationMs);
        position = Math.max(0, Math.min(duration, positionMs));
        speed = Float.isFinite(playbackSpeed) && playbackSpeed > 0 ? playbackSpeed : 0;
        playing = isPlaying && duration > 0;
        anchor = SystemClock.elapsedRealtime();
        invalidate();
        updateMotion();
    }

    void setHostActive(boolean active) {
        hostActive = active;
        updateMotion();
    }

    private boolean visible() {
        return attached && hostActive && getWindowVisibility() == VISIBLE && isShown();
    }

    private double currentPosition() {
        double value = position;
        if (playing) value += Math.max(0, SystemClock.elapsedRealtime() - anchor) * (double) speed;
        return Math.max(0, Math.min(duration, value));
    }

    private void updateMotion() {
        // Visibility overrides can be invoked by View's constructor, before fields are initialized.
        if (frame == null) return;
        if (!visible() || PerformancePrefs.economy(getContext()) || !ValueAnimator.areAnimatorsEnabled()) {
            removeCallbacks(frame);
            framePending = false;
            lastFrame = 0;
            heightFraction = 0;
            invalidate();
            return;
        }
        if (playing || heightFraction > 0) scheduleFrame();
    }

    private void scheduleFrame() {
        if (framePending) return;
        framePending = true;
        postDelayed(frame, 33);
    }

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            framePending = false;
            if (!visible() || PerformancePrefs.economy(getContext()) || !ValueAnimator.areAnimatorsEnabled()) { updateMotion(); return; }
            long now = SystemClock.uptimeMillis();
            float seconds = lastFrame == 0 ? 1f / 30 : Math.min(80, now - lastFrame) / 1000f;
            lastFrame = now;
            float target = playing ? 1 : 0;
            heightFraction += (target - heightFraction) * (1 - (float) Math.exp(-seconds / .09f));
            if (Math.abs(target - heightFraction) < .005f) heightFraction = target;
            // About one gentle wave per two seconds; no audio capture is needed for this motion.
            if (playing) phase = (phase + seconds * .48f) % 1;
            invalidate();
            if (playing || heightFraction > 0) scheduleFrame(); else lastFrame = 0;
        }
    };

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float stroke = 2 * density;
        float left = getPaddingLeft() + stroke / 2;
        float right = getWidth() - getPaddingRight() - stroke / 2;
        float width = Math.max(0, right - left);
        if (width <= 0 || getHeight() <= 0) return;
        float cy = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;
        float fraction = duration == 0 ? 0 : (float) (currentPosition() / duration);
        float head = left + width * fraction;
        float gap = 3 * density;
        float end = Math.max(left, head - gap);
        float remaining = Math.min(right, head + gap);
        float amplitude = Math.min(2.3f * density,
            Math.max(0, (getHeight() - getPaddingTop() - getPaddingBottom() - stroke) / 2f - density))
            * heightFraction;
        float wavelength = 18 * density;

        int save = canvas.save();
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) canvas.scale(-1, 1, getWidth() / 2f, cy);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(0x567d9690);
        if (remaining < right) canvas.drawLine(remaining, cy, right, cy, paint);

        paint.setColor(0xff53d99a);
        if (end > left && amplitude < .01f) canvas.drawLine(left, cy, end, cy, paint);
        else if (end > left) {
            wave.rewind();
            wave.moveTo(left, cy);
            // A small path at 30fps: reuse all graphics objects and bound samples by the view width.
            float step = Math.max(density, wavelength / 16);
            for (float x = left + step; x < end; x += step) {
                wave.lineTo(x, waveY(x, left, end, cy, amplitude, wavelength));
            }
            wave.lineTo(end, cy);
            canvas.drawPath(wave, paint);
        }
        // A quiet vertical marker keeps the elapsed point clear while the wave moves beside it.
        if (duration > 0) {
            paint.setStyle(Paint.Style.FILL);
            float halfWidth = .9f * density;
            float halfHeight = Math.min(4 * density, getHeight() / 2f - density);
            canvas.drawRoundRect(head - halfWidth, cy - halfHeight, head + halfWidth,
                cy + halfHeight, halfWidth, halfWidth, paint);
        }
        canvas.restoreToCount(save);
    }

    private float waveY(float x, float left, float end, float cy, float amplitude, float wavelength) {
        // Taper at both ends so the moving wave meets the fixed marker without a jump.
        float edge = Math.min(1, Math.min(x - left, end - x) / (5 * density));
        return cy + amplitude * Math.max(0, edge)
            * (float) Math.sin(2 * Math.PI * ((x - left) / wavelength + phase));
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(ProgressBar.class.getName());
        if (duration > 0) info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, 0, 100,
            (float) (100 * currentPosition() / duration)));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        updateMotion();
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        updateMotion();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateMotion();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateMotion();
    }
}
