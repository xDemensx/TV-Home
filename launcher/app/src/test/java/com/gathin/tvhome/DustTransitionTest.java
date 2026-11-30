package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class DustTransitionTest {
    @Test public void sweepStartsWithTheEntireOldImageAndEndsOutsideTheScreen() {
        DustTransition field = new DustTransition();
        for (int seed = 0; seed < 100; seed++) {
            field.prepare(seed);
            for (int row = 0; row <= 100; row++) {
                float y = row / 100f;
                assertTrue(field.edge(y, 0) < 0);
                assertTrue(field.edge(y, 1) > 1);
            }
        }
    }

    @Test public void particlesAreBoundedAndStartWhenTheWaveReachesTheirSample() {
        DustTransition field = new DustTransition();
        for (int seed = 0; seed < 30; seed++) {
            field.prepare(seed);
            assertTrue(field.x.length <= 192);
            for (int i = 0; i < field.x.length; i++) {
                assertTrue(field.x[i] > 0 && field.x[i] < 1);
                assertTrue(field.y[i] > 0 && field.y[i] < 1);
                assertEquals(field.x[i], field.edge(field.y[i], field.birth[i]), .00001f);
                assertTrue(field.age(i, 0) < 0);
                assertTrue(field.age(i, 1) >= .99999f);
                assertTrue(field.life[i] > 0 && field.birth[i] + field.life[i] <= 1f);
                assertTrue(field.size[i] > 0 && field.size[i] < .007f);
            }
        }
    }

    @Test public void elapsedTimeClampsAtBothEndsIncludingAStalledUiThread() {
        assertEquals(0f, DustTransition.progress(-10), 0);
        assertEquals(0f, DustTransition.progress(0), 0);
        assertEquals(.5f, DustTransition.progress(DustTransition.DURATION_MS / 2), .00001f);
        assertEquals(1f, DustTransition.progress(DustTransition.DURATION_MS), 0);
        assertEquals(1f, DustTransition.progress(Long.MAX_VALUE), 0);
        assertTrue(DustTransition.DURATION_MS <= 1500);
        assertTrue(DustTransition.FRAME_MS >= 50);
    }
}
