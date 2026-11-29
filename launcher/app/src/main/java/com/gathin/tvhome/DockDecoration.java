package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/** Draws the tvOS style lighter band behind the first (dock) row and adds a gap below it. */
public class DockDecoration extends RecyclerView.ItemDecoration {

    private final int dockSize;
    private final float density;
    private final boolean liquid;
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Shader sheenShader, rimShader, shadeShader;
    private float shaderTop, shaderBottom;

    /** Extra band below the tiles for their names (always_show_names), in px. */
    private final float namesRoom;

    /**
     * @param translucent the cinematic shelf's band: the artwork and the glow show through it.
     * @param names       the dock tiles show their names, so the band reaches down over them.
     */
    DockDecoration(int dockSize, float density, boolean translucent, boolean names, boolean liquid) {
        this.dockSize = dockSize;
        this.density = density;
        this.liquid = liquid;
        this.namesRoom = names ? 22 * density : 0;
        band.setColor(liquid ? 0x66101014 : translucent ? 0x8C121014 : 0xFF141416);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(density);
        edge.setColor(translucent || liquid ? 0x26FFFFFF : 0x1FFFFFFF);
        if (liquid) {
            // A little more light on the edge than the flat band: the glass has to catch it.
            edge.setStrokeWidth(1.2f * density);
            sheen.setStyle(Paint.Style.FILL);
            shade.setStyle(Paint.Style.STROKE);
            shade.setStrokeWidth(2.2f * density);
        }
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
        int pos = parent.getChildAdapterPosition(view);
        if (pos >= 0 && pos < dockSize) {
            outRect.top = (int) (6 * density);
            outRect.bottom = (int) (12 * density);
        }
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        boolean any = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int pos = parent.getChildAdapterPosition(child);
            if (pos < 0 || pos >= dockSize) continue;
            RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            View card = vh instanceof AppAdapter.Holder ? ((AppAdapter.Holder) vh).card : child.findViewById(R.id.card);
            if (card == null) continue;
            float l = child.getLeft() + card.getLeft();
            float t = child.getTop() + card.getTop() + child.getTranslationY();
            float r = l + card.getWidth();
            float b = t + card.getHeight();
            if (!any) {
                rect.set(l, t, r, b);
                any = true;
            } else {
                rect.union(l, t, r, b);
            }
        }
        if (!any) return;
        float pad = 14 * density;
        // The band can only draw inside the grid, and the first and last dock tiles sit 12dp in from its
        // edges: a full 14dp at the sides sliced the rounded ends flat (#454). Keep the sides, with the
        // 1dp edge line, inside the grid; the top and bottom have room.
        float side = Math.max(0f, Math.min(pad, Math.min(rect.left, parent.getWidth() - rect.right) - density));
        rect.inset(-side, -pad);
        rect.bottom += namesRoom;
        float radius = (liquid ? 32 : 26) * density;
        if (!liquid) {
            c.drawRoundRect(rect, radius, radius, band);
            c.drawRoundRect(rect, radius, radius, edge);
            return;
        }
        // Liquid glass band: a dark tint that lets the wallpaper through, a sheen falling from the top
        // and a rim that is bright where the light would catch it.
        c.drawRoundRect(rect, radius, radius, band);
        if (sheenShader == null || shaderTop != rect.top || shaderBottom != rect.bottom) {
            shaderTop = rect.top;
            shaderBottom = rect.bottom;
            sheenShader = new LinearGradient(0, rect.top, 0, rect.top + rect.height() * 0.6f,
                    0x1CFFFFFF, 0x05FFFFFF, Shader.TileMode.CLAMP);
            rimShader = new LinearGradient(0, rect.top, 0, rect.bottom,
                    0x66FFFFFF, 0x1AFFFFFF, Shader.TileMode.CLAMP);
            shadeShader = new LinearGradient(0, rect.bottom - 12 * density, 0, rect.bottom,
                    0x00FFFFFF, 0x40000000, Shader.TileMode.CLAMP);
        }
        sheen.setShader(sheenShader);
        c.drawRoundRect(rect, radius, radius, sheen);
        edge.setShader(rimShader);
        c.drawRoundRect(rect, radius, radius, edge);
        float inset = edge.getStrokeWidth() / 2f + density;
        RectF inner = new RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
        shade.setShader(shadeShader);
        c.drawRoundRect(inner, Math.max(0, radius - inset), Math.max(0, radius - inset), shade);
        edge.setShader(null);
        sheen.setShader(null);
        shade.setShader(null);
    }
}
