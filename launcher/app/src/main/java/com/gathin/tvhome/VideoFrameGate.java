package com.gathin.tvhome;

/** Session and surface identity for asynchronous frame copies and cover reveals. */
final class VideoFrameGate {
    static final class Copy {
        final long generation, surfaceEpoch, sequence;
        private Copy(long generation, long surfaceEpoch, long sequence) {
            this.generation = generation;
            this.surfaceEpoch = surfaceEpoch;
            this.sequence = sequence;
        }
    }

    private long generation, surfaceEpoch, copySequence;
    private boolean open, seekPending, started, renderSignalSeen;
    private boolean copyPending, revealPending, revealed;

    long begin(long surfaceEpoch) {
        this.surfaceEpoch = surfaceEpoch;
        reset();
        open = true;
        return ++generation;
    }

    void invalidate() {
        open = false;
        generation++;
        reset();
    }

    private void reset() {
        seekPending = started = renderSignalSeen = false;
        copyPending = revealPending = revealed = false;
    }

    private boolean current(long generation) {
        return open && this.generation == generation;
    }

    boolean current(long generation, long surfaceEpoch) {
        return current(generation) && this.surfaceEpoch == surfaceEpoch;
    }

    void seeking(long generation) {
        if (current(generation)) seekPending = true;
    }

    boolean start(long generation) {
        if (!current(generation)) return false;
        started = true;
        seekPending = false;
        return true;
    }

    void renderingStarted(long generation) {
        if (current(generation)) renderSignalSeen = true;
    }

    boolean mayCopy(long generation) {
        return current(generation) && started && !seekPending && renderSignalSeen
            && !copyPending && !revealPending && !revealed;
    }

    Copy requestCopy(long generation, long surfaceEpoch) {
        if (!current(generation, surfaceEpoch) || !mayCopy(generation)) return null;
        copyPending = true;
        return new Copy(generation, surfaceEpoch, ++copySequence);
    }

    private boolean current(Copy copy) {
        return copy != null && current(copy.generation, copy.surfaceEpoch)
            && copy.sequence == copySequence;
    }

    boolean finishCopy(Copy copy) {
        if (!current(copy) || !copyPending) return false;
        copyPending = false;
        return true;
    }

    boolean beginReveal(Copy copy) {
        if (!current(copy) || copyPending || !started || !renderSignalSeen
                || seekPending || revealed || revealPending) return false;
        revealPending = true;
        return true;
    }

    boolean mayReveal(Copy copy) { return current(copy) && revealPending; }

    boolean revealed(Copy copy) {
        if (!mayReveal(copy)) return false;
        revealPending = false;
        revealed = true;
        return true;
    }

    boolean isRevealed() { return revealed; }
}
