package com.gathin.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Open-Meteo's GeoNames-backed city search; used only after an explicit search action. */
final class CityGeocoder {
    private static final int MAX_BYTES = 256 * 1024;
    private CityGeocoder() { }

    static List<WeatherLocation.Selection> search(String input, String language) throws IOException {
        String query = WeatherLocationPolicy.query(input);
        if (!WeatherLocationPolicy.canSearch(query)) return new ArrayList<>();
        String locale = language == null ? "en" : language.toLowerCase(Locale.ROOT);
        if (!locale.matches("[a-z]{2,3}")) locale = "en";
        String url = "https://geocoding-api.open-meteo.com/v1/search?name="
            + URLEncoder.encode(query, "UTF-8") + "&count=15&format=json&language=" + locale;
        HttpURLConnection connection = null;
        try {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(6000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "TVHome/preview (Android TV launcher)");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK)
                throw new IOException("City search failed");
            int declared = connection.getContentLength();
            if (declared > MAX_BYTES) throw new IOException("City response too large");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream stream = connection.getInputStream()) {
                byte[] buffer = new byte[4096];
                for (int read; (read = stream.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    if (body.size() + read > MAX_BYTES) throw new IOException("City response too large");
                    body.write(buffer, 0, read);
                }
            }
            return parse(new String(body.toByteArray(), StandardCharsets.UTF_8));
        } finally { if (connection != null) connection.disconnect(); }
    }

    static List<WeatherLocation.Selection> parse(String body) throws IOException {
        List<WeatherLocation.Selection> locations = new ArrayList<>();
        try {
            JSONObject json = new JSONObject(body);
            if (json.optBoolean("error")) throw new IOException("City search rejected");
            JSONArray results = json.optJSONArray("results");
            if (results == null) return locations;
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < results.length() && locations.size() < 15; i++) {
                JSONObject result = results.optJSONObject(i);
                if (result == null) continue;
                try {
                    WeatherLocation.Selection selection = new WeatherLocation.Selection(result.optLong("id"),
                        result.optString("name"), result.optString("admin1"), result.optString("country"),
                        result.optString("timezone"), result.getDouble("latitude"), result.getDouble("longitude"), "");
                    if (selection.valid() && seen.add(selection.key)) locations.add(selection);
                } catch (Exception ignored) { /* One incomplete place must not discard other valid matches. */ }
            }
            return locations;
        } catch (IOException failure) { throw failure; }
        catch (Exception failure) { throw new IOException("Invalid city response", failure); }
    }
}
