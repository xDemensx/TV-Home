package com.gathin.tvhome;

/** One explicit Play may authorize one brief Home return; every later navigation invalidates it. */
final class HomeReturnPolicy {
    static final long TTL_MS = 4000;
    private long generation, deadline;
    private boolean armed, pending;
    private long arms, consumed, canceled, expired, returned;

    static boolean controllerPlay(int action, boolean hasController, boolean hasTrack, boolean playing) {
        return action == 1 && hasController && hasTrack && !playing;
    }

    synchronized boolean arm(boolean acceptedControllerPlay, boolean homeReady, long now) {
        cancel();
        if (!acceptedControllerPlay || !homeReady) return false;
        generation++; deadline = now + TTL_MS; armed = true; arms++;
        return true;
    }

    synchronized long consume(long now) {
        expire(now);
        if (!armed) return -1;
        armed = false; pending = true; consumed++;
        return generation;
    }

    synchronized boolean complete(long ticket, long now) {
        expire(now);
        if (!pending || ticket != generation) return false;
        pending = false; returned++;
        return true;
    }

    synchronized boolean cancel() {
        if (!armed && !pending) return false;
        generation++; armed = false; pending = false; canceled++;
        return true;
    }

    synchronized boolean expire(long now) {
        if ((!armed && !pending) || now < deadline) return false;
        generation++; armed = false; pending = false; expired++;
        return true;
    }

    synchronized String diagnostics() {
        return "armed=" + arms + " consumed=" + consumed + " canceled=" + canceled
            + " expired=" + expired + " returned=" + returned + " pendingArm=" + armed + " pendingReturn=" + pending;
    }
}
