package com.gathin.tvhome;

import java.util.List;

/** Source arbitration without Android state: playing wins, paused sources remain stable on ties. */
final class MediaSourcePolicy {
    static final class Candidate {
        final String packageName, token;
        final boolean playing;
        final long updatedAt;
        Candidate(String packageName, String token, boolean playing, long updatedAt) {
            this.packageName = packageName; this.token = token;
            this.playing = playing; this.updatedAt = updatedAt;
        }
    }

    static int choose(String preferredPackage, String currentToken, List<Candidate> candidates) {
        int paused = -1;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate candidate = candidates.get(i);
            if (!preferredPackage.isEmpty() && !preferredPackage.equals(candidate.packageName)) continue;
            // Android supplies sessions in its media priority order.
            if (candidate.playing) return i;
            if (paused < 0 || candidate.updatedAt > candidates.get(paused).updatedAt
                    || (candidate.updatedAt == candidates.get(paused).updatedAt
                        && candidate.token.equals(currentToken))) paused = i;
        }
        return paused;
    }

    static boolean accepts(String preference, String sourcePackage, String ownPackage) {
        return sourcePackage != null && !sourcePackage.isEmpty() && !sourcePackage.equals(ownPackage)
            && (preference.isEmpty() || preference.equals(sourcePackage));
    }

    static boolean requestMatches(String preference, String sourcePackage, String ownPackage,
            long expectedEpoch, long currentEpoch) {
        return expectedEpoch == currentEpoch && accepts(preference, sourcePackage, ownPackage);
    }

    static boolean pendingPlayMatches(long requestGeneration, long currentGeneration, boolean browserPresent,
            String preference, String sourcePackage, String ownPackage, long expectedEpoch, long currentEpoch) {
        return browserPresent && requestGeneration == currentGeneration
            && requestMatches(preference, sourcePackage, ownPackage, expectedEpoch, currentEpoch);
    }

    static boolean restoreAllowed(String storedPreference, String preference, String storedPackage,
            String ownPackage, long expectedEpoch, long currentEpoch, boolean hasLiveTrack) {
        return expectedEpoch == currentEpoch && !hasLiveTrack && storedPreference.equals(preference)
            && accepts(preference, storedPackage, ownPackage);
    }
}
