package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WallpaperSizeTest {
    @Test public void economyFourKDecodesInto720pBudget() {
        assertEquals(2,WallpaperSize.economySampleSize(3840,2160,1280,720));
        assertArrayEquals(new int[]{1920,1280},WallpaperSize.fitScale(1920,1080,1280,720));
    }
    @Test public void economyPortraitAndPanoramaBoundBothDimensions() {
        for(int[] shape:new int[][]{{1400,6000},{6000,1400},{3840,2160},{4032,2000},{2000,4032}}){
            int sample=WallpaperSize.economySampleSize(shape[0],shape[1],1280,720);int width=shape[0]/sample,height=shape[1]/sample;
            assertTrue(width<=2560&&height<=1440);
            int[] scale=WallpaperSize.fitScale(width,height,1280,720);double ratio=scale==null?1:scale[1]/(double)scale[0];
            assertTrue(width*ratio<=1280.01);assertTrue(height*ratio<=720.01);
        }
    }
    @Test public void economyDoesNotEnlargeSmallSources() {
        assertEquals(1,WallpaperSize.economySampleSize(640,360,1280,720));assertNull(WallpaperSize.fitScale(640,360,1280,720));
    }
    @Test public void veryWidePictureIsRefused() {
        assertFalse(WallpaperSize.accepted(65535, 2159));
    }

    @Test public void fourKPictureIsAccepted() {
        assertTrue(WallpaperSize.accepted(3840, 2160));
        assertTrue(WallpaperSize.accepted(1920, 1080));
    }

    @Test public void unreadablePictureIsRefused() {
        assertFalse(WallpaperSize.accepted(-1, -1));
        assertFalse(WallpaperSize.accepted(0, 1080));
    }

    @Test public void fourKOn1080pSamplesByTwo() {
        assertEquals(2, WallpaperSize.sampleSize(3840, 2160, 1920, 1080));
        assertNull(WallpaperSize.coverScale(1920, 1080, 1920, 1080));
    }

    @Test public void photoBetweenSampleSizesIsScaledToTheScreen() {
        // 3000x2000 keeps sample size 1; the cover is limited by the width, so it decodes 1920 wide.
        assertEquals(1, WallpaperSize.sampleSize(3000, 2000, 1920, 1080));
        assertArrayEquals(new int[]{3000, 1920}, WallpaperSize.coverScale(3000, 2000, 1920, 1080));
    }

    @Test public void widePictureIsScaledByItsHeight() {
        assertArrayEquals(new int[]{2000, 1080}, WallpaperSize.coverScale(4000, 2000, 1920, 1080));
    }

    @Test public void smallPictureIsNotScaled() {
        assertEquals(1, WallpaperSize.sampleSize(1280, 720, 1920, 1080));
        assertNull(WallpaperSize.coverScale(1280, 720, 1920, 1080));
    }

    @Test
    public void aPhoneSizedPhotoIsAcceptedOnceSampledDown() {
        int s = WallpaperSize.sampleSize(4032, 3024, 1920, 1080);
        org.junit.Assert.assertTrue(WallpaperSize.accepted(4032 / s, 3024 / s));
        int t = WallpaperSize.sampleSize(65535, 2159, 1920, 1080);
        org.junit.Assert.assertFalse(WallpaperSize.accepted(65535 / t, 2159 / t));
    }
}
