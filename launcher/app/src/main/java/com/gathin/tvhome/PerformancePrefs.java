package com.gathin.tvhome;

import android.content.Context;

/** A reversible runtime override: the user's wallpaper/effect preferences are never rewritten. */
final class PerformancePrefs {
    static final String ECONOMY = "performance_economy";
    static boolean economy(Context context) { return PhotoBackdrop.prefs(context).getBoolean(ECONOMY, false); }
    static void setEconomy(Context context, boolean enabled) {
        PhotoBackdrop.prefs(context).edit().putBoolean(ECONOMY, enabled).apply();
        clearImageCaches();
    }
    static void clearImageCaches() {
        PhotoBackdrop.invalidateCache();
        IconPacks.clearMemoryCache();
        MediaArtworkLoader.clearMemoryCache();
    }
    static long imageCacheBytes() {
        return PhotoBackdrop.cachedBytes() + IconPacks.cachedBytes() + MediaArtworkLoader.cachedBytes();
    }
}
