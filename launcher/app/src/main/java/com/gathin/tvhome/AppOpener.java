package com.gathin.tvhome;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** Open the requested application without crossing the selected media source boundary. */
final class AppOpener {
    static boolean open(Context context,String packageName) {
        HomeReturnGuard.cancelCurrent("app-open");
        if(!MediaSourcePrefs.validPackage(packageName)||context.getPackageName().equals(packageName)) {
            if(context.getPackageName().equals(packageName)) {
                MediaPlaybackRepository.get(context).cancelPendingPlay();
                context.startActivity(new Intent(context,TclHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true;
            }
            return false;
        }
        MediaPlaybackRepository media=MediaPlaybackRepository.get(context);
        media.cancelPendingPlay();
        PendingIntent retained=media.getSessionActivity(packageName);
        if(retained!=null)try{retained.send();return true;}catch(PendingIntent.CanceledException ignored) { }
        if(SpotifySessionAccess.openPlayback(packageName))return true;
        Intent open=context.getPackageManager().getLeanbackLaunchIntentForPackage(packageName);
        if(open==null)open=context.getPackageManager().getLaunchIntentForPackage(packageName);
        if(open==null)return false;
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try{context.startActivity(open);return true;}catch(android.content.ActivityNotFoundException|SecurityException ignored){return false;}
    }
}
