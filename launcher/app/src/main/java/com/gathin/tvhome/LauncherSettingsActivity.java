package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.location.Address;
import android.location.Geocoder;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Remote-friendly settings owned by the launcher; system settings stay one row away. */
public final class LauncherSettingsActivity extends Activity {
    private SharedPreferences choices;
    private final TextView[] columnChoices = new TextView[4];
    private final TextView[] rowChoices = new TextView[4];
    private TextView wallpaperChoice;
    private TextView wallpaperRotationChoice;
    private TextView glassChoice;
    private TextView animationsChoice;
    private TextView advancedChoice;
    private TextView followThemeChoice;
    private TextView weatherChoice;
    private TextView hiddenChoice;
    private TextView greetingChoice;
    private TextView dockChoice;
    private TextView recentsChoice;
    private TextView idleChoice;
    private Config config;
    /** Cities offered without a network lookup; the last entry in the dialog asks for another one. */
    private static final String[] CITY_NAMES = {
            "Салават", "Уфа", "Стерлитамак", "Москва", "Санкт-Петербург",
            "Казань", "Екатеринбург", "Челябинск", "Оренбург", "Самара", "Тюмень", "Сочи"};
    private static final double[][] CITY_POINTS = {
            {53.3617, 55.9244}, {54.7388, 55.9721}, {53.6303, 55.9310}, {55.7558, 37.6173},
            {59.9343, 30.3351}, {55.7963, 49.1088}, {56.8389, 60.6057}, {55.1644, 61.4368},
            {51.7682, 55.0970}, {53.1959, 50.1002}, {57.1522, 65.5272}, {43.5855, 39.7231}};
    private int columns;
    private int rowsBelowDock;
    private boolean animations;
    private boolean advancedEffects;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        config = Config.load(this);
        columns = config.columns;
        rowsBelowDock = config.rowsBelowDock;
        animations = config.animations;
        advancedEffects = config.animations && config.advancedEffects;

