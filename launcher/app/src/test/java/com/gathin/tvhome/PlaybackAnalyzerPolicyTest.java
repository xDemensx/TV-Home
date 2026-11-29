package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.gathin.tvhome.PlaybackAnalyzerPolicy.MediaState.*;

public class PlaybackAnalyzerPolicyTest {
    @Test public void actualPauseRequiresTwoSecondsOfVerifiedSilence(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(100,STOPPED,true,false));
        assertFalse(policy.confirmedStop(2099,STOPPED,true,false));
        assertTrue(policy.confirmedStop(2100,STOPPED,true,false));
    }
    @Test public void emptySessionGapFollowedByPlayingCancelsStop(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(100,STOPPED,true,false));
        assertFalse(policy.confirmedStop(1500,PLAYING,true,false));
        assertFalse(policy.confirmedStop(3000,STOPPED,true,false));
        assertFalse(policy.confirmedStop(4999,STOPPED,true,false));
        assertTrue(policy.confirmedStop(5000,STOPPED,true,false));
    }
    @Test public void mediaPlayingRetainsEffectEvenIfMusicActiveLags(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        for(long now=0;now<=10000;now+=1000)assertFalse(policy.confirmedStop(now,PLAYING,true,false));
        assertEquals(-1,policy.remainingStopDelay(10000));
    }
    @Test public void musicActiveGuardsAgainstStalePausedSession(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(0,STOPPED,true,false));
        assertFalse(policy.confirmedStop(2000,STOPPED,true,true));
        assertFalse(policy.confirmedStop(3000,STOPPED,true,false));
        assertTrue(policy.confirmedStop(5000,STOPPED,true,false));
    }
    @Test public void unknownSessionAccessCancelsQuietEvidence(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(0,STOPPED,true,false));
        assertFalse(policy.confirmedStop(2000,UNKNOWN,true,false));
        assertFalse(policy.confirmedStop(3000,STOPPED,true,false));
        assertTrue(policy.confirmedStop(5000,STOPPED,true,false));
    }
    @Test public void unavailableAudioStateIsNotVerifiedSilence(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(0,STOPPED,true,false));
        assertFalse(policy.confirmedStop(2000,STOPPED,false,false));
        assertFalse(policy.confirmedStop(3000,STOPPED,true,false));
        assertTrue(policy.confirmedStop(5000,STOPPED,true,false));
    }
    @Test public void bufferingAndSkippingRetainAcrossLongGaps(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(0,STOPPED,true,false));
        assertFalse(policy.confirmedStop(2000,TRANSITIONING,true,false));
        assertFalse(policy.confirmedStop(60000,TRANSITIONING,true,false));
        assertFalse(policy.confirmedStop(61000,STOPPED,true,false));
        assertTrue(policy.confirmedStop(63000,STOPPED,true,false));
    }
    @Test public void playingAtFinalVerificationPreventsRelease(){
        PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
        assertFalse(policy.confirmedStop(0,STOPPED,true,false));
        assertEquals(1000,policy.remainingStopDelay(1000));
        assertFalse(policy.confirmedStop(2000,PLAYING,true,true));
        assertEquals(-1,policy.remainingStopDelay(2000));
    }
}
