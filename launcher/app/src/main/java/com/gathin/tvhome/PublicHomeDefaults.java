package com.gathin.tvhome;

import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;

/** Report what HOME will actually open; some TV firmwares ignore a stored role preference. */
final class PublicHomeDefaults {
    private static ResolveInfo actual(Context context) {
        return context.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
    }

    static String summary(Context context) {
        ResolveInfo resolved = actual(context);
        if (resolved == null || resolved.activityInfo == null) return "Выбрать в настройках Android";
        if (context.getPackageName().equals(resolved.activityInfo.packageName)) return "DM Launcher выбран";
        CharSequence label = resolved.loadLabel(context.getPackageManager());
        return "Сейчас: " + (label == null ? resolved.activityInfo.packageName : label);
    }

    static String limitation(Context context) {
        ResolveInfo resolved = actual(context);
        if (resolved == null || resolved.activityInfo == null
                || context.getPackageName().equals(resolved.activityInfo.packageName)) return "";
        boolean requested = false;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager roles = context.getSystemService(RoleManager.class);
                requested = roles != null && roles.isRoleHeld(RoleManager.ROLE_HOME);
            } catch (RuntimeException unavailable) { }
        }
        return requested ? "Android сохранил выбор DM Launcher, но эта прошивка продолжает открывать штатный экран кнопкой «Домой». DM Launcher доступен из списка приложений. Штатный лаунчер автоматически не отключается." : "";
    }
}
