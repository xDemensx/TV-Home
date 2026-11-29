package com.gathin.tvhome;

import java.util.Locale;

/** Location and request identities, kept independent of Android for cache/race tests. */
final class WeatherLocationPolicy {
    private WeatherLocationPolicy() { }

    static boolean validCoordinates(double latitude, double longitude) {
        return Double.isFinite(latitude) && Double.isFinite(longitude)
            && latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180;
    }

    static String key(long id, double latitude, double longitude) {
        if (!validCoordinates(latitude, longitude)) return "";
        return (id > 0 ? "geonames:" + id : "coordinates")
            + String.format(Locale.ROOT, ":%.6f:%.6f", latitude, longitude);
    }

    static boolean sameSelection(String firstKey, String firstRevision,
            String secondKey, String secondRevision) {
        return firstKey != null && !firstKey.isEmpty() && firstKey.equals(secondKey)
            && firstRevision != null && !firstRevision.isEmpty() && firstRevision.equals(secondRevision);
    }

    static String query(String input) {
        if (input == null) return "";
        String value = input.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return value.length() <= 120 ? value : value.substring(0, 120).trim();
    }

    static boolean canSearch(String input) {
        String value = query(input);
        return value.codePointCount(0, value.length()) >= 2;
    }
}
