package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class WallpaperFrameKeyTest {
    @Test public void a720pViewportSeparatesNormal1080pDecodeFromEconomy720pDecode() {
        // With a 4K source, normal mode samples to 1920x1080 even on a 1280x720 viewport.
        assertEquals(2, WallpaperSize.sampleSize(3840, 2160, 1280, 720));
        assertArrayEquals(new int[]{1920, 1280}, WallpaperSize.fitScale(1920, 1080, 1280, 720));
        assertNotEquals(WallpaperFrameKey.of("asset:01.webp", false, 1280, 720),
                WallpaperFrameKey.of("asset:01.webp", true, 1280, 720));
    }

    @Test public void savedFrameIdentityIncludesSourceAndBothViewportDimensions() {
        String original = WallpaperFrameKey.of("remote:a", false, 1280, 720);
        assertNotEquals(original, WallpaperFrameKey.of("remote:b", false, 1280, 720));
        assertNotEquals(original, WallpaperFrameKey.of("remote:a", false, 1280, 800));
        assertNotEquals(original, WallpaperFrameKey.of("remote:a", false, 1920, 720));
        assertEquals(original, WallpaperFrameKey.of("remote:a", false, 1280, 720));
    }
}
