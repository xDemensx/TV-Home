package com.gathin.tvhome;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class MediaSourcePolicyTest {
    private static MediaSourcePolicy.Candidate source(String pkg, String token, boolean playing, long at) {
        return new MediaSourcePolicy.Candidate(pkg, token, playing, at);
    }
    @Test public void manualSourceCannotBeReplacedByAnotherPlayingApp() {
        assertEquals(1, MediaSourcePolicy.choose("app.music", "", Arrays.asList(
            source("app.video", "video", true, 100), source("app.music", "music", false, 50))));
    }
    @Test public void autoChoosesPlayingBeforeMoreRecentlyPausedSource() {
        assertEquals(1, MediaSourcePolicy.choose("", "paused", Arrays.asList(
            source("app.music", "paused", false, 200), source("app.video", "playing", true, 100))));
    }
    @Test public void autoUsesAndroidPriorityOrderAmongPlayingSources() {
        assertEquals(0, MediaSourcePolicy.choose("", "second", Arrays.asList(
            source("app.first", "first", true, 100), source("app.second", "second", true, 300))));
    }
    @Test public void pausedFallbackIsLatestAndStableOnTies() {
        assertEquals(1, MediaSourcePolicy.choose("", "last", Arrays.asList(
            source("app.old", "old", false, 50), source("app.last", "last", false, 100))));
        assertEquals(1, MediaSourcePolicy.choose("", "last", Arrays.asList(
            source("app.other", "other", false, 100), source("app.last", "last", false, 100))));
    }
    @Test public void unlistedRetainedPausedSourceWinsOnlyUntilANewerSourceAppears() {
        assertEquals(1, MediaSourcePolicy.choose("", "retained", Arrays.asList(
            source("app.old", "old", false, 50), source("app.last", "retained", false, 100))));
        assertEquals(0, MediaSourcePolicy.choose("", "retained", Arrays.asList(
            source("app.new", "new", false, 150), source("app.last", "retained", false, 100))));
        assertEquals(0, MediaSourcePolicy.choose("", "retained", Arrays.asList(
            source("app.playing", "playing", true, 50), source("app.last", "retained", false, 100))));
    }
    @Test public void missingSelectedSourceDoesNotAuthorizeOtherController() {
        assertEquals(-1, MediaSourcePolicy.choose("app.music", "", Collections.singletonList(source("app.video", "video", true, 100))));
    }
    @Test public void ownApplicationIsNeverAMediaSource() {
        assertFalse(MediaSourcePolicy.accepts("", "org.tvhome.launcher", "org.tvhome.launcher"));
        assertFalse(MediaSourcePolicy.accepts("", "", "org.tvhome.launcher"));
        assertTrue(MediaSourcePolicy.accepts("", "app.music", "org.tvhome.launcher"));
    }
    @Test public void manualSwitchInvalidatesAlreadyQueuedBrowserReply() {
        assertTrue(MediaSourcePolicy.requestMatches("app.music", "app.music", "home.app", 5, 5));
        assertFalse(MediaSourcePolicy.requestMatches("app.music", "app.music", "home.app", 4, 5));
        assertFalse(MediaSourcePolicy.requestMatches("app.video", "app.music", "home.app", 5, 5));
    }
    @Test public void asyncDiskRestoreMustMatchPreferenceEpochAndPackage() {
        assertTrue(MediaSourcePolicy.restoreAllowed("app.music", "app.music", "app.music", "home.app", 0, 0, false));
        assertFalse(MediaSourcePolicy.restoreAllowed("app.music", "app.video", "app.music", "home.app", 0, 1, false));
        assertFalse(MediaSourcePolicy.restoreAllowed("", "", "app.music", "home.app", 0, 1, false));
        assertFalse(MediaSourcePolicy.restoreAllowed("", "", "app.music", "home.app", 0, 0, true));
    }
    @Test public void identicalMediaIdsInDifferentAppsNeverShareTrackIdentityOrCover() {
        String first = MediaTrackPolicy.trackKey("app.first", "track1", "Title", "Artist", "Album", 1000);
        String second = MediaTrackPolicy.trackKey("app.second", "track1", "Title", "Artist", "Album", 1000);
        assertNotEquals(first, second);
        assertFalse(MediaTrackPolicy.keepCover(first, second, "https://example.com/image", "https://example.com/image"));
    }
    @Test public void manualNavigationCancelsPendingPlayEvenThoughSourceHasNotChanged() {
        assertTrue(MediaSourcePolicy.pendingPlayMatches(7, 7, true, "app.music", "app.music", "home.app", 3, 3));
        // Navigation disconnects the browser and advances its generation, not the selected source.
        assertFalse(MediaSourcePolicy.pendingPlayMatches(7, 8, false, "app.music", "app.music", "home.app", 3, 3));
        // A new browser for the same source must not make the old callback current again.
        assertFalse(MediaSourcePolicy.pendingPlayMatches(7, 9, true, "app.music", "app.music", "home.app", 3, 3));
    }
    @Test public void completedOrDisconnectedBrowserCannotLaunchADeferredFallback() {
        assertFalse(MediaSourcePolicy.pendingPlayMatches(7, 7, false, "", "app.music", "home.app", 3, 3));
        assertFalse(MediaSourcePolicy.pendingPlayMatches(7, 7, true, "app.video", "app.music", "home.app", 3, 4));
    }

}
