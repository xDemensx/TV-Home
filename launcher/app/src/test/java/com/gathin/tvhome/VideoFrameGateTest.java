package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class VideoFrameGateTest {
    private static long ready(VideoFrameGate gate, long surfaceEpoch) {
        long generation = gate.begin(surfaceEpoch);
        assertTrue(gate.start(generation));
        gate.renderingStarted(generation);
        return generation;
    }

    @Test public void renderingInfoBeforeSeekAndStartIsRetainedWithoutOpeningTheCover() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = gate.begin(7);
        gate.renderingStarted(generation);
        gate.seeking(generation);
        assertFalse(gate.mayCopy(generation));
        assertNull(gate.requestCopy(generation, 7));
        assertTrue(gate.start(generation));
        assertTrue(gate.mayCopy(generation));
        assertNotNull(gate.requestCopy(generation, 7));
        assertFalse(gate.isRevealed());
    }

    @Test public void startAloneDoesNotTreatAnEmptySurfaceAsAFrame() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = gate.begin(7);
        assertTrue(gate.start(generation));
        assertFalse(gate.mayCopy(generation));
        assertNull(gate.requestCopy(generation, 7));
        gate.renderingStarted(generation);
        assertTrue(gate.mayCopy(generation));
    }

    @Test public void lateRenderingSignalDuringSeekCannotCopyUntilStart() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = gate.begin(7);
        gate.seeking(generation);
        gate.renderingStarted(generation);
        assertFalse(gate.mayCopy(generation));
        assertNull(gate.requestCopy(generation, 7));
        assertTrue(gate.start(generation));
        assertTrue(gate.mayCopy(generation));
    }

    @Test public void repeatedStartPreservesPendingCopyAndSingleReveal() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(generation, 7);
        assertTrue(gate.start(generation));
        assertNull(gate.requestCopy(generation, 7));
        assertTrue(gate.finishCopy(copy));
        assertTrue(gate.beginReveal(copy));
        assertTrue(gate.start(generation));
        assertTrue(gate.mayReveal(copy));
        assertTrue(gate.revealed(copy));
        assertTrue(gate.start(generation));
        assertTrue(gate.isRevealed());
        assertFalse(gate.mayCopy(generation));
    }

    @Test public void pendingCopyPreventsParallelCaptureAndPrematureReveal() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(generation, 7);
        assertFalse(gate.mayCopy(generation));
        assertNull(gate.requestCopy(generation, 7));
        assertFalse(gate.beginReveal(copy));
        assertFalse(gate.mayReveal(copy));
        assertTrue(gate.finishCopy(copy));
        assertFalse(gate.finishCopy(copy));
        assertTrue(gate.beginReveal(copy));
    }

    @Test public void callbackAfterInvalidationCannotFinishCopyOrReveal() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(generation, 7);
        gate.invalidate();
        assertFalse(gate.current(generation, 7));
        assertFalse(gate.start(generation));
        assertFalse(gate.finishCopy(copy));
        assertFalse(gate.beginReveal(copy));
        assertFalse(gate.revealed(copy));
        assertFalse(gate.isRevealed());
    }

    @Test public void replacementSurfaceRejectsOldEpochAndItsOutstandingCopy() {
        VideoFrameGate gate = new VideoFrameGate();
        long first = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(first, 7);
        long second = ready(gate, 8);
        assertFalse(gate.current(first, 7));
        assertFalse(gate.current(second, 7));
        assertTrue(gate.current(second, 8));
        assertNull(gate.requestCopy(second, 7));
        assertFalse(gate.finishCopy(copy));
        assertFalse(gate.beginReveal(copy));
        assertNotNull(gate.requestCopy(second, 8));
    }

    @Test public void previousCaptureCannotRevealAfterAReplacementCaptureWasRequested() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = ready(gate, 7);
        VideoFrameGate.Copy first = gate.requestCopy(generation, 7);
        assertTrue(gate.finishCopy(first));
        VideoFrameGate.Copy second = gate.requestCopy(generation, 7);
        assertTrue(second.sequence > first.sequence);
        assertFalse(gate.finishCopy(first));
        assertFalse(gate.beginReveal(first));
        assertTrue(gate.finishCopy(second));
        assertTrue(gate.beginReveal(second));
        assertFalse(gate.mayReveal(first));
        assertTrue(gate.mayReveal(second));
    }

    @Test public void revealCanBeginAndFinishOnlyOnce() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(generation, 7);
        assertTrue(gate.finishCopy(copy));
        assertTrue(gate.beginReveal(copy));
        assertFalse(gate.beginReveal(copy));
        assertFalse(gate.mayCopy(generation));
        assertTrue(gate.revealed(copy));
        assertTrue(gate.isRevealed());
        assertFalse(gate.revealed(copy));
        assertFalse(gate.mayReveal(copy));
        assertFalse(gate.beginReveal(copy));
        assertNull(gate.requestCopy(generation, 7));
    }

    @Test public void fadeCompletionAfterStopCannotMarkTheVideoLive() {
        VideoFrameGate gate = new VideoFrameGate();
        long generation = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(generation, 7);
        assertTrue(gate.finishCopy(copy));
        assertTrue(gate.beginReveal(copy));
        gate.invalidate();
        assertFalse(gate.mayReveal(copy));
        assertFalse(gate.revealed(copy));
        assertFalse(gate.isRevealed());
    }

    @Test public void newSessionOnTheSameSurfaceRejectsStalePlayerEvents() {
        VideoFrameGate gate = new VideoFrameGate();
        long first = ready(gate, 7);
        long second = gate.begin(7);
        assertNotEquals(first, second);
        gate.renderingStarted(first);
        gate.seeking(first);
        assertFalse(gate.start(first));
        assertTrue(gate.start(second));
        assertFalse(gate.mayCopy(second));
        gate.renderingStarted(second);
        assertTrue(gate.mayCopy(second));
    }

    @Test public void beginningAnotherSessionClearsACompletedReveal() {
        VideoFrameGate gate = new VideoFrameGate();
        long first = ready(gate, 7);
        VideoFrameGate.Copy copy = gate.requestCopy(first, 7);
        assertTrue(gate.finishCopy(copy));
        assertTrue(gate.beginReveal(copy));
        assertTrue(gate.revealed(copy));
        long second = gate.begin(7);
        assertFalse(gate.isRevealed());
        assertFalse(gate.mayCopy(second));
        assertFalse(gate.mayReveal(copy));
        assertFalse(gate.revealed(copy));
    }
}
