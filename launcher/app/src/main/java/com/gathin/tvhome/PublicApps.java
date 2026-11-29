package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Fresh installations use the TV's installed apps, never another owner's dock. */
final class PublicApps {
    static List<String> defaultDockPackages(Context context) {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            List<String> group = new ArrayList<>();
            for (ResolveInfo result : context.getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                if (result.activityInfo == null || !result.activityInfo.enabled) continue;
                String pkg = result.activityInfo.packageName;
                if (!pkg.equals(context.getPackageName()) && !found.contains(pkg) && !group.contains(pkg)) group.add(pkg);
            }
            Collator names = Collator.getInstance();
            group.sort((a, b) -> names.compare(label(context, a), label(context, b)));
            found.addAll(group);
        }
        List<String> apps = new ArrayList<>(found);
        return new ArrayList<>(apps.subList(0, Math.min(7, apps.size())));
    }

    static String defaultDock(Context context) { return String.join(",", defaultDockPackages(context)); }

    private static String label(Context context, String pkg) {
        try { return context.getPackageManager().getApplicationLabel(context.getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception ignored) { return pkg; }
    }
}
