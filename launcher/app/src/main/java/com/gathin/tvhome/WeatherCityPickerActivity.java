package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** City search and explicit selection for both the Home weather line and the screensaver. */
public final class WeatherCityPickerActivity extends Activity {
    private static final int WHITE = 0xffedf2f8, MUTED = 0xffaab6c2, ACCENT = 0xff53c9a0;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService searches = Executors.newFixedThreadPool(2);
    private EditText input;
    private TextView status;
    private LinearLayout results;
    private Future<?> request;
    private long generation;
    private String activeQuery = "";
    private boolean closed, searching;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xff101419);
        page.setPadding(dp(46), dp(22), dp(46), dp(20));
        page.addView(text("Город для погоды", 26, WHITE));
        TextView summary = text("Сейчас: " + WeatherLocation.summary(this), 13, MUTED);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(-1, -2);
        summaryParams.topMargin = dp(6);
        page.addView(summary, summaryParams);

        LinearLayout search = new LinearLayout(this);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setClipChildren(false);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(52));
        searchParams.topMargin = dp(17);
        page.addView(search, searchParams);
        input = new EditText(this);
        input.setId(View.generateViewId());
        input.setSingleLine(true);
        input.setTextSize(17);
        input.setTextColor(WHITE);
        input.setHintTextColor(MUTED);
        input.setHint("Введите город или индекс");
        input.setPadding(dp(15), 0, dp(15), 0);
        input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(120) });
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setBackground(shape(0xff1a232b, 0));
        input.setOnFocusChangeListener((v, focused) -> input.setBackground(shape(0xff1a232b, focused ? WHITE : 0)));
        search.addView(input, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView find = button("Найти", this::search);
        LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(dp(118), dp(44));
        findParams.leftMargin = dp(12);
        search.addView(find, findParams);
        input.setNextFocusRightId(find.getId());
        find.setNextFocusLeftId(input.getId());
        input.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) { search(); return true; }
            return false;
        });

        status = text("Выберите город из результатов. Можно добавить страну через запятую.", 12, MUTED);
        status.setPadding(0, dp(10), 0, dp(10));
        page.addView(status, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setClipChildren(false);
        results.setPadding(dp(2), dp(2), dp(2), dp(8));
        scroll.addView(results);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout actions = new LinearLayout(this);
        actions.setClipChildren(false);
        TextView reset = button("Сбросить город", () -> {
            WeatherLocation.clear(this);
            setResult(RESULT_OK);
            finish();
        });
        actions.addView(reset, new LinearLayout.LayoutParams(dp(200), dp(40)));
        TextView back = button("Назад", this::finish);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(118), dp(40));
        backParams.leftMargin = dp(12);
        actions.addView(back, backParams);
        page.addView(actions);
        TextView attribution = text("Поиск городов: Open-Meteo · данные GeoNames", 10, MUTED);
        attribution.setPadding(0, dp(9), 0, 0);
        page.addView(attribution);
        setContentView(page);
        if (state != null) input.setText(state.getString("query", ""));
        input.requestFocus();
    }

    private void search() {
        String query = WeatherLocationPolicy.query(input.getText().toString());
        if (!WeatherLocationPolicy.canSearch(query)) {
            status.setText("Введите не меньше двух символов.");
            input.requestFocus();
            return;
        }
        if (query.equals(activeQuery) && request != null && !request.isDone()) return;
        if (request != null) request.cancel(true);
        long ticket = ++generation;
        activeQuery = query;
        searching = true;
        status.setText("Ищем город…");
        results.removeAllViews();
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
        request = searches.submit(() -> {
            try {
                List<WeatherLocation.Selection> found = CityGeocoder.search(query, Locale.getDefault().getLanguage());
                main.post(() -> {
                    if (closed || ticket != generation) return;
                    searching = false;
                    status.setText(found.isEmpty() ? "Города не найдены. Уточните название или добавьте страну."
                        : "Выберите город и регион");
                    showResults(found);
                });
            } catch (Exception ignored) {
                main.post(() -> {
                    if (!closed && ticket == generation) {
                        searching = false;
                        status.setText("Не удалось выполнить поиск. Проверьте интернет и попробуйте ещё раз.");
                    }
                });
            }
        });
    }

    private void showResults(List<WeatherLocation.Selection> found) {
        results.removeAllViews();
        WeatherLocation.Selection selected = WeatherLocation.current(this);
        View first = null;
        for (WeatherLocation.Selection city : found) {
            boolean chosen = selected != null && selected.key.equals(city.key);
            LinearLayout row = new LinearLayout(this);
            row.setId(View.generateViewId());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(8), dp(16), dp(8));
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackground(shape(chosen ? 0xff203936 : 0xff1a232b, chosen ? ACCENT : 0));
            row.addView(text(city.city + (chosen ? " · выбрано" : ""), 17, WHITE));
            if (!city.detail().isEmpty()) row.addView(text(city.detail(), 12, MUTED));
            row.setContentDescription(city.summary() + (chosen ? ", выбрано" : ""));
            row.setOnFocusChangeListener((view, focused) -> row.setBackground(shape(
                focused ? 0xff385462 : chosen ? 0xff203936 : 0xff1a232b,
                focused ? WHITE : chosen ? ACCENT : 0)));
            row.setOnClickListener(view -> {
                WeatherLocation.save(this, city);
                setResult(RESULT_OK);
                finish();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(city.detail().isEmpty() ? 49 : 66));
            params.bottomMargin = dp(7);
            results.addView(row, params);
            if (first == null) first = row;
        }
        if (first != null) first.requestFocus();
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(TclTypography.face(this, "system", 400));
        return view;
    }

    private TextView button(String label, Runnable action) {
        TextView view = text(label, 14, WHITE);
        view.setId(View.generateViewId());
        view.setGravity(Gravity.CENTER);
        view.setFocusable(true);
        view.setClickable(true);
        view.setBackground(shape(0xff1a232b, 0));
        view.setOnFocusChangeListener((v, focused) -> view.setBackground(shape(focused ? 0xff385462 : 0xff1a232b, focused ? WHITE : 0)));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private GradientDrawable shape(int fill, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(10));
        if (border != 0) drawable.setStroke(dp(2), border);
        return drawable;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("query", input.getText().toString());
        super.onSaveInstanceState(state);
    }

    @Override protected void onStop() {
        generation++;
        if (request != null) request.cancel(true);
        if (searching && !isFinishing()) status.setText("Поиск прерван. Нажмите «Найти», чтобы повторить.");
        searching = false;
        activeQuery = "";
        super.onStop();
    }

    @Override protected void onDestroy() {
        closed = true;
        generation++;
        if (request != null) request.cancel(true);
        searches.shutdownNow();
        super.onDestroy();
    }
}
