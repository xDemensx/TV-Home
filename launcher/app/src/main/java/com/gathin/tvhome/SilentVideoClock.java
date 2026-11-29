package com.gathin.tvhome;

/** Worker-owned mapping from video presentation time to System.nanoTime(). */
final class SilentVideoClock {
    private long positionUs, anchorNs;
    private boolean running;

    void reset(long positionUs,long nowNs,boolean running){
        this.positionUs=Math.max(0,positionUs);
        anchorNs=nowNs;
        this.running=running;
    }
    void start(long nowNs){
        if(running)return;
        anchorNs=nowNs;
        running=true;
    }
    void pause(long nowNs){
        if(!running)return;
        positionUs=positionUs(nowNs);
        anchorNs=nowNs;
        running=false;
    }
    long positionUs(long nowNs){
        // Differences, rather than a zero/positive timestamp sentinel, support nanoTime's
        // arbitrary origin and signed wraparound for ordinary video-length intervals.
        return positionUs+(running?Math.max(0,nowNs-anchorNs)/1000:0);
    }
    long renderTimeNs(long ptsUs){return anchorNs+(ptsUs-positionUs)*1000;}
    boolean running(){return running;}
}
