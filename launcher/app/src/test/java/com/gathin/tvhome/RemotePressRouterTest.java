package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class RemotePressRouterTest {
    private final RemotePressRouter router = new RemotePressRouter();
    private RemotePressRouter.Decision event(int action, int repeat, boolean canceled,
                                            String rule, String target) {
        return router.handle(action, 7, 188, 490, 100, 200, repeat, canceled, rule, target);
    }

    @Test public void launchesOnceOnlyAfterTheMatchingRelease() {
        assertTrue(event(0, 0, false, "button", "app.one").consumed);
        assertNull(event(0, 0, false, "button", "app.one").launch);
        assertEquals("app.one", event(1, 0, false, "button", "app.one").launch);
        assertNull(event(1, 0, false, "button", "app.one").launch);
    }

    @Test public void heldButtonConsumesRepeatsWithoutLaunchingAgain() {
        assertNull(event(0, 0, false, "button", "app.one").launch);
        for (int i = 1; i < 8; i++) {
            RemotePressRouter.Decision repeat = event(0, i, false, "button", "app.one");
            assertTrue(repeat.consumed); assertNull(repeat.launch);
        }
        assertEquals("app.one", event(1, 0, false, "button", "app.one").launch);
    }

    @Test public void repeatWithoutOriginalDownPassesThroughWithoutInventingAPress() {
        assertFalse(event(0, 3, false, "button", "app.one").consumed);
        RemotePressRouter.Decision release = event(1, 0, false, "button", "app.one");
        assertFalse(release.consumed); assertNull(release.launch);
    }

    @Test public void canceledReleaseIsConsumedButNeverLaunches() {
        event(0, 0, false, "button", "app.one");
        RemotePressRouter.Decision release = event(1, 0, true, "button", "app.one");
        assertTrue(release.consumed); assertNull(release.launch);
    }

    @Test public void clearingAssignmentDuringHoldDoesNotLeakTheRelease() {
        event(0, 0, false, "button", "app.one");
        RemotePressRouter.Decision release = event(1, 0, false, null, null);
        assertTrue(release.consumed); assertNull(release.launch);
        assertFalse(router.handle(0, 7, 188, 490, 400, 400, 0, false, null, null).consumed);
    }

    @Test public void changingAssignmentDuringHoldDoesNotLaunchTheNewApp() {
        event(0, 0, false, "button", "app.one");
        RemotePressRouter.Decision release = event(1, 0, false, "button", "app.two");
        assertTrue(release.consumed); assertNull(release.launch);
    }

    @Test public void anotherDeviceCannotCompleteTheOwnedStroke() {
        event(0, 0, false, "button", "app.one");
        assertNull(router.handle(1, 8, 188, 490, 100, 200, 0, false, "button", "app.one").launch);
        assertEquals("app.one", event(1, 0, false, "button", "app.one").launch);
    }

    @Test public void scanAndDownTimeArePartOfStrokeIdentity() {
        event(0, 0, false, "button", "app.one");
        assertNull(router.handle(1, 7, 188, 491, 100, 200, 0, false, "button", "app.one").launch);
        assertNull(router.handle(1, 7, 188, 490, 101, 200, 0, false, "button", "app.one").launch);
        assertEquals("app.one", event(1, 0, false, "button", "app.one").launch);
    }

    @Test public void captureCompletionAlsoAbsorbsDuplicateServiceRelease() {
        event(0, 0, false, "capture:1", "capture:1");
        assertEquals("capture:1", event(1, 0, false, "capture:1", "capture:1").launch);
        RemotePressRouter.Decision duplicate = event(1, 0, false, null, null);
        assertTrue(duplicate.consumed); assertNull(duplicate.launch);
    }

    @Test public void aDelayedDuplicateServiceCycleCannotLaunchAgain() {
        event(0, 0, false, "button", "app.one");
        assertEquals("app.one", event(1, 0, false, "button", "app.one").launch);
        assertTrue(event(0, 0, false, "button", "app.one").consumed);
        assertNull(event(1, 0, false, "button", "app.one").launch);
    }

    @Test public void assignmentAddedAfterNativeDownDoesNotConsumeItsRelease() {
        assertFalse(event(0, 0, false, null, null).consumed);
        assertFalse(event(0, 1, false, "button", "app.one").consumed);
        RemotePressRouter.Decision release = event(1, 0, false, "button", "app.one");
        assertFalse(release.consumed); assertNull(release.launch);
    }

    @Test public void aNewPhysicalPressWithANewDownTimeCanLaunchAgain() {
        event(0, 0, false, "button", "app.one");
        assertEquals("app.one", event(1, 0, false, "button", "app.one").launch);
        assertTrue(router.handle(0, 7, 188, 490, 400, 400, 0, false, "button", "app.one").consumed);
        assertEquals("app.one", router.handle(1, 7, 188, 490, 400, 500, 0, false, "button", "app.one").launch);
    }

    @Test public void interruptClearsOwnedPressesAndOldReleaseCannotLaunch() {
        event(0, 0, false, "button", "app.one"); router.clear();
        assertNull(event(1, 0, false, "button", "app.one").launch);
    }

    @Test public void unassignedAndMultipleActionsPassThrough() {
        assertFalse(event(0, 0, false, null, null).consumed);
        assertFalse(event(1, 0, false, null, null).consumed);
        assertFalse(event(2, 0, false, "button", "app.one").consumed);
    }
}
