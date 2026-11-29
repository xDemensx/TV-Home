package com.gathin.tvhome;

/** Track identity and progress rules independent of Android's stale inactive session state. */
final class MediaTrackPolicy {
    static final class Progress {
        final long positionMs, updatedAt;
        final boolean playing;
        final float speed;
        Progress(long positionMs, long updatedAt, boolean playing, float speed) {
            this.positionMs = Math.max(0, positionMs);
            this.updatedAt = updatedAt;
            this.playing = playing;
            this.speed = speed;
        }
        long at(long now, long duration) {
            long value = positionMs;
            if (playing && updatedAt > 0) value += (long) (Math.max(0, now - updatedAt) * speed);
            return clamp(value, duration);
        }
    }

    static Progress update(Progress previous, boolean activeMember, boolean rawPlaying,
            long reportedPosition, long reportedAt, float speed, long now, long duration,
            boolean newTrack) {
        boolean playing = activeMember && rawPlaying;
        long position = reportedPosition;
        if (!activeMember && previous != null && !newTrack) {
            // Freeze once; later inactive PLAYING callbacks must not advance or revive it.
            position = previous.at(now, duration);
        } else if (playing && reportedAt > 0) {
            position += (long) (Math.max(0, now - reportedAt) * safeSpeed(speed));
        }
        return new Progress(clamp(position, duration), now, playing, playing ? safeSpeed(speed) : 0);
    }

    static Progress restored(long position, long duration, long now) {
        return new Progress(clamp(position, duration), now, false, 0);
    }

    static String trackKey(String sourcePackage, String mediaId, String title, String artist, String album, long duration) {
        String source = sourcePackage.length() + ":" + sourcePackage + ":";
        if (mediaId != null && !mediaId.isEmpty()) return source + "id:" + mediaId;
        title = title == null ? "" : title;
        artist = artist == null ? "" : artist;
        album = album == null ? "" : album;
        return source + "text:" + title.length() + ":" + title + artist.length() + ":" + artist
            + album.length() + ":" + album + ":" + duration;
    }

    static boolean isTrackTitle(String sourcePackage, String sourceLabel, String title, String artist, long duration) {
        if (title == null || title.trim().isEmpty()) return false;
        String value = title.trim();
        boolean placeholder = value.equalsIgnoreCase(sourcePackage) || value.equalsIgnoreCase(sourceLabel);
        return !placeholder || (artist != null && !artist.trim().isEmpty()) || duration > 0;
    }

    static boolean keepCover(String oldKey, String newKey, String oldUri, String newUri) {
        return oldKey.equals(newKey) && (newUri.isEmpty() || oldUri.equals(newUri));
    }

    private static float safeSpeed(float speed) {
        return Float.isNaN(speed) || Float.isInfinite(speed) || speed <= 0 ? 1 : speed;
    }
    private static long clamp(long position, long duration) {
        return Math.max(0, Math.min(duration > 0 ? duration : Long.MAX_VALUE, position));
    }
}
