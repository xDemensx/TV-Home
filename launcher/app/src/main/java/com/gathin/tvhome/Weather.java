package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Current conditions for the greeting line. Three free services are tried in order, because a single
 * host can be unreachable from a given ISP or through a VPN: Open-Meteo current conditions, MET Norway (no key, needs a User-Agent),
 * and wttr.in (no key). The first answer wins, and the last reading is cached so
 * the line survives a restart and a lost network. The cache belongs to an explicitly selected city.
 */
final class Weather {
    /** A reading older than this is fetched again; the old one stays on screen meanwhile. */
    static final long MAX_AGE_MS = WeatherTiming.INTERVAL_MS;

    private static final String PREFS = "weather_public_v2";
    private static final String KEY_LOCATION = "location";
    private static final String KEY_REVISION = "selection_revision";
    private static final String KEY_TEMP = "temperature";
    private static final String KEY_CODE = "code";
    private static final String KEY_AT = "at";
    private static final int TIMEOUT_MS = 6000;
    private static final String USER_AGENT = "TVHome/preview (Android TV launcher)";
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;

    private Weather() {
    }

    static final class Reading {
        final int temp;
        final int code;
        final long at;
        final boolean day;final String source;final long observedAt;

        Reading(int temp, int code, long at, boolean day, String source, long observedAt) {
            this.temp = temp;
            this.code = code;
            this.at = at;this.day=day;this.source=source;this.observedAt=observedAt;
        }

        boolean fresh() {
            return !source.equals("legacy")&&WeatherTiming.fresh(System.currentTimeMillis(),at);
        }
    }

    /** Only a cache belonging to the currently selected city may reach either screen. */
    static Reading cached(Context context) {
        return cached(context, WeatherLocation.current(context));
    }