        int[] ids = {R.id.columns4, R.id.columns5, R.id.columns6, R.id.columns7};
        for (int i = 0; i < ids.length; i++) {
            final int value = i + 4;
            columnChoices[i] = findViewById(ids[i]);
            columnChoices[i].setOnClickListener(v -> {
                if (columns == value) return;
                columns = value;
                choices.edit().putInt("columns", value).apply();
                setResult(RESULT_OK);
                refresh();
            });
        }
        int[] rowIds = {R.id.rows0, R.id.rows1, R.id.rows2, R.id.rows3};
        for (int i = 0; i < rowIds.length; i++) {
            final int value = i;
            rowChoices[i] = findViewById(rowIds[i]);
            rowChoices[i].setOnClickListener(v -> {
                if (rowsBelowDock == value) return;
                rowsBelowDock = value;
                choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, value).apply();
                setResult(RESULT_OK);
                refresh();
            });
        }
        // Keep the numeric choices increasing in the Hebrew reading direction. Reorder the
        // actual views so D-pad focus follows their positions without changing the saved values.
        if (getResources().getBoolean(R.bool.rtl_app_grid)) {
            reverseRow(columnChoices);
            reverseRow(rowChoices);
        }
        wallpaperChoice = findViewById(R.id.wallpaperChoice);
        wallpaperChoice.setOnClickListener(v -> showWallpaperPicker());
        wallpaperRotationChoice = findViewById(R.id.wallpaperRotationChoice);
        wallpaperRotationChoice.setOnClickListener(v -> showWallpaperRotationPicker());
        glassChoice = findViewById(R.id.glassChoice);
        glassChoice.setOnClickListener(v -> showGlassPicker());
        TextView fontChoice = findViewById(R.id.fontChoice);
        fontChoice.setText(getString(R.string.font_state,
                choices.getString(LauncherFonts.KEY, "Outfit")));
        fontChoice.setOnClickListener(v -> {
            String current = choices.getString(LauncherFonts.KEY, "Outfit");
            int checked = java.util.Arrays.asList(LauncherFonts.NAMES).indexOf(current);
            new AlertDialog.Builder(this).setTitle(R.string.font_label)
                    .setSingleChoiceItems(LauncherFonts.NAMES, checked, (dialog, which) -> {
                        String name = LauncherFonts.NAMES[which];
                        choices.edit().putString(LauncherFonts.KEY, name).apply();
                        ((LauncherFonts) getApplication()).select(name);
                        fontChoice.setText(getString(R.string.font_state, name));
                        setResult(RESULT_OK);
                        dialog.dismiss();
                    }).setNegativeButton(android.R.string.cancel, null).show();
        });
        weatherChoice = findViewById(R.id.weatherChoice);
        hiddenChoice = findViewById(R.id.hiddenChoice);
        greetingChoice = findViewById(R.id.greetingChoice);
        dockChoice = findViewById(R.id.dockChoice);
        recentsChoice = findViewById(R.id.recentsChoice);
        idleChoice = findViewById(R.id.idleChoice);
        weatherChoice.setOnClickListener(v -> showWeatherPicker());
        hiddenChoice.setOnClickListener(v -> showHiddenPicker());
        greetingChoice.setOnClickListener(v -> showGreetingDialog());
        dockChoice.setOnClickListener(v -> confirmDockReset());
        recentsChoice.setOnClickListener(v -> showRecentsPicker());
        idleChoice.setOnClickListener(v -> showIdlePicker());
        animationsChoice = findViewById(R.id.animationsChoice);
        animationsChoice.setOnClickListener(v -> {
            animations = !animations;
            if (!animations) advancedEffects = false;
            choices.edit().putBoolean("animations", animations)
                    .putBoolean("advanced_effects", advancedEffects).apply();
            setResult(RESULT_OK);
            refresh();
        });
        advancedChoice = findViewById(R.id.advancedChoice);
        advancedChoice.setOnClickListener(v -> {
            if (advancedEffects) {
                setAdvanced(false);
            } else {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.advanced_effects)
                        .setMessage(R.string.advanced_effects_warning)
                        .setPositiveButton(R.string.enable, (dialog, which) -> setAdvanced(true))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            }
        });
        followThemeChoice = findViewById(R.id.followThemeChoice);
        followThemeChoice.setOnClickListener(v -> {
            if (!hasOnTvChoices()) return;
            SharedPreferences.Editor editor = choices.edit().remove("columns")
                    .remove(Config.ROWS_BELOW_DOCK_KEY).remove("animations")
                    .remove("advanced_effects").remove(Config.WALLPAPER_CHOICE_KEY);
            LauncherPrefs.clearThemeChoices(editor);
            editor.commit();
            config = Config.load(this);
            columns = config.columns;
            rowsBelowDock = config.rowsBelowDock;
            animations = config.animations;
            advancedEffects = config.animations && config.advancedEffects;
            setResult(RESULT_OK);
            refresh();
        });
        findViewById(R.id.defaultHomeChoice).setOnClickListener(v -> {
            Toast.makeText(this, R.string.home_settings_help, Toast.LENGTH_LONG).show();
            open(new Intent(Settings.ACTION_HOME_SETTINGS));
        });
        findViewById(R.id.tvSettingsChoice).setOnClickListener(v ->
                open(new Intent(Settings.ACTION_SETTINGS)));
        refresh();
        columnChoices[Math.max(0, Math.min(columns - 4, 3))].requestFocus();
    }

    private void reverseRow(TextView[] views) {
        LinearLayout row = (LinearLayout) views[0].getParent();
        row.removeAllViews();
        for (int i = views.length - 1; i >= 0; i--) row.addView(views[i]);
    }

    private void showWallpaperPicker() {
        File dir = Config.dir(this);
        List<File> images = new java.util.ArrayList<>(WallpaperRotation.images(
                dir == null ? null : new File(dir, "wallpapers")));
        // A theme with a single wallpaper.jpg offers that picture too (Config maps the choice back to it).
        File single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        if (single != null && single.isFile()) images.add(0, single);
        String[] labels = new String[images.size() + 1];
        for (int i = 0; i < images.size(); i++) labels[i] = images.get(i).getName();
        labels[images.size()] = getString(R.string.wallpaper_none);
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        int checked = "none".equals(current) ? images.size()
                : indexOf(images, current);
        new AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == images.size()) {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, "none").apply();
                    } else {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY,
                                images.get(which).getName()).apply();
                    }
                    setResult(RESULT_OK);
                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNeutralButton(R.string.wallpaper_theme_default, (dialog, which) -> {
                    choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                    setResult(RESULT_OK);
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** How often the wallpaper collection changes; the pick on the TV wins over the theme. */
    private void showWallpaperRotationPicker() {
        int[] values = {-1, 0, 5, 10, 15, 30, 60};
        String[] labels = {getString(R.string.wallpaper_rotation_theme),
                getString(R.string.wallpaper_rotation_off), "5", "10", "15", "30", "60"};
        int current = LauncherPrefs.wallpaperMinutes(choices);
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == current) checked = i;
        new AlertDialog.Builder(this).setTitle(R.string.wallpaper_rotation_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    LauncherPrefs.saveWallpaperMinutes(choices, values[which]);
                    setResult(RESULT_OK);
                    refresh();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Liquid glass or the flat dark tiles; the pick on the TV wins over the theme. */
    private void showGlassPicker() {
        String[] values = {null, "liquid", "classic"};
        String[] labels = {getString(R.string.glass_theme), getString(R.string.glass_liquid),
                getString(R.string.glass_classic)};
        String current = LauncherPrefs.glass(choices);
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (java.util.Objects.equals(values[i], current)) checked = i;
        new AlertDialog.Builder(this).setTitle(R.string.glass_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    if (values[which] == null) choices.edit().remove(LauncherPrefs.KEY_GLASS).apply();
                    else LauncherPrefs.saveGlass(choices, values[which]);
                    setResult(RESULT_OK);
                    refresh();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static int indexOf(List<File> images, String name) {
        if (name == null) return -1;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getName().equals(name)) return i;
        }
        return -1;
    }

    private void setAdvanced(boolean enabled) {
        advancedEffects = enabled;
        choices.edit().putBoolean("advanced_effects", enabled).apply();
        setResult(RESULT_OK);
        refresh();
    }

    private void refresh() {
        config = Config.load(this);
        boolean weather = LauncherPrefs.weatherOn(choices);
        weatherChoice.setText(getString(R.string.weather_state, weather
                ? LauncherPrefs.weatherCity(choices, getString(R.string.weather_city_default))
                : getString(R.string.weather_off)));
        hiddenChoice.setText(getString(R.string.hidden_state, config.hiddenApps.size()));
        String greeting = LauncherPrefs.greeting(choices);
        if (greeting == null) greeting = config.greetingName;
        greetingChoice.setText(greeting.trim().isEmpty()
                ? getString(R.string.greeting_state_none)
                : getString(R.string.greeting_state, greeting.trim()));
        dockChoice.setText(LauncherPrefs.hasDock(choices)
                ? R.string.dock_state_custom : R.string.dock_state_theme);
        int recents = LauncherPrefs.recents(choices);
        recentsChoice.setText(recents == 0
                ? getString(R.string.recents_state_off)
                : getString(R.string.recents_state, recents));
        int idle = config.homeIdleClockMinutes;
        idleChoice.setText(idle == 0
                ? getString(R.string.idle_state_off)
                : getString(R.string.idle_state, idle));
        for (int i = 0; i < columnChoices.length; i++) {
            columnChoices[i].setSelected(columns == i + 4);
        }
        for (int i = 0; i < rowChoices.length; i++) {
            rowChoices[i].setSelected(rowsBelowDock == i);
        }
        animationsChoice.setText(getString(R.string.animations_state,
                getString(animations ? R.string.on : R.string.off)));
        advancedChoice.setText(getString(R.string.advanced_effects_state,
                getString(advancedEffects ? R.string.on : R.string.off)));
        advancedChoice.setEnabled(animations);
        advancedChoice.setAlpha(animations ? 1f : 0.5f);
        String wallpaperCurrent = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        wallpaperChoice.setText(getString(R.string.wallpaper_state,
                "none".equals(wallpaperCurrent) ? getString(R.string.wallpaper_none)
                        : wallpaperCurrent != null ? wallpaperCurrent
                        : getString(R.string.wallpaper_theme_default)));
        int rotation = LauncherPrefs.wallpaperMinutes(choices);
        wallpaperRotationChoice.setText(rotation < 0 ? getString(R.string.wallpaper_rotation_state_theme)
                : rotation == 0 ? getString(R.string.wallpaper_rotation_state_off)
                : getString(R.string.wallpaper_rotation_state, rotation));
        String glass = LauncherPrefs.glass(choices);
        glassChoice.setText(getString(R.string.glass_state, glass == null ? getString(R.string.glass_theme)
                : "liquid".equals(glass) ? getString(R.string.glass_liquid) : getString(R.string.glass_classic)));
        followThemeChoice.setSelected(!hasOnTvChoices());
    }

    private boolean hasOnTvChoices() {
        return choices.contains("columns") || choices.contains(Config.ROWS_BELOW_DOCK_KEY)
                || choices.contains("animations") || choices.contains("advanced_effects")
                || choices.contains(Config.WALLPAPER_CHOICE_KEY)
                || choices.contains(LauncherPrefs.KEY_WALLPAPER_MINUTES)
                || choices.contains(LauncherPrefs.KEY_GLASS)
                || LauncherPrefs.hasThemeChoices(choices);
    }

    // ---- weather, hidden apps, greeting, dock, recents, screensaver --------------------------------

    private void showWeatherPicker() {
        boolean on = LauncherPrefs.weatherOn(choices);
        String current = LauncherPrefs.weatherCity(choices, getString(R.string.weather_city_default));
        String[] items = new String[CITY_NAMES.length + 1];
        System.arraycopy(CITY_NAMES, 0, items, 0, CITY_NAMES.length);
        items[CITY_NAMES.length] = getString(R.string.weather_other_city);
        int checked = -1;
        for (int i = 0; i < CITY_NAMES.length; i++) {
            if (on && CITY_NAMES[i].equals(current)) checked = i;
        }
        new AlertDialog.Builder(this).setTitle(R.string.weather_label)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == CITY_NAMES.length) {
                        askCity();
                        return;
                    }
                    LauncherPrefs.saveWeather(choices, CITY_NAMES[which],
                            CITY_POINTS[which][0], CITY_POINTS[which][1]);
                    setResult(RESULT_OK);
                    refresh();
                })
                .setNeutralButton(on ? R.string.weather_disable : R.string.weather_enable,
                        (dialog, which) -> {
                            LauncherPrefs.setWeatherOn(choices, !on);
                            setResult(RESULT_OK);
                            refresh();
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void askCity() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.weather_city_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding / 2, padding, padding / 2);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.weather_city_title).setView(input)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) resolveCity(name);
                })
                .setNegativeButton(android.R.string.cancel, null).create();
        bindEnterToConfirm(dialog, input);
        dialog.show();
    }

    /** Looks the name up off the UI thread; any failure keeps the current city and says so. */
    private void resolveCity(String name) {
        Toast.makeText(this, R.string.weather_searching, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            double[] point = null;
            try {
                if (Geocoder.isPresent()) {
                    List<Address> found = new Geocoder(this).getFromLocationName(name, 1);
                    if (found != null && !found.isEmpty()) {
                        Address address = found.get(0);
                        point = new double[]{address.getLatitude(), address.getLongitude()};
                    }
                }
            } catch (Exception ignored) {
                // no network, no geocoder, or a service that refuses: treated as "not found"
            }
            final double[] result = point;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (result == null) {
                    Toast.makeText(this, R.string.weather_city_not_found, Toast.LENGTH_LONG).show();
                } else {
                    LauncherPrefs.saveWeather(choices, name, result[0], result[1]);
                    setResult(RESULT_OK);
                    refresh();
                }
            });
        }).start();
    }

    private void showHiddenPicker() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Intent[] queries = {
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)};
        for (Intent query : queries) {
            for (ResolveInfo ri : pm.queryIntentActivities(query, 0)) {
                if (ri.activityInfo == null || !ri.activityInfo.exported) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                apps.add(ri);
            }
        }
        apps.sort((a, b) -> String.valueOf(a.loadLabel(pm))
                .compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        String[] labels = new String[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        Set<String> hidden = new HashSet<>(config.hiddenApps);
        // Apps removed from the tile menu are hidden as well, and the list has to show that.
        hidden.addAll(LibraryApps.loadRemoved(this));
        for (int i = 0; i < apps.size(); i++) {
            labels[i] = String.valueOf(apps.get(i).loadLabel(pm));
            checked[i] = hidden.contains(apps.get(i).activityInfo.packageName);
        }
        boolean[] initial = checked.clone();
        new AlertDialog.Builder(this).setTitle(R.string.hidden_label)
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(R.string.done, (dialog, which) -> {
                    Set<String> extra = LauncherPrefs.hidden(choices);
                    Set<String> shown = LauncherPrefs.shown(choices);
                    for (int i = 0; i < apps.size(); i++) {
                        if (checked[i] == initial[i]) continue;
                        String pkg = apps.get(i).activityInfo.packageName;
                        if (checked[i]) {
                            extra.add(pkg);
                            shown.remove(pkg);
                        } else {
                            extra.remove(pkg);
                            shown.add(pkg);
                            // The app may still sit in the library's removed list (hidden from the tile
                            // menu): take it out, or it would stay hidden.
                            LibraryApps.clearRemoved(this, pkg);
                        }
                    }
                    LauncherPrefs.saveHidden(choices, extra, shown);
                    setResult(RESULT_OK);
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showGreetingDialog() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.greeting_hint);
        String saved = LauncherPrefs.greeting(choices);
        input.setText(saved != null ? saved : config.greetingName);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding / 2, padding, padding / 2);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.greeting_label).setView(input)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) choices.edit().remove(LauncherPrefs.KEY_GREETING).apply();
                    else choices.edit().putString(LauncherPrefs.KEY_GREETING, name).apply();
                    setResult(RESULT_OK);
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        bindEnterToConfirm(dialog, input);
        dialog.show();
    }

    /**
     * ENTER on the on-screen keyboard must confirm the field, not add a line break: the keyboard of a TV
     * sends ENTER as a key, and the field would grow a second line instead of saving the name.
     */
    private void bindEnterToConfirm(AlertDialog dialog, EditText input) {
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        dialog.setOnShowListener(d -> {
            input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    confirmDialog(dialog);
                    return true;
                }
                return false;
            });
            input.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN) {
                    confirmDialog(dialog);
                    return true;
                }
                return false;
            });
        });
    }

    private void confirmDialog(AlertDialog dialog) {
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (ok != null) ok.performClick();
    }

    private void confirmDockReset() {
        if (!LauncherPrefs.hasDock(choices)) {
            Toast.makeText(this, R.string.dock_state_theme, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.dock_reset_title)
                .setMessage(R.string.dock_reset_body)
                .setPositiveButton(R.string.dock_reset_ok, (dialog, which) -> {
                    choices.edit().remove(LauncherPrefs.KEY_DOCK).apply();
                    setResult(RESULT_OK);
                    refresh();
                    Toast.makeText(this, R.string.dock_reset_done, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showRecentsPicker() {
        int[] values = {0, 4, 6, 8};
        String[] labels = {getString(R.string.off), "4", "6", "8"};
        int current = LauncherPrefs.recents(choices);
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == current) checked = i;
        new AlertDialog.Builder(this).setTitle(R.string.recents_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    choices.edit().putInt(LauncherPrefs.KEY_RECENTS, values[which]).apply();
                    setResult(RESULT_OK);
                    refresh();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showIdlePicker() {
        int[] values = {0, 5, 10, 15, 20, 30};
        String[] labels = new String[values.length];
        labels[0] = getString(R.string.off);
        for (int i = 1; i < values.length; i++) labels[i] = getString(R.string.minutes, values[i]);
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == config.homeIdleClockMinutes) checked = i;
        new AlertDialog.Builder(this).setTitle(R.string.idle_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    choices.edit().putInt(LauncherPrefs.KEY_IDLE_CLOCK, values[which]).apply();
                    setResult(RESULT_OK);
                    refresh();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }
}
