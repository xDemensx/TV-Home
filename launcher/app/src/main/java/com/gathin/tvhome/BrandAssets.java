package com.gathin.tvhome;
import android.content.Context;
import android.graphics.drawable.Drawable;
/** One pack for the dock, library and app preferences. */
final class BrandAssets {
    static Drawable icon(Context context,String pkg){return IconPacks.icon(context,pkg,IconPacks.selected(context));}
}
