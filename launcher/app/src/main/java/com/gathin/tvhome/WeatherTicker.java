package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shared city-aware lifecycle and 15-minute deadline policy for Home and the screensaver. */
final class WeatherTicker {
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private final Context context;
    private final TextView view;
    private final int iconSize;
    private final SharedPreferences preferences;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running, closed, busy, observing;
    private long failedAt, generation;
    private WeatherLocation.Selection selected;
    private final Runnable due = this::refresh;
    private final SharedPreferences.OnSharedPreferenceChangeListener locationChanged = (p, key) -> {
        if (key == null || WeatherLocation.PREFERENCE.equals(key)) {
            selectCurrent();
            if (running) refresh();
        }
    };

    WeatherTicker(Context context, TextView view, int iconDp) {
        this.context = context.getApplicationContext();
        this.view = view;
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        iconSize = Math.round(iconDp * context.getResources().getDisplayMetrics().density);
        preferences = PhotoBackdrop.prefs(this.context);
        selectCurrent();
    }

    private void selectCurrent() {
        WeatherLocation.Selection next = WeatherLocation.current(context);
        if (!WeatherLocation.same(selected, next)) {
            generation++;
            busy = false;
            failedAt = 0;
        }
        selected = next;
        show(selected, Weather.cached(context, selected));
    }

    private void show(WeatherLocation.Selection location, Weather.Reading reading) {
        String label = location == null ? "Выберите город"
            : location.city + (reading == null ? "" : " · " + Weather.text(context, reading));
        if (!label.contentEquals(view.getText())) view.setText(label);
        if (reading == null) { view.setCompoundDrawables(null, null, null, null); return; }
        Drawable current = view.getCompoundDrawables()[0];
        if (!(current instanceof WeatherGlyph) || ((WeatherGlyph) current).code != reading.code
                || ((WeatherGlyph) current).day != reading.day) {
            WeatherGlyph icon = new WeatherGlyph(reading.code, reading.day, view.getCurrentTextColor());
            icon.setBounds(0, 0, iconSize, iconSize);
            view.setCompoundDrawablePadding(Math.round(iconSize * .35f));
            view.setCompoundDrawables(icon, null, null, null);
        }
    }

    private void refresh() {
        handler.removeCallbacks(due);
        if (!running || closed) return;
        WeatherLocation.Selection current = WeatherLocation.current(context);
        if (!WeatherLocation.same(selected, current)) selectCurrent();
        if (selected == null) { show(null, null); return; }
        Weather.Reading reading = Weather.cached(context, selected);
        show(selected, reading);
        long now = System.currentTimeMillis();
        long received = reading != null && !reading.source.equals("legacy") ? reading.at : 0;
        long next = WeatherTiming.next(now, received, failedAt);
        if (next > now) { handler.postDelayed(due, next - now); return; }
        if (busy) return;
        busy = true;
        long requestGeneration = generation;
        WeatherLocation.Selection requestLocation = selected;
        NETWORK.execute(() -> {
            Weather.Reading result = Weather.fetch(context, requestLocation);
            handler.post(() -> {
                if (closed || requestGeneration != generation
                        || !WeatherLocation.same(requestLocation, selected)) return;
                busy = false;
                failedAt = result == null ? System.currentTimeMillis() : 0;
                if (running) refresh();
            });
        });
    }

    void start() {
        if (closed) return;
        if (!observing) { preferences.registerOnSharedPreferenceChangeListener(locationChanged); observing = true; }
        running = true;
        selectCurrent();
        refresh();
    }

    void stop() {
        running = false;
        handler.removeCallbacks(due);
        if (observing) { preferences.unregisterOnSharedPreferenceChangeListener(locationChanged); observing = false; }
    }

    void close() { closed = true; stop(); }
}
