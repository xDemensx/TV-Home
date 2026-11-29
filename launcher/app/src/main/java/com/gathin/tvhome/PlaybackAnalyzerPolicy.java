package com.gathin.tvhome;

/** Native effect lifetime follows audio evidence, never UI visibility. */
final class PlaybackAnalyzerPolicy {
    enum MediaState { PLAYING, TRANSITIONING, STOPPED, UNKNOWN }
    static final long STOP_DELAY_MS=2000;
    private long quietSince=-1;
    boolean confirmedStop(long now,MediaState state,boolean audioKnown,boolean musicActive){
        if(state!=MediaState.STOPPED||!audioKnown||musicActive){quietSince=-1;return false;}
        if(quietSince<0)quietSince=now;
        return now-quietSince>=STOP_DELAY_MS;
    }
    long remainingStopDelay(long now){return quietSince<0?-1:Math.max(0,STOP_DELAY_MS-(now-quietSince));}
}
