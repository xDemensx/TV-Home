package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Optional setup through Android's own permission screens; no shell or privileged grants. */
public final class PublicSetupActivity extends Activity {
    private static final String SEEN = "public_setup_seen";
    private static final int WHITE = 0xffedf2f8, MUTED = 0xffaab6c2;
    private int focusedAction;
    private boolean firstResume = true;
    private final java.util.List<View> actionViews = new java.util.ArrayList<>();

    static void offerOnce(Activity home) {
        if (PhotoBackdrop.prefs(home).getBoolean(SEEN, false) || home.isFinishing()) return;
        PhotoBackdrop.prefs(home).edit().putBoolean(SEEN, true).apply();
        try { home.startActivity(new Intent(home, PublicSetupActivity.class)); }
        catch (RuntimeException unavailable) { PhotoBackdrop.prefs(home).edit().remove(SEEN).apply(); }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) focusedAction = state.getInt("focused_action", 0);
        render();
    }
    @Override protected void onResume() {
        super.onResume();
        if (firstResume) { firstResume = false; return; }
        render();
    }
    @Override protected void onPause() {
        for (View row : actionViews) row.animate().cancel();
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("focused_action", focusedAction);
        super.onSaveInstanceState(state);
    }

    private void render() {
        for (View row : actionViews) row.animate().cancel();
        actionViews.clear();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL); root.setBackgroundColor(0xff101419);
        root.setPadding(dp(48), dp(30), dp(42), dp(30)); root.setClipChildren(false);

        LinearLayout heading = new LinearLayout(this); heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(8), dp(38), dp(36), 0);
        root.addView(heading, new LinearLayout.LayoutParams(dp(300), -1));
        TextView brand = text("DM Launcher", 13, MUTED, 400);
        brand.setPadding(0, 0, 0, dp(22)); heading.addView(brand);
        heading.addView(text("Подготовка", 32, WHITE, 500));
        TextView intro = text("Все шаги необязательны. Можно продолжить сразу и вернуться к настройкам позже.", 14, MUTED, 400);
        intro.setLineSpacing(dp(4), 1);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(-1, -2);
        introParams.topMargin = dp(18); heading.addView(intro, introParams);
        TextView help = text("", 14, MUTED, 400); help.setLineSpacing(dp(4), 1);
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(-1, -2);
        helpParams.topMargin = dp(24); heading.addView(help, helpParams);

        ScrollView scroll = new ScrollView(this); scroll.setClipToPadding(false);
        scroll.setClipChildren(false); scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout column = new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(6), dp(6), dp(6), dp(6)); column.setClipChildren(false); scroll.addView(column);
        String limitation = PublicHomeDefaults.limitation(this);
        add(column, "Домашнее приложение", PublicHomeDefaults.summary(this), SettingsGlyph.HOME, help,
            limitation.isEmpty() ? "Выберите DM Launcher в системных настройках Android. Здесь показан экран, который сейчас открывает кнопка «Домой»." : limitation, this::homeSettings);
        add(column, "Источник мини-плеера", MediaSourcePrefs.summary(this), SettingsGlyph.MUSIC, help,
            "Можно выбрать музыкальное приложение или автоматический источник. Возврат домой не запускает воспроизведение.",
            () -> startActivity(new Intent(this, MediaSourcePickerActivity.class)));
        add(column, "Доступ к управлению музыкой",
            MediaPlaybackRepository.get(this).hasSessionAccess() ? "Включён" : "Разрешить в настройках Android", SettingsGlyph.LOCK, help,
            "Если Android блокирует доступ после установки APK, откройте сведения о DM Launcher и разрешите ограниченные настройки.", () -> mediaAccess(this));
        add(column, "Эквалайзер", VisualizationAccess.summary(this), SettingsGlyph.MUSIC, help,
            "Android называет это разрешение «Микрофон». Оно нужно для визуализации звука, без записи аудиофайлов. В экономном режиме анимация выключена.",
            () -> VisualizationAccess.request(this));
        add(column, "Город погоды", WeatherLocation.summary(this), 10, help,
            "Найдите свой город для погоды на главном экране и в заставке. Доступ к геолокации не нужен.",
            () -> startActivity(new Intent(this, WeatherCityPickerActivity.class)));
        add(column, "Продолжить", "Все настройки можно изменить позже", SettingsGlyph.PANEL, help,
            "Подготовка не требует выдавать разрешения. Вы можете пропустить любой шаг.", this::finish);
        View selected = actionViews.get(Math.max(0, Math.min(focusedAction, actionViews.size() - 1)));
        setContentView(root);
        selected.post(selected::requestFocus);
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

    private TextView text(String value, int size, int color, int weight) {
        TextView view = new TextView(this); view.setText(value); view.setTextColor(color); view.setTextSize(size);
        view.setTypeface(TclTypography.face(this, "system", weight)); return view;
    }
    private void add(LinearLayout column, String label, String status, int glyph, TextView help, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(10), dp(18), dp(10)); row.setFocusable(true); row.setClickable(true);
        GradientDrawable background = new GradientDrawable(); background.setColor(0); background.setCornerRadius(dp(14)); row.setBackground(background);
        final int index = actionViews.size(); actionViews.add(row);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(68));
        params.topMargin = dp(3); params.bottomMargin = dp(3); column.addView(row, params);
        ImageView icon = new ImageView(this); icon.setImageDrawable(new SettingsGlyph(glyph)); icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(24), dp(24)); iconParams.rightMargin = dp(18); row.addView(icon, iconParams);
        LinearLayout labels = new LinearLayout(this); labels.setOrientation(LinearLayout.VERTICAL);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView primary = text(label, 17, WHITE, 500); primary.setSingleLine(); primary.setEllipsize(android.text.TextUtils.TruncateAt.END); labels.addView(primary);
        TextView secondary = text(status, 12, MUTED, 400); secondary.setSingleLine(); secondary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2); statusParams.topMargin = dp(3); labels.addView(secondary, statusParams);
        TextView arrow = text("›", 24, MUTED, 400);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(dp(22), -2); arrowParams.leftMargin = dp(12); row.addView(arrow, arrowParams);
        row.setOnFocusChangeListener((v, focused) -> {
            background.setColor(focused ? 0xffdce8ee : 0);
            primary.setTextColor(focused ? 0xff121b22 : WHITE); secondary.setTextColor(focused ? 0xff3e505d : MUTED);
            icon.setColorFilter(focused ? 0xff16232e : WHITE); arrow.setTextColor(focused ? 0xff253945 : MUTED);
            row.animate().cancel();
            if (PerformancePrefs.economy(this)) row.setTranslationX(focused ? dp(2) : 0);
            else row.animate().translationX(focused ? dp(2) : 0).setDuration(140).start();
            if (focused) { focusedAction = index; help.setText(detail); }
        });
        row.setOnClickListener(v -> { focusedAction = index; action.run(); });
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
