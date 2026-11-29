package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Optional setup through Android's own permission screens; no shell or privileged grants. */
public final class PublicSetupActivity extends Activity {
    private static final String SEEN = "public_setup_seen";
    private int focusedAction;
    private final java.util.List<Button> actionViews = new java.util.ArrayList<>();

    static void offerOnce(Activity home) {
        if (PhotoBackdrop.prefs(home).getBoolean(SEEN, false) || home.isFinishing()) return;
        PhotoBackdrop.prefs(home).edit().putBoolean(SEEN, true).apply();
        try { home.startActivity(new Intent(home, PublicSetupActivity.class)); }
        catch (RuntimeException unavailable) { PhotoBackdrop.prefs(home).edit().remove(SEEN).apply(); }
    }

    @Override public void onCreate(Bundle state) { super.onCreate(state); render(); }
    @Override protected void onResume() { super.onResume(); render(); }

    private void render() {
        actionViews.clear();
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL); column.setPadding(dp(42), dp(24), dp(42), dp(24));
        column.setBackgroundColor(0xff101923);
        TextView title = text("TV Home · Подготовка", 25); column.addView(title);
        TextView description = text("Можно настроить сейчас или позже в настройках. Разрешения нужны только для выбранных функций.", 14);
        description.setTextColor(0xffb6c4d3); description.setPadding(0, dp(8), 0, dp(14)); column.addView(description);
        add(column, "Домашнее приложение · " + PublicHomeDefaults.summary(this), () -> homeSettings());
        add(column, "Источник мини-плеера · " + MediaSourcePrefs.summary(this),
            () -> startActivity(new Intent(this, MediaSourcePickerActivity.class)));
        add(column, "Доступ к управлению музыкой · " +
            (MediaPlaybackRepository.get(this).hasSessionAccess() ? "включён" : "разрешить"), () -> mediaAccess(this));
        add(column, "Эквалайзер · " + VisualizationAccess.summary(this), () -> VisualizationAccess.request(this));
        add(column, "Город погоды · " + WeatherLocation.summary(this),
            () -> startActivity(new Intent(this, WeatherCityPickerActivity.class)));
        TextView help = text("Если Android блокирует доступ к музыке после установки APK, откройте сведения о TV Home и разрешите ограниченные настройки. Эквалайзер использует системное аудио для анимации; звуковые файлы не записываются.", 12);
        help.setTextColor(0xffa0afc0); help.setPadding(0, dp(10), 0, dp(10)); column.addView(help);
        String limitation = PublicHomeDefaults.limitation(this);
        if (!limitation.isEmpty()) {
            TextView status = text(limitation, 13); status.setTextColor(0xffe2c793); status.setPadding(0, dp(8), 0, dp(10)); column.addView(status);
        }
        add(column, "Продолжить", this::finish);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.addView(column); setContentView(scroll);
        if (!actionViews.isEmpty()) actionViews.get(Math.min(focusedAction, actionViews.size()-1)).requestFocus();
    }

    private void homeSettings() {
        for (String action : new String[]{Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS}) {
            try { startActivity(new Intent(action)); return; } catch (RuntimeException unavailable) { }
        }
        Toast.makeText(this, "Выбор домашнего приложения недоступен в этой прошивке", Toast.LENGTH_LONG).show();
    }

    static void mediaAccess(Activity activity) {
        Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                new ComponentName(activity, SpotifySessionAccess.class).flattenToString());
        for (Intent intent : new Intent[]{detail, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)}) {
            try { activity.startActivity(intent); return; } catch (RuntimeException unavailable) { }
        }
        Toast.makeText(activity, "Доступ к медиаплееру настраивается в системных настройках приложений", Toast.LENGTH_LONG).show();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (VisualizationAccess.result(this, request, results)) render();
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this); view.setText(value); view.setTextColor(Color.WHITE); view.setTextSize(size);
        view.setTypeface(TclTypography.face(this, "system", 400)); return view;
    }
    private void add(LinearLayout column, String label, Runnable action) {
        Button button = new Button(this); final int index = actionViews.size(); actionViews.add(button);
        button.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) focusedAction = index; }); button.setText(label); button.setAllCaps(false); button.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        button.setPadding(dp(18), 0, dp(18), 0); button.setTextSize(15); button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48)); params.bottomMargin = dp(4); column.addView(button, params);
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
