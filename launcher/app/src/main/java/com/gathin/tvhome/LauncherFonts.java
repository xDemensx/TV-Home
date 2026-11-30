package com.gathin.tvhome;

import android.app.Activity;
import android.app.Application;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Local, persistent font choice; keeps each label's original weight and style. */
public final class LauncherFonts extends Application implements Application.ActivityLifecycleCallbacks {
    static final String KEY = "font_family";
    static final String[] NAMES = {"Outfit", "Manrope", "Rubik", "Onest"};
    /** The name a family is known by in res/font, for the families that are not the built-in Outfit. */
    private static final Map<String, String> FAMILIES = new HashMap<>();
    static {
        FAMILIES.put("Manrope", "manrope");
        FAMILIES.put("Rubik", "rubik");
        FAMILIES.put("Onest", "onest");
    }
    private final WeakHashMap<TextView, Typeface> originals = new WeakHashMap<>();
    private final Map<String, Typeface> faces = new HashMap<>();
    private String selected = "Outfit";

    @Override public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Release only our unused decoded images when Android requests memory or the UI is hidden.
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) PerformancePrefs.clearImageCaches();
    }

    void select(String name) { selected = name; }

    private void apply(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            Typeface original = originals.get(text);
            if (original == null) {
                original = text.getTypeface();
                if (original == null) original = Typeface.DEFAULT;
                originals.put(text, original);
            }
            Typeface wanted = original;
            if (!"Outfit".equals(selected)) {
                int weight = Build.VERSION.SDK_INT >= 28 ? original.getWeight()
                        : original.isBold() ? 700 : 400;
                int bucket = weight <= 250 ? 200 : weight <= 350 ? 300 : weight <= 450 ? 400 : 500;
                String key = selected + bucket + original.isItalic();
                wanted = faces.get(key);
                if (wanted == null) {
                    // Every family ships as a variable font with the same four weights, named after the
                    // family: manrope_400.xml, rubik_300.xml, onest_500.xml.
                    String family = FAMILIES.get(selected);
                    if (family == null) family = "manrope";
                    int resource = getResources().getIdentifier(family + "_" + bucket, "font", getPackageName());
                    Typeface base = getResources().getFont(resource);
                    wanted = Build.VERSION.SDK_INT >= 28
                            ? Typeface.create(base, Math.max(1, Math.min(1000, weight)), original.isItalic())
                            : Typeface.create(base, original.getStyle());
                    faces.put(key, wanted);
                }
            }
            if (text.getTypeface() != wanted) {
                text.setTypeface(wanted);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) apply(group.getChildAt(i));
        }
    }

    @Override public void onActivityPreCreated(Activity activity, Bundle state) {
        if ("android.service.dreams.DreamActivity".equals(activity.getClass().getName())) {
            activity.setTheme(R.style.Theme_DMLauncher);
            activity.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        }
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) {
        if ("android.service.dreams.DreamActivity".equals(activity.getClass().getName())) {
            if(activity.getActionBar()!=null)activity.getActionBar().hide();
            View title=activity.findViewById(android.R.id.title);
            if(title!=null && title.getParent() instanceof ViewGroup && ((ViewGroup)title.getParent()).getChildCount()==1)((View)title.getParent()).setVisibility(View.GONE);
        }

        if(activity instanceof TclHomeActivity || activity instanceof TclSettingsActivity || activity instanceof PublicSetupActivity || activity instanceof UpdatesActivity || activity instanceof AmbientActivity || "android.service.dreams.DreamActivity".equals(activity.getClass().getName()))return;
        // Also catches recycled grid labels and TextClock updates without changing their text/spans.
        View decor = activity.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnPreDrawListener(() -> {
            selected = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getString(KEY, "Outfit");
            if (Build.VERSION.SDK_INT >= 28 || !"Outfit".equals(selected)) apply(decor);
            return true;
        });
    }
    @Override public void onActivityResumed(Activity activity) {
        String next = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getString(KEY, "Outfit");
        selected = next;
    }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
