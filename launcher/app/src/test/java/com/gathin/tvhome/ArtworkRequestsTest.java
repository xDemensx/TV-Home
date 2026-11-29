package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkRequestsTest {
    private final ArtworkRequests requests = new ArtworkRequests();

    @Test public void transientFailureRetriesTheSameCoverAfterFiveSeconds() {
        long first = requests.begin("cover", 100);
        assertTrue(first >= 0);
        assertTrue(requests.complete(first, "cover", false, 300));
        assertEquals(-1, requests.begin("cover", 5_299));
        long retry = requests.begin("cover", 5_300);
        assertTrue(retry >= 0);
        assertNotEquals(first, retry);
        assertTrue(requests.complete(retry, "cover", true, 5_400));
        assertEquals(-1, requests.begin("cover", 99_000));
    }

    @Test public void failuresBackOffToSixtySecondsWithoutGrowingBeyondTheCap() {
        long now = 0;
        long[] expected = {5_000, 15_000, 30_000, 60_000, 60_000, 60_000};
        for (long delay : expected) {
            long token = requests.begin("cover", now);
            assertTrue(token >= 0);
            assertTrue(requests.complete(token, "cover", false, now));
            assertEquals(-1, requests.begin("cover", now + delay - 1));
            now += delay;
        }
        assertTrue(requests.begin("cover", now) >= 0);
    }

    @Test public void frequentRefreshesDoNotDuplicateAnOutstandingRequest() {
        long token = requests.begin("cover", 0);
        for (long now = 0; now <= 120_000; now += 1_000) {
            assertEquals(-1, requests.begin("cover", now));
        }
        assertTrue(requests.complete(token, "cover", true, 120_001));
    }

    @Test public void successfulCoverDoesNotReloadAfterRefreshOrSuspension() {
        long token = requests.begin("cover", 0);
        assertTrue(requests.complete(token, "cover", true, 100));
        assertEquals(-1, requests.begin("cover", 200));
        requests.suspend();
        assertEquals(-1, requests.begin("cover", 10_000_000));
    }

    @Test public void switchingCoversRejectsTheOldCompletion() {
        long old = requests.begin("old", 0);
        long current = requests.begin("current", 100);
        assertFalse(requests.complete(old, "old", true, 200));
        assertEquals(-1, requests.begin("current", 300));
        assertTrue(requests.complete(current, "current", true, 400));
        assertEquals(-1, requests.begin("current", 500));
    }

    @Test public void returningToTheSameCoverCannotAcceptItsEarlierRequest() {
        long firstA = requests.begin("A", 0);
        long b = requests.begin("B", 100);
        long secondA = requests.begin("A", 200);
        assertNotEquals(firstA, secondA);
        assertFalse(requests.complete(firstA, "A", true, 300));
        assertFalse(requests.complete(b, "B", true, 400));
        assertEquals(-1, requests.begin("A", 500));
        assertTrue(requests.complete(secondA, "A", true, 600));
    }

    @Test public void suspensionRejectsThePendingResultAndAllowsImmediateRestart() {
        long old = requests.begin("cover", 0);
        requests.suspend();
        assertFalse(requests.complete(old, "cover", true, 100));
        long current = requests.begin("cover", 100);
        assertTrue(current >= 0);
        assertNotEquals(old, current);
        assertFalse(requests.complete(old, "cover", false, 200));
        assertTrue(requests.complete(current, "cover", true, 300));
    }

    @Test public void hidingDoesNotBypassOrRestartTheExistingFailureCooldown() {
        long token = requests.begin("cover", 0);
        assertTrue(requests.complete(token, "cover", false, 100));
        requests.suspend();
        assertEquals(-1, requests.begin("cover", 1_000));
        requests.suspend();
        assertEquals(-1, requests.begin("cover", 5_099));
        assertTrue(requests.begin("cover", 5_100) >= 0);
    }

    @Test public void anotherCoverDoesNotInheritTheFailedCoversCooldown() {
        long old = requests.begin("old", 0);
        assertTrue(requests.complete(old, "old", false, 100));
        long current = requests.begin("current", 101);
        assertTrue(current >= 0);
        assertTrue(requests.complete(current, "current", false, 102));
        assertEquals(-1, requests.begin("current", 5_101));
        assertTrue(requests.begin("current", 5_102) >= 0);
    }

    @Test public void clearingMetadataInvalidatesPendingWorkEvenIfItsCoverReturns() {
        long old = requests.begin("cover", 0);
        assertEquals(-1, requests.begin("", 100));
        assertFalse(requests.complete(old, "cover", true, 200));
        assertEquals(-1, requests.begin(null, 300));
        long current = requests.begin("cover", 400);
        assertTrue(current >= 0);
        assertFalse(requests.complete(old, "cover", true, 500));
        assertTrue(requests.complete(current, "cover", true, 600));
    }

    @Test public void wrongKeyAndDuplicateCompletionsCannotChangeTheCurrentResult() {
        long token = requests.begin("cover", 0);
        assertFalse(requests.complete(token, "another", true, 100));
        assertEquals(-1, requests.begin("cover", 200));
        assertTrue(requests.complete(token, "cover", true, 300));
        assertFalse(requests.complete(token, "cover", false, 400));
        assertEquals(-1, requests.begin("cover", 10_000_000));
    }

    @Test public void selectingEmptyWhileSuspendedAllowsAFormerlyLoadedCoverToReload() {
        long first = requests.begin("cover", 0);
        assertTrue(requests.complete(first, "cover", true, 100));
        requests.suspend();
        requests.select("");
        // The view was hidden and its bitmap may have been evicted from the shared cache.
        requests.select("cover");
        long reload = requests.begin("cover", 200);
        assertTrue(reload >= 0);
        assertNotEquals(first, reload);
        assertTrue(requests.complete(reload, "cover", true, 300));
    }

    @Test public void selectingUnchangedMetadataDoesNotResetRequestsOrRetryDeadlines() {
        long token = requests.begin("cover", 0);
        requests.select("cover");
        assertEquals(-1, requests.begin("cover", 100));
        assertTrue(requests.complete(token, "cover", false, 200));
        requests.select("cover");
        assertEquals(-1, requests.begin("cover", 5_199));
        assertTrue(requests.begin("cover", 5_200) >= 0);
    }
}
