package com.gathin.tvhome;

/** Equal viewports can use different decode policies; those bitmaps must never share a cache entry. */
final class WallpaperFrameKey {
    static String of(String source, boolean economy, int width, int height) {
        return source + ":" + (economy ? "economy" : "normal") + ":" + height + ":" + width;
    }
}