    static Reading cached(Context context, WeatherLocation.Selection selection) {
        if (selection == null || !WeatherLocation.isCurrent(context, selection)) return null;
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!WeatherLocationPolicy.sameSelection(selection.key, selection.revision,
                p.getString(KEY_LOCATION, ""), p.getString(KEY_REVISION, ""))) return null;
        long at = p.getLong(KEY_AT, 0L);
        if (at <= 0L) return null;
        return new Reading(p.getInt(KEY_TEMP, 0), p.getInt(KEY_CODE, 0), at,
            p.getBoolean("is_day", true), p.getString("source", "legacy"), p.getLong("observed_at", 0));
    }

    /** Legacy caller compatibility: this public edition always follows its explicit city selection. */
    static Reading fetch(Context context, double ignoredLatitude, double ignoredLongitude) {
        return fetch(context, WeatherLocation.current(context));
    }

    /** Blocking worker call. Every network stage rechecks its selection before publishing data. */
    static synchronized Reading fetch(Context context, WeatherLocation.Selection selection) {
        if (selection == null || !WeatherLocation.isCurrent(context, selection)) return null;
        Reading existing = cached(context, selection);
        if (existing != null && existing.fresh()) return existing;
        long requested = System.currentTimeMillis();
        Reading reading = fromOpenMeteo(selection.latitude, selection.longitude);
        if (!WeatherLocation.isCurrent(context, selection)) return null;
        if (reading == null) reading = fromMetNo(selection.latitude, selection.longitude);
        if (!WeatherLocation.isCurrent(context, selection)) return null;
        if (reading == null) reading = fromWttr(selection.latitude, selection.longitude, selection.timezone);
        if (!WeatherLocation.isCurrent(context, selection)) return null;
        if (reading == null) { report(context, null, requested); return null; }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LOCATION, selection.key).putString(KEY_REVISION, selection.revision)
            .putInt(KEY_TEMP, reading.temp).putInt(KEY_CODE, reading.code).putLong(KEY_AT, reading.at)
            .putBoolean("is_day", reading.day).putString("source", reading.source)
            .putLong("observed_at", reading.observedAt).apply();
        report(context, reading, requested);
        return reading;
    }

    /** MET Norway, the same data as yr.no. The first timeseries entry is the current hour. */
    private static Reading fromMetNo(double lat, double lon) {
        try {
            String body = get(String.format(Locale.ROOT,
                    "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.4f&lon=%.4f",
                    lat, lon));
            if (body == null) return null;
            JSONArray series=new JSONObject(body).getJSONObject("properties").getJSONArray("timeseries");
            long now=System.currentTimeMillis(),nearest=Long.MAX_VALUE,observed=0;JSONObject selected=null;
            for(int i=0;i<series.length();i++){
                JSONObject entry=series.getJSONObject(i);long at=java.time.Instant.parse(entry.getString("time")).toEpochMilli();
                long distance=Math.abs(now-at);if(distance<nearest){nearest=distance;selected=entry;observed=at;}
            }
            if(selected==null||nearest>3*60*60*1000L)return null;
            JSONObject first=selected.getJSONObject("data");
            int temp = (int) Math.round(first.getJSONObject("instant").getJSONObject("details")
                    .getDouble("air_temperature"));
            JSONObject next = first.optJSONObject("next_1_hours");
            if (next == null) next = first.optJSONObject("next_6_hours");
            JSONObject summary=next==null?null:next.optJSONObject("summary");
            String symbol=summary==null?"":summary.optString("symbol_code", "");
            return new Reading(temp, metNoCode(symbol), System.currentTimeMillis(),!symbol.endsWith("_night"),"MET Norway",observed);
        } catch (Exception e) {
            Log.w("Weather", "met.no unavailable");
            return null;
        }
    }

    /** Open-Meteo: one request, no key, WMO weather codes. */
    private static Reading fromOpenMeteo(double lat, double lon) {
        try {
            String body = get(String.format(Locale.ROOT,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,weather_code,is_day&timeformat=unixtime",
                    lat, lon));
            if (body == null) return null;
            JSONObject current = new JSONObject(body).getJSONObject("current");
            int temp = (int) Math.round(current.getDouble("temperature_2m"));
            long observed=current.getLong("time")*1000L;
            return new Reading(temp, current.getInt("weather_code"), System.currentTimeMillis(),current.optInt("is_day",1)==1,"Open-Meteo",observed);
        } catch (Exception e) {
            Log.w("Weather", "open-meteo unavailable");
            return null;
        }
    }

    /** wttr.in: latitude,longitude in the path, WWO weather codes. */
    private static Reading fromWttr(double lat, double lon, String timezone) {
        try {
            String body = get(String.format(Locale.ROOT, "https://wttr.in/%.4f,%.4f?format=j1", lat, lon));
            if (body == null) return null;
            JSONArray list = new JSONObject(body).getJSONArray("current_condition");
            JSONObject current = list.getJSONObject(0);
            int temp = (int) Math.round(Double.parseDouble(current.getString("temp_C")));
            int code = wwoCode(current.optInt("weatherCode", 119));
            java.util.TimeZone zone=timezone.isEmpty()?java.util.TimeZone.getDefault():java.util.TimeZone.getTimeZone(timezone);
            java.util.Calendar clock=java.util.Calendar.getInstance(zone);int hour=clock.get(java.util.Calendar.HOUR_OF_DAY);
            return new Reading(temp, code, System.currentTimeMillis(),hour>=7&&hour<19,"wttr.in",0);
        } catch (Exception e) {
            Log.w("Weather", "wttr.in unavailable");
            return null;
        }
    }

    /** A GET with a hard timeout; the body, or null on any failure (logged by the caller). */
    private static String get(String url) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setUseCaches(false);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", USER_AGENT);
            if (connection.getResponseCode() != 200) return null;
            if (connection.getContentLength() > MAX_RESPONSE_BYTES) return null;
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[4096];
                for (int read; (read = input.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                    if (body.size() + read > MAX_RESPONSE_BYTES) throw new java.io.IOException("Weather response too large");
                    body.write(buffer, 0, read);
                }
            }
            return new String(body.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** "+3° облачно", or "-5° снег"; the greeting shows it in capitals. */
    static String text(Context ctx, Reading reading) {
        return (reading.temp > 0 ? "+" : "") + reading.temp + "° " + describe(ctx, reading.code);
    }

    private static void report(Context context,Reading reading,long requested){
        try{
            JSONObject data=new JSONObject();long completed=System.currentTimeMillis();data.put("success",reading!=null);data.put("requestedAt",requested);data.put("completedAt",completed);data.put("intervalMs",MAX_AGE_MS);
            if(reading!=null){data.put("source",reading.source);data.put("temperature",reading.temp);data.put("weatherCode",reading.code);data.put("isDay",reading.day);data.put("observedAt",reading.observedAt);data.put("nextRefreshAt",reading.at+MAX_AGE_MS);}
            else data.put("nextRetryAt",completed+WeatherTiming.RETRY_MS);
            java.io.File directory=new java.io.File(context.getFilesDir(),"diagnostics");if(!directory.isDirectory())directory.mkdirs();if(directory!=null)java.nio.file.Files.write(new java.io.File(directory,"weather.json").toPath(),data.toString().getBytes(StandardCharsets.UTF_8));
        }catch(Exception ignored){}
    }

    /** MET Norway symbol codes ("partlycloudy_day", "lightrainshowers") to the short WMO-like set. */
    private static int metNoCode(String symbol) {
        if (symbol == null || symbol.isEmpty()) return 3;
        if (symbol.startsWith("clearsky")) return 0;
        if (symbol.startsWith("fair")) return 1;
        if (symbol.startsWith("partlycloudy")) return 2;
        if (symbol.startsWith("cloudy")) return 3;
        if (symbol.startsWith("fog")) return 45;
        if (symbol.contains("thunder")) return 95;
        if (symbol.contains("snow")) return symbol.contains("showers") ? 85 : 71;
        if (symbol.contains("sleet")) return 71;
        if (symbol.contains("drizzle")) return 51;
        if (symbol.contains("showers")) return 80;
        if (symbol.contains("rain")) return 61;
        return 3;
    }

    /** World Weather Online codes (what wttr.in reports) to the same set. */
    private static int wwoCode(int wwo) {
        switch (wwo) {
            case 113: return 0;
            case 116: return 2;
            case 119: case 122: return 3;
            case 143: case 248: case 260: return 45;
            case 176: case 263: case 266: case 281: case 284:
                return 51;
            case 293: case 296: case 299: case 302: case 305: case 308:
            case 311: case 314: case 317: case 320:
            case 353: case 356: case 359: case 362: case 365:
                return 61;
            case 179: case 182: case 185:
            case 227: case 230:
            case 323: case 326: case 329: case 332: case 335: case 338:
            case 368: case 371: case 374: case 377:
                return 71;
            case 200: case 386: case 389: case 392: case 395:
                return 95;
            default:
                return 3;
        }
    }

    /** The short condition labels; the greeting line has room for one row only. */
    private static String describe(Context ctx, int code) {
        if (code == 0) return ctx.getString(R.string.weather_clear);
        if (code == 1) return ctx.getString(R.string.weather_mostly_clear);
        if (code == 2) return ctx.getString(R.string.weather_cloudy);
        if (code == 3) return ctx.getString(R.string.weather_overcast);
        if (code == 45 || code == 48) return ctx.getString(R.string.weather_fog);
        if (code >= 51 && code <= 57) return ctx.getString(R.string.weather_drizzle);
        if (code >= 61 && code <= 67) return ctx.getString(R.string.weather_rain);
        if (code >= 71 && code <= 77) return ctx.getString(R.string.weather_snow);
        if (code >= 80 && code <= 82) return ctx.getString(R.string.weather_showers);
        if (code == 85 || code == 86) return ctx.getString(R.string.weather_snow_showers);
        if (code >= 95) return ctx.getString(R.string.weather_thunderstorm);
        return ctx.getString(R.string.weather_unknown);
    }
}
