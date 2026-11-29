package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** The empty preference means Auto. Source choices never start playback. */
final class MediaSourcePrefs {
    private static final android.util.LruCache<String,String> LABELS = new android.util.LruCache<>(64);
    static final String KEY = "media_source_package";
    static String selected(Context context) {
        String value = PhotoBackdrop.prefs(context).getString(KEY, "");
        return validPackage(value) && !context.getPackageName().equals(value) ? value : "";
    }
    static void setSelected(Context context, String packageName) {
        String value = packageName == null ? "" : packageName.trim();
        if (!value.isEmpty() && (!validPackage(value) || context.getPackageName().equals(value))) return;
        HomeReturnGuard.cancelCurrent("media-source");
        PhotoBackdrop.prefs(context).edit().putString(KEY, value).apply();
    }
    static String summary(Context context) {
        String selected = selected(context);
        return selected.isEmpty() ? "Автоматически · активный плеер" : label(context, selected);
    }
    static String label(Context context, String packageName) {
        if (packageName == null || packageName.isEmpty()) return "Медиаплеер";
        String cached = LABELS.get(packageName); if (cached != null) return cached;
        try { String label = context.getPackageManager().getApplicationLabel(
            context.getPackageManager().getApplicationInfo(packageName, 0)).toString(); LABELS.put(packageName,label); return label; }
        catch (PackageManager.NameNotFoundException ignored) { return packageName; }
    }
    static boolean installed(Context context, String packageName) {
        if (!validPackage(packageName)) return false;
        try { ApplicationInfo info = context.getPackageManager().getApplicationInfo(packageName, 0); return info.enabled; }
        catch (PackageManager.NameNotFoundException ignored) { return false; }
    }
    static boolean validPackage(String value) {
        return value != null && value.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+");
    }
    static List<String> launchablePackages(Context context) {
        LinkedHashSet<String> packages = new LinkedHashSet<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo info : context.getPackageManager().queryIntentActivities(intent, 0)) {
                if (info.activityInfo != null && info.activityInfo.enabled
                        && !context.getPackageName().equals(info.activityInfo.packageName)) packages.add(info.activityInfo.packageName);
            }
        }
        List<String> result = new ArrayList<>(packages);
        result.sort((a, b) -> label(context, a).compareToIgnoreCase(label(context, b)));
        return result;
    }
}
