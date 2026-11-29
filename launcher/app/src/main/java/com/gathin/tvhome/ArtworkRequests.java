package com.gathin.tvhome;

/** Main-thread request policy: retry transient failures and reject superseded completions. */
final class ArtworkRequests {
    private static final long[] RETRY_DELAYS = {5_000, 15_000, 30_000, 60_000};
    private String key = "";
    private long generation;
    private boolean loading, loaded;
    private int failures;
    private long retryAt;

    /** Select metadata even while hidden, without starting work or resetting an unchanged key. */
    void select(String requestedKey) {
        requestedKey = normalize(requestedKey);
        if (!key.equals(requestedKey)) {
            generation++;
            key = requestedKey;
            loading = false;
            loaded = false;
            failures = 0;
            retryAt = 0;
        }
    }

    /** Returns a request token, or -1 when no request is needed or its retry is not due. */
    long begin(String requestedKey, long now) {
        select(requestedKey);
        if (key.isEmpty() || loading || loaded || now < retryAt) return -1;
        loading = true;
        return ++generation;
    }

    /** Only a currently pending request may update success or retry state. */
    boolean complete(long token, String requestedKey, boolean success, long now) {
        if (!loading || token != generation || !key.equals(normalize(requestedKey))) return false;
        loading = false;
        loaded = success;
        if (success) {
            failures = 0;
            retryAt = 0;
        } else {
            failures = Math.min(failures + 1, RETRY_DELAYS.length);
            retryAt = now + RETRY_DELAYS[failures - 1];
        }
        return true;
    }

    /** A cancelled request can restart; successful artwork and retry deadlines survive hiding. */
    void suspend() {
        generation++;
        loading = false;
    }

    private static String normalize(String key) {
        return key == null ? "" : key;
    }
}
