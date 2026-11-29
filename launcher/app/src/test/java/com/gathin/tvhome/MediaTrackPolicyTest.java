package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class MediaTrackPolicyTest {
    private static final long DURATION = 180_000;

    @Test public void inactiveRawPlayingFreezesOnceAndLateCallbacksCannotReviveIt() {
        MediaTrackPolicy.Progress playing = MediaTrackPolicy.update(null, true, true,
            10_000, 1_000, 1, 2_000, DURATION, true);
        assertTrue(playing.playing);
        assertEquals(12_000, playing.at(3_000, DURATION));
        MediaTrackPolicy.Progress paused = MediaTrackPolicy.update(playing, false, true,
            80_000, 3_000, 1, 3_000, DURATION, false);
        assertFalse(paused.playing);
        assertEquals(12_000, paused.at(60_000, DURATION));
        MediaTrackPolicy.Progress late = MediaTrackPolicy.update(paused, false, true,
            150_000, 60_000, 1, 60_000, DURATION, false);
        assertFalse(late.playing);
        assertEquals(12_000, late.at(120_000, DURATION));
    }

    @Test public void ActiveMembershipAndFreshPlayingStateCanResumeProgress() {
        MediaTrackPolicy.Progress paused = MediaTrackPolicy.restored(12_000, DURATION, 1_000);
        MediaTrackPolicy.Progress resumed = MediaTrackPolicy.update(paused, true, true,
            12_000, 10_000, 1, 10_500, DURATION, false);
        assertTrue(resumed.playing);
        assertEquals(13_000, resumed.at(11_000, DURATION));
    }

    @Test public void activePausedStateUsesItsReportedSeekPosition() {
        MediaTrackPolicy.Progress playing = MediaTrackPolicy.update(null, true, true,
            10_000, 1_000, 1, 1_000, DURATION, true);
        MediaTrackPolicy.Progress paused = MediaTrackPolicy.update(playing, true, false,
            45_000, 2_000, 0, 2_000, DURATION, false);
        assertFalse(paused.playing);
        assertEquals(45_000, paused.at(90_000, DURATION));
    }

    @Test public void cachedRestoreIsAlwaysPausedAndClampsPosition() {
        MediaTrackPolicy.Progress restored = MediaTrackPolicy.restored(250_000, DURATION, 3_000);
        assertFalse(restored.playing);
        assertEquals(0, restored.speed, 0);
        assertEquals(DURATION, restored.at(600_000, DURATION));
    }

    @Test public void newTrackDoesNotInheritOldFrozenPosition() {
        MediaTrackPolicy.Progress old = MediaTrackPolicy.restored(100_000, DURATION, 1_000);
        MediaTrackPolicy.Progress next = MediaTrackPolicy.update(old, false, true,
            500, 2_000, 1, 3_000, DURATION, true);
        assertFalse(next.playing);
        assertEquals(500, next.at(20_000, DURATION));
    }

    @Test public void trueNewTrackClearsCoverWhileSameTrackMissingArtKeepsIt() {
        String old = MediaTrackPolicy.trackKey("app.music", "id1", "Song", "Artist", "Album", DURATION);
        String next = MediaTrackPolicy.trackKey("app.music", "id2", "Song", "Artist", "Album", DURATION);
        assertFalse(MediaTrackPolicy.keepCover(old, next, "cover1", ""));
        assertTrue(MediaTrackPolicy.keepCover(old, old, "cover1", ""));
        assertTrue(MediaTrackPolicy.keepCover(old, old, "cover1", "cover1"));
        assertFalse(MediaTrackPolicy.keepCover(old, old, "cover1", "cover2"));
    }

    @Test public void metadataFallbackIdentityIncludesAlbumAndAvoidsTextCollisions() {
        assertNotEquals(MediaTrackPolicy.trackKey("app.music", "", "AB", "C", "Album", DURATION),
            MediaTrackPolicy.trackKey("app.music", "", "A", "BC", "Album", DURATION));
        assertNotEquals(MediaTrackPolicy.trackKey("app.music", "", "Song", "Artist", "A", DURATION),
            MediaTrackPolicy.trackKey("app.music", "", "Song", "Artist", "B", DURATION));
    }

    @Test public void appPlaceholdersCannotReplaceTheLastRealTrack() {
        assertFalse(MediaTrackPolicy.isTrackTitle("app.music", "Music", " Music ", "", 0));
        assertFalse(MediaTrackPolicy.isTrackTitle("app.music", "Music", " ", "Artist", DURATION));
        assertFalse(MediaTrackPolicy.isTrackTitle("app.music", "Music", null, "Artist", DURATION));
        assertTrue(MediaTrackPolicy.isTrackTitle("app.music", "Music", "Maschino Xan", "", 0));
        assertTrue(MediaTrackPolicy.isTrackTitle("app.music", "Music", "Spotify", "Artist", DURATION));
    }
}
