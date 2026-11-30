package com.gathin.tvhome;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Process;
import android.provider.Settings;
import android.widget.Toast;

/** Optional output visualization, using Android's own grant and application settings. */
final class VisualizationAccess {
    private static final int REQUEST=42;
    private static final String ASKED="visualization_permission_asked";

    static boolean allowed(Context context){
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return false;
        try{
            AppOpsManager ops=(AppOpsManager)context.getSystemService(Context.APP_OPS_SERVICE);
            if(ops==null)return false;
            int mode=ops.checkOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO,Process.myUid(),context.getPackageName());
            return mode==AppOpsManager.MODE_ALLOWED||mode==AppOpsManager.MODE_DEFAULT
                ||(android.os.Build.VERSION.SDK_INT>=29&&mode==AppOpsManager.MODE_FOREGROUND);
        }catch(RuntimeException unavailable){return false;}
    }

    static String summary(Context context){
        return allowed(context)?"Разрешено · общий для мини-плеера и скринсейвера"
            :"Выключен · разрешить визуализацию звука";
    }

    static void request(Activity activity){
        if(allowed(activity)){
            Toast.makeText(activity,"Разрешение для эквалайзера включено",Toast.LENGTH_SHORT).show();return;
        }
        boolean granted=activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
        boolean asked=PhotoBackdrop.prefs(activity).getBoolean(ASKED,false);
        if(granted||(asked&&!activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))){
            try{
                activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:"+activity.getPackageName())));
                Toast.makeText(activity,"Разрешите DM Launcher доступ к микрофону для визуализации звука",Toast.LENGTH_LONG).show();
                return;
            }catch(RuntimeException unavailable){
                Toast.makeText(activity,"Разрешение можно включить в системных настройках DM Launcher",Toast.LENGTH_LONG).show();return;
            }
        }
        activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST);
    }

    static boolean result(Activity activity,int request,int[] results){
        if(request!=REQUEST)return false;
        if(results.length>0)PhotoBackdrop.prefs(activity).edit().putBoolean(ASKED,true).apply();
        PlaybackAnalyzer.get(activity).permissionsChanged();
        Toast.makeText(activity,allowed(activity)?"Разрешение для эквалайзера получено"
            :"Мини-плеер работает без эквалайзера; разрешение можно включить позже",Toast.LENGTH_LONG).show();
        return true;
    }
}
