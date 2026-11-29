package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Choices made on the TV itself, kept in launcher_settings next to the column and wallpaper picks.
 * They win over a pushed theme and over config.xml, so one APK can serve several TVs with different
 * docks, cities and hidden apps. A theme push clears the ones a theme can define (see
 * {@link #clearThemeChoices}); the weather city stays, because no theme key sets it.
 */
final class LauncherPrefs {
    static final String KEY_HIDDEN = "hidden_extra";
    static final String KEY_SHOWN = "shown_extra";
    static final String KEY_DOCK = "dock_override";
    static final String KEY_GREETING = "greeting_name";
    static final String KEY_WEATHER_ON = "weather_on";
    static final String KEY_WEATHER_CITY = "weather_city";
    static final String KEY_WEATHER_LAT = "weather_lat";
    static final String KEY_WEATHER_LON = "weather_lon";
    static final String KEY_IDLE_CLOCK = "home_idle_clock_minutes";
    static final String KEY_RECENTS = "recents_count";
    static final String KEY_WALLPAPER_MINUTES = "wallpaper_rotation_minutes";
    static final String KEY_GLASS = "glass_style";
    /** A dock with no apps at all still wants to override the theme; an empty string would read as "no choice". */
    private static final String DOCK_EMPTY = "-";
    private static final int MAX_SET = 256;
    static final int MAX_RECENTS = 8;

    private LauncherPrefs() { }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
    }

    // ---- hidden apps ------------------------------------------------------------------------------

    /** Apps the owner hid on top of the theme's hidden_apps. */
    static Set<String> hidden(SharedPreferences p) {
        return copy(p.getStringSet(KEY_HIDDEN, Collections.emptySet()));
    }

    /** Apps the owner brought back although the theme hides them. */
    static Set<String> shown(SharedPreferences p) {
        return copy(p.getStringSet(KEY_SHOWN, Collections.emptySet()));
    }

    static void saveHidden(SharedPreferences p, Set<String> hidden, Set<String> shown) {
        p.edit().putStringSet(KEY_HIDDEN, capped(hidden)).putStringSet(KEY_SHOWN, capped(shown)).apply();
    }

    // ---- dock -------------------------------------------------------------------------------------

    static boolean hasDock(SharedPreferences p) {
        return p.contains(KEY_DOCK);
    }

    /** The dock as set on the TV; empty both when there is no choice and when the dock is deliberately empty. */
    static List<String> dock(SharedPreferences p) {
        String raw = p.getString(KEY_DOCK, null);
        if (raw == null || raw.equals(DOCK_EMPTY)) return Collections.emptyList();
        List<String> dock = new ArrayList<>();
        for (String pkg : raw.split(",")) {
            if (LibraryApps.validPackage(pkg) && !dock.contains(pkg) && dock.size() < 8) dock.add(pkg);
        }
        return dock;
    }

    static void saveDock(SharedPreferences p, List<String> dock) {
        p.edit().putString(KEY_DOCK, dock.isEmpty() ? DOCK_EMPTY : String.join(",", dock)).apply();
    }

    // ---- greeting, screensaver, recents ------------------------------------------------------------

    /** The name after the greeting, or null to follow the theme. An empty string means "no name". */
    static String greeting(SharedPreferences p) {
        return p.contains(KEY_GREETING) ? p.getString(KEY_GREETING, "") : null;
    }

    /** Minutes of idle before the clock screensaver, or null to follow the theme. */
    static Integer idleClock(SharedPreferences p) {
        return p.contains(KEY_IDLE_CLOCK) ? p.getInt(KEY_IDLE_CLOCK, 0) : null;
    }

    /** Tiles in the "Recently used" row; 0 keeps the row off. */
    static int recents(SharedPreferences p) {
        return Math.max(0, Math.min(MAX_RECENTS, p.getInt(KEY_RECENTS, 0)));
    }

    // ---- wallpaper --------------------------------------------------------------------------------

    /**
     * How often the wallpaper changes, in minutes; -1 means "as the theme says". The pick on the TV
     * wins over the theme's wallpaper_rotation_minutes.
     */
    static int wallpaperMinutes(SharedPreferences p) {
        return p.getInt(KEY_WALLPAPER_MINUTES, -1);
    }

    static void saveWallpaperMinutes(SharedPreferences p, int minutes) {
        p.edit().putInt(KEY_WALLPAPER_MINUTES, minutes).apply();
    }

    // ---- style ------------------------------------------------------------------------------------

    /** "liquid" or "classic"; null keeps what the theme says. */
    static String glass(SharedPreferences p) {
        String style = p.getString(KEY_GLASS, null);
        return "liquid".equals(style) || "classic".equals(style) ? style : null;
    }

    static void saveGlass(SharedPreferences p, String style) {
        p.edit().putString(KEY_GLASS, style).apply();
    }

    // ---- weather ----------------------------------------------------------------------------------

    static boolean weatherOn(SharedPreferences p) {
        return p.getBoolean(KEY_WEATHER_ON, true);
    }

    static String weatherCity(SharedPreferences p, String fallback) {
        String city = p.getString(KEY_WEATHER_CITY, null);
        return city == null || city.trim().isEmpty() ? fallback : city;
    }

    static Double weatherLat(SharedPreferences p) {
        return number(p.getString(KEY_WEATHER_LAT, null));
    }

    static Double weatherLon(SharedPreferences p) {
        return number(p.getString(KEY_WEATHER_LON, null));
    }

    static void saveWeather(SharedPreferences p, String city, double latitude, double longitude) {
        p.edit().putString(KEY_WEATHER_CITY, city)
                .putString(KEY_WEATHER_LAT, Double.toString(latitude))
                .putString(KEY_WEATHER_LON, Double.toString(longitude))
                .putBoolean(KEY_WEATHER_ON, true).apply();
    }

    static void setWeatherOn(SharedPreferences p, boolean on) {
        p.edit().putBoolean(KEY_WEATHER_ON, on).apply();
    }

    // ---- lifecycle --------------------------------------------------------------------------------

    /** Removes the on-TV choices a pushed theme should replace. The weather city is not one of them. */
    static void clearThemeChoices(SharedPreferences.Editor editor) {
        editor.remove(KEY_HIDDEN).remove(KEY_SHOWN).remove(KEY_DOCK).remove(KEY_GREETING)
                .remove(KEY_IDLE_CLOCK).remove(KEY_RECENTS);
    }

    /** True when at least one on-TV choice a theme can replace is set. */
    static boolean hasThemeChoices(SharedPreferences p) {
        return p.contains(KEY_HIDDEN) || p.contains(KEY_SHOWN) || p.contains(KEY_DOCK)
                || p.contains(KEY_GREETING) || p.contains(KEY_IDLE_CLOCK) || p.contains(KEY_RECENTS);
    }

    private static Set<String> copy(Set<String> set) {
        return set == null ? new HashSet<>() : new HashSet<>(set);
    }

    private static Set<String> capped(Set<String> set) {
        if (set.size() <= MAX_SET) return new HashSet<>(set);
        return new HashSet<>(new ArrayList<>(set).subList(0, MAX_SET));
    }

    private static Double number(String raw) {
        if (raw == null) return null;
        try {
            double value = Double.parseDouble(raw);
            return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
