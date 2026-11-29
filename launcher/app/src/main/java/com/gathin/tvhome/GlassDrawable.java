package com.gathin.tvhome;

import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One liquid-glass layer of a tile. The fill sits behind the artwork: a blurred copy of the
 * wallpaper, a dark tint and a soft top sheen. The gloss sits on top of it: a gradient rim and an
 * inner shade at the bottom, which is what makes the plate read as a thick piece of glass even
 * when an opaque banner covers the middle.
 */
final class GlassDrawable extends Drawable {

    private final View host;
    private final boolean gloss;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int[] at = new int[2];
    private final Matrix matrix = new Matrix();
    private BitmapShader shader;
    private int shaderVersion = -1;
    private LinearGradient sheen;
    private LinearGradient rimShade;
    private LinearGradient bottomShade;
    private float radius;

    GlassDrawable(View host, boolean gloss) {
        this.host = host;
        this.gloss = gloss;
        density = host.getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f * density);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        rect.set(bounds);
        radius = AppAdapter.cornerRadius(bounds.width(), density, true);
        float top = bounds.top, bottom = bounds.bottom;
        // Specular band across the top of the plate.
        sheen = new LinearGradient(0, top, 0, top + (bottom - top) * 0.55f,
                0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        // The rim: bright where the light would catch it, almost gone at the bottom.
        rimShade = new LinearGradient(0, top, 0, bottom,
                0x7AFFFFFF, 0x1AFFFFFF, Shader.TileMode.CLAMP);
        // A thin dark line inside the bottom edge, the same trick a real glass edge uses.
        bottomShade = new LinearGradient(0, bottom - 10 * density, 0, bottom,
                0x00FFFFFF, 0x59000000, Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (rect.isEmpty()) return;
        host.getLocationOnScreen(at);
        if (gloss) gloss(canvas);
        else fill(canvas, at[0], at[1]);
    }

    private void fill(Canvas canvas, float screenX, float screenY) {
        if (Glass.ready()) {
            if (shader == null || shaderVersion != Glass.version()) {
                shader = (BitmapShader) Glass.shader(screenX, screenY, matrix);
                shaderVersion = Glass.version();
            } else {
                matrix.setScale(Glass.RATIO, Glass.RATIO);
                matrix.postTranslate(-screenX, -screenY);
                shader.setLocalMatrix(matrix);
            }
            if (shader != null) {
                paint.setShader(shader);
                paint.setAlpha(255);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
        }
        // Dark tint so banners and names keep their contrast; a little more tint when there is no
        // frost yet, so the plate never flashes a light square at startup.
        paint.setShader(null);
        paint.setColor(Glass.ready() ? 0x80101014 : 0xE61C1C1E);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setShader(sheen);
        paint.setAlpha(255);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setShader(null);
    }

    private void gloss(Canvas canvas) {
        // Drawn a hair inside the bounds: the tile clips to its rounded outline, which would cut the
        // outer half of the stroke.
        float inset = 0.6f * density;
        float r = Math.max(0, radius - inset);
        RectF edge = new RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
        paint.setShader(rimShade);
        paint.setAlpha(255);
        rim.setShader(rimShade);
        canvas.drawRoundRect(edge, r, r, rim);
        // Soft specular sheen over the artwork, so even an opaque banner sits under glass.
        paint.setShader(sheen);
        paint.setAlpha(70);
        canvas.drawRoundRect(rect, radius, radius, paint);
        // Inner bottom shade: a thin stroke just inside the edge.
        RectF inner = new RectF(edge.left + 0.4f * density, edge.top + 0.4f * density,
                edge.right - 0.4f * density, edge.bottom - 0.4f * density);
        rim.setShader(bottomShade);
        canvas.drawRoundRect(inner, r, r, rim);
        paint.setShader(null);
        rim.setShader(null);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable android.graphics.ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }
}
