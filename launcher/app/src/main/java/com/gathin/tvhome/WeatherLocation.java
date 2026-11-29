package com.gathin.tvhome;

import android.content.Context;
import org.json.JSONObject;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A city explicitly selected by this installation; no location permission or device defaults. */
final class WeatherLocation {
    static final String PREFERENCE = "weather_location_v1";

    static final class Selection {
        final long id;
        final String city, region, country, timezone, key, revision;
        final double latitude, longitude;

        Selection(long id, String city, String region, String country, String timezone,
                double latitude, double longitude, String revision) {
            this.id = Math.max(0, id);
            this.city = clean(city, 160);
            this.region = clean(region, 160);
            this.country = clean(country, 160);
            this.timezone = zone(timezone);
            this.latitude = latitude;
            this.longitude = longitude;
            key = WeatherLocationPolicy.key(this.id, latitude, longitude);
            this.revision = clean(revision, 80);
        }

        boolean valid() { return !city.isEmpty() && !key.isEmpty(); }

        String detail() {
            List<String> parts = new ArrayList<>();
            if (!region.isEmpty() && !region.equalsIgnoreCase(city)) parts.add(region);
            if (!country.isEmpty() && !country.equalsIgnoreCase(region)
                    && !country.equalsIgnoreCase(city)) parts.add(country);
            return String.join(", ", parts);
        }

        String summary() { return city + (detail().isEmpty() ? "" : " · " + detail()); }
    }

    private WeatherLocation() { }

    static Selection current(Context context) {
        String raw = PhotoBackdrop.prefs(context).getString(PREFERENCE, "");
        if (raw == null || raw.isEmpty() || raw.length() > 4096) return null;
        try {
            JSONObject json = new JSONObject(raw);
            if (json.optInt("version") != 1) return null;
            Selection selection = new Selection(json.optLong("id"), json.optString("city"),
                json.optString("region"), json.optString("country"), json.optString("timezone"),
                json.getDouble("latitude"), json.getDouble("longitude"), json.optString("revision"));
            return selection.valid() && !selection.revision.isEmpty() ? selection : null;
        } catch (Exception ignored) { return null; }
    }

    static String summary(Context context) {
        Selection selection = current(context);
        return selection == null ? "Город не выбран" : selection.summary();
    }

    static boolean same(Selection first, Selection second) {
        return first != null && second != null && WeatherLocationPolicy.sameSelection(
            first.key, first.revision, second.key, second.revision);
    }

    static boolean isCurrent(Context context, Selection request) {
        return same(request, current(context));
    }

    static void save(Context context, Selection selection) {
        if (selection == null || !selection.valid()) return;
        Selection previous = current(context);
        String revision = previous != null && previous.key.equals(selection.key)
            ? previous.revision : UUID.randomUUID().toString();
        try {
            JSONObject json = new JSONObject().put("version", 1).put("id", selection.id)
                .put("city", selection.city).put("region", selection.region).put("country", selection.country)
                .put("timezone", selection.timezone).put("latitude", selection.latitude)
                .put("longitude", selection.longitude).put("revision", revision);
            PhotoBackdrop.prefs(context).edit().putString(PREFERENCE, json.toString()).apply();
        } catch (Exception ignored) { }
    }

    static void clear(Context context) {
        PhotoBackdrop.prefs(context).edit().remove(PREFERENCE).apply();
    }

    private static String clean(String text, int length) {
        if (text == null) return "";
        String cleaned = text.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return cleaned.length() <= length ? cleaned : cleaned.substring(0, length).trim();
    }

    private static String zone(String value) {
        String name = clean(value, 100);
        try { return name.isEmpty() ? "" : ZoneId.of(name).getId(); }
        catch (Exception ignored) { return ""; }
    }
}
