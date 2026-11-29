package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class SilentVideoClockTest {
    @Test public void preparedSeekDoesNotAdvanceBeforeStart(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(8_000_000,1_000_000_000,false);
        assertFalse(clock.running());
        assertEquals(8_000_000,clock.positionUs(9_000_000_000L));
        clock.start(10_000_000_000L);
        assertEquals(10_000_000_000L,clock.renderTimeNs(8_000_000));
        assertEquals(8_050_000,clock.positionUs(10_050_000_000L));
    }
    @Test public void presentationTimestampsKeepSourceCadence(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(0,3_000_000_000L,true);
        assertEquals(3_066_666_000L,clock.renderTimeNs(66_666));
        assertEquals(3_400_000_000L,clock.renderTimeNs(400_000));
        assertEquals(400_000,clock.positionUs(3_400_000_000L));
    }
    @Test public void pauseFreezesPositionAndResumeExcludesPausedTime(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(0,1_000_000_000L,true);
        clock.pause(1_250_000_000L);
        assertFalse(clock.running());
        assertEquals(250_000,clock.positionUs(9_000_000_000L));
        clock.start(10_000_000_000L);
        assertTrue(clock.running());
        assertEquals(300_000,clock.positionUs(10_050_000_000L));
        assertEquals(10_150_000_000L,clock.renderTimeNs(400_000));
    }
    @Test public void repeatedStartAndPauseDoNotMoveAnchors(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(0,1_000_000_000L,true);
        clock.start(1_500_000_000L);
        assertEquals(1_750_000_000L,clock.renderTimeNs(750_000));
        clock.pause(1_800_000_000L);
        clock.pause(9_000_000_000L);
        assertEquals(800_000,clock.positionUs(10_000_000_000L));
    }
    @Test public void forwardSeekReplacesPreviousPlaybackTimeline(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(0,1_000_000_000L,true);
        clock.reset(20_000_000,3_000_000_000L,true);
        assertEquals(20_100_000,clock.positionUs(3_100_000_000L));
        assertEquals(3_200_000_000L,clock.renderTimeNs(20_200_000));
    }
    @Test public void loopResetDoesNotWaitForPreviousClipDuration(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(59_000_000,1_000_000_000L,true);
        clock.reset(0,2_000_000_000L,true);
        assertEquals(2_000_000_000L,clock.renderTimeNs(0));
        assertEquals(2_066_666_000L,clock.renderTimeNs(66_666));
        assertEquals(50_000,clock.positionUs(2_050_000_000L));
    }
    @Test public void negativeNanoTimeOriginIsValid(){
        SilentVideoClock clock=new SilentVideoClock();
        clock.reset(1_000_000,-8_000_000_000L,true);
        assertEquals(1_200_000,clock.positionUs(-7_800_000_000L));
        assertEquals(-7_500_000_000L,clock.renderTimeNs(1_500_000));
    }
    @Test public void nanoTimeSignedWrapKeepsElapsedTimeAndFrameDeadline(){
        SilentVideoClock clock=new SilentVideoClock();
        long origin=Long.MAX_VALUE-500_000;
        clock.reset(0,origin,true);
        assertEquals(1000,clock.positionUs(Long.MIN_VALUE+499_999));
        assertEquals(origin+2_000_000,clock.renderTimeNs(2000));
    }
}
