package com.gathin.tvhome;
import org.junit.Test;
import static org.junit.Assert.*;

public class WeatherTimingTest {
    private static final long RECEIVED=1_000_000;
    @Test public void readingExpiresAtExactlyFifteenMinutes(){
        assertTrue(WeatherTiming.fresh(RECEIVED+899_999,RECEIVED));
        assertFalse(WeatherTiming.fresh(RECEIVED+900_000,RECEIVED));
    }
    @Test public void openingScreensDoesNotPostponeTheDeadline(){
        for(long elapsed:new long[]{0,30_000,300_000,899_999})
            assertEquals(RECEIVED+900_000,WeatherTiming.next(RECEIVED+elapsed,RECEIVED,0));
    }
    @Test public void returningWithStaleDataRefreshesImmediately(){
        long returned=RECEIVED+960_000;
        assertEquals(returned,WeatherTiming.next(returned,RECEIVED,0));
    }
    @Test public void networkFailureRetriesAfterOneMinute(){
        long failed=RECEIVED+1_000_000;
        assertEquals(failed+60_000,WeatherTiming.next(failed+59_999,RECEIVED,failed));
        assertEquals(failed+60_000,WeatherTiming.next(failed+60_000,RECEIVED,failed));
    }
    @Test public void movingClockBackCannotLeaveFutureCacheFreshForever(){
        long now=RECEIVED-100;
        assertFalse(WeatherTiming.fresh(now,RECEIVED));
        assertEquals(now,WeatherTiming.next(now,RECEIVED,RECEIVED));
    }
    @Test public void successfulReadingReplacesFailureDeadline(){
        long failed=RECEIVED+1_000_000,received=failed+500;
        assertEquals(received+900_000,WeatherTiming.next(received+1,received,failed));
    }
}
