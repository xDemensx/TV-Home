package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** TV/D-pad picker. Selection changes metadata/control routing, never playback itself. */
public final class MediaSourcePickerActivity extends Activity {
    private MediaPlaybackRepository repository;
    private LinearLayout list;
    private String selected;
    private View selectedRow;
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size, int color) {
        TextView label = new TextView(this); label.setText(value); label.setTextSize(size);
        label.setTextColor(color); label.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL)); return label;
    }
    private GradientDrawable background(boolean focused) {
        GradientDrawable panel = new GradientDrawable(); panel.setColor(focused ? 0xff29373d : 0xff192127);
        panel.setCornerRadius(dp(14)); panel.setStroke(dp(focused ? 2 : 1), focused ? 0xffd6ece4 : 0x204b626c); return panel;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        repository = MediaPlaybackRepository.get(this);
    }
    @Override protected void onResume() { super.onResume(); repository.refresh(); render(); }
    private void render() {
        selected = MediaSourcePrefs.selected(this); selectedRow = null;
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(0xff101419); root.setPadding(dp(48), dp(30), dp(42), dp(30));
        LinearLayout heading = new LinearLayout(this); heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(8), dp(34), dp(32), 0); root.addView(heading, new LinearLayout.LayoutParams(dp(300), -1));
        TextView title = text("Медиаплеер", 32, 0xffedf2f8); heading.addView(title);
        TextView description = text("Выберите приложение для мини-плеера и музыки на скринсейвере.\n\nВ автоматическом режиме выбирается активный системный плеер. Приложение должно поддерживать медиасеансы Android.", 14, 0xffaab6c2);
        description.setLineSpacing(dp(4), 1); LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2); descriptionParams.topMargin = dp(20); heading.addView(description, descriptionParams);
        ScrollView scroll = new ScrollView(this); scroll.setClipToPadding(false); scroll.setClipChildren(false); scroll.setPadding(dp(8), dp(8), dp(8), dp(8));
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setClipChildren(false);
        scroll.addView(list); root.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        addRow("", "Автоматически", "Активный плеер · последний трек сохраняется на паузе", new SettingsGlyph(SettingsGlyph.MUSIC), () -> choose(""));
        List<String> active = repository.activeSourcePackages();
        LinkedHashSet<String> sources = new LinkedHashSet<>(active);
        sources.addAll(MediaSourcePrefs.launchablePackages(this));
        String lastSource = repository.snapshot().sourcePackage;
        if (!lastSource.isEmpty() && MediaSourcePrefs.installed(this, lastSource)) sources.add(lastSource);
        if (!selected.isEmpty() && MediaSourcePrefs.installed(this, selected)) sources.add(selected);
        sources.remove(getPackageName());
        List<String> sorted = new ArrayList<>(sources);
        sorted.sort((a, b) -> {
            if (active.contains(a) != active.contains(b)) return active.contains(a) ? -1 : 1;
            return MediaSourcePrefs.label(this, a).compareToIgnoreCase(MediaSourcePrefs.label(this, b));
        });
        for (String pkg : sorted) {
            Drawable icon; try { icon = getPackageManager().getApplicationIcon(pkg); }
            catch (Exception ignored) { icon = new SettingsGlyph(SettingsGlyph.MUSIC); }
            addRow(pkg, MediaSourcePrefs.label(this, pkg), active.contains(pkg) ? "Медиасеанс доступен" : "Использовать медиасеанс этого приложения", icon, () -> choose(pkg));
        }
        if (sorted.isEmpty()) {
            TextView empty = text("Откройте медиаприложение и запустите воспроизведение — его источник появится здесь.", 14, 0xffaab6c2);
            empty.setPadding(dp(18), dp(16), dp(18), dp(16)); list.addView(empty);
        }
        addRow(null, "Доступ к медиаплееру", "Разрешить чтение системных медиасеансов", new SettingsGlyph(SettingsGlyph.LOCK), () -> PublicSetupActivity.mediaAccess(this));
        addRow(null, "Назад", "", new SettingsGlyph(SettingsGlyph.HOME), this::finish);
        setContentView(root);
        if (selectedRow != null) selectedRow.requestFocus();
    }
    private void addRow(String value, String title, String summary, Drawable icon, Runnable action) {
        boolean checked = value != null && selected.equals(value);
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(13), dp(18), dp(13)); row.setFocusable(true); row.setClickable(true); row.setBackground(background(false));
        ImageView image = new ImageView(this); image.setImageDrawable(icon); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(image, new LinearLayout.LayoutParams(dp(31), dp(31)));
        LinearLayout labels = new LinearLayout(this); labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.leftMargin = dp(16); row.addView(labels, lp);
        labels.addView(text(title, 17, 0xffedf2f8));
        if (!summary.isEmpty()) { TextView detail = text(summary, 12, 0xffaab6c2); detail.setPadding(0, dp(3), 0, 0); labels.addView(detail); }
        if (checked) { TextView check = text("✓", 22, 0xff79d8ba); check.setPadding(dp(12), 0, 0, 0); row.addView(check); selectedRow = row; }
        row.setContentDescription(title + (checked ? ", выбран" : ""));
        row.setOnClickListener(v -> action.run());
        row.setOnFocusChangeListener((v, focused) -> { row.setBackground(background(focused)); row.animate().translationX(focused ? dp(2) : 0).setDuration(140).start(); });
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1, -2); position.bottomMargin = dp(9); list.addView(row, position);
    }
    private void choose(String packageName) { repository.selectSource(packageName); setResult(RESULT_OK); finish(); }
}
