package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class HomeReturnPolicyTest {
    @Test public void onlyExplicitPlayWithRetainedControllerKnownTrackAndPausedSnapshotQualifies() {
        assertTrue(HomeReturnPolicy.controllerPlay(1, true, true, false));
        assertFalse(HomeReturnPolicy.controllerPlay(0, true, true, false));
        assertFalse(HomeReturnPolicy.controllerPlay(2, true, true, false));
        assertFalse(HomeReturnPolicy.controllerPlay(1, false, true, false));
        assertFalse(HomeReturnPolicy.controllerPlay(1, true, false, false));
        assertFalse(HomeReturnPolicy.controllerPlay(1, true, true, true));
        // Active membership is deliberately irrelevant: ordinary active-paused Play qualifies too.
    }

    @Test public void noReturnExistsWithoutAcceptedExplicitPlay() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        assertEquals(-1, policy.consume(10));
        assertFalse(policy.complete(0, 10));
        assertFalse(policy.arm(false, true, 10));
        assertEquals(-1, policy.consume(20));
    }

    @Test public void unfocusedOrNotResumedHomeCannotArm() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        assertFalse(policy.arm(true, false, 10));
        assertEquals(-1, policy.consume(20));
    }

    @Test public void onePauseMayReturnHomeOnlyOnce() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        assertTrue(policy.arm(true, true, 10));
        long ticket = policy.consume(20);
        assertTrue(ticket >= 0);
        assertEquals(-1, policy.consume(21));
        assertTrue(policy.complete(ticket, 22));
        assertFalse(policy.complete(ticket, 23));
        assertEquals(-1, policy.consume(24));
    }

    @Test public void inputBeforePauseCancelsTheReturn() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        assertTrue(policy.cancel());
        assertEquals(-1, policy.consume(20));
    }

    @Test public void inputAfterPauseInvalidatesAnAlreadyPostedReturn() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        long posted = policy.consume(20);
        assertTrue(policy.cancel());
        assertFalse(policy.complete(posted, 21));
    }

    @Test public void oldPostedReturnCannotConsumeANewerPlayGuard() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        long old = policy.consume(20);
        policy.arm(true, true, 30);
        long current = policy.consume(40);
        assertFalse(policy.complete(old, 41));
        assertTrue(policy.complete(current, 42));
    }

    @Test public void deadlineExpiresBeforeOrAtPause() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        assertEquals(-1, policy.consume(10 + HomeReturnPolicy.TTL_MS));
        assertTrue(policy.diagnostics().contains("expired=1"));
    }

    @Test public void deadlineAlsoExpiresAnAlreadyPostedReturn() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        long posted = policy.consume(20);
        assertFalse(policy.complete(posted, 10 + HomeReturnPolicy.TTL_MS));
        assertTrue(policy.diagnostics().contains("expired=1"));
    }

    @Test public void measuredSpotifyLaunchAtTwoSecondsFitsWithinFourSecondDeadline() {
        assertEquals(4_000, HomeReturnPolicy.TTL_MS);
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        long posted = policy.consume(10 + 2_075);
        assertTrue(posted >= 0);
        assertTrue(policy.complete(posted, 10 + 2_138));
    }

    @Test public void returnIsAllowedJustBeforeButNeverAtFourSecondBoundary() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        long posted = policy.consume(10 + HomeReturnPolicy.TTL_MS - 2);
        assertTrue(policy.complete(posted, 10 + HomeReturnPolicy.TTL_MS - 1));
        policy.arm(true, true, 10_000);
        posted = policy.consume(10_000 + HomeReturnPolicy.TTL_MS - 1);
        assertFalse(policy.complete(posted, 10_000 + HomeReturnPolicy.TTL_MS));
    }

    @Test public void unrelatedPausesCannotRearmAfterCancelOrTimeout() {
        HomeReturnPolicy policy = new HomeReturnPolicy();
        policy.arm(true, true, 10);
        policy.cancel();
        assertEquals(-1, policy.consume(20));
        policy.arm(true, true, 30);
        assertTrue(policy.expire(30 + HomeReturnPolicy.TTL_MS));
        assertEquals(-1, policy.consume(90_000));
    }
}
