package com.gathin.tvhome;

import android.app.Notification;
import android.app.PendingIntent;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.io.FileDescriptor;
import java.io.PrintWriter;

/** Stable component identity; generic media-token access. Notification text is never read. */
public final class SpotifySessionAccess extends NotificationListenerService {
    private static volatile SpotifySessionAccess connected;
    @Override public void onListenerConnected() {
        super.onListenerConnected(); connected=this;
        MediaPlaybackRepository repository=MediaPlaybackRepository.get(this); repository.refresh();
        try { StatusBarNotification[] all=getActiveNotifications(); if(all!=null)for(StatusBarNotification n:all)repository.notification(n); }
        catch(SecurityException|IllegalStateException ignored) { }
    }
    @Override public void onNotificationPosted(StatusBarNotification notification) { MediaPlaybackRepository.get(this).notification(notification); }
    @Override public void onListenerDisconnected() { if(connected==this){connected=null;MediaPlaybackRepository.get(this).listenerDisconnected();}super.onListenerDisconnected(); }
    @Override public void onDestroy() { if(connected==this){connected=null;MediaPlaybackRepository.get(this).listenerDisconnected();}super.onDestroy(); }
    @Override protected void dump(FileDescriptor fd,PrintWriter writer,String[] args) { MediaPlaybackRepository.dumpCurrent(writer); }
    static boolean openPlayback(String packageName) {
        SpotifySessionAccess listener=connected; if(listener==null||packageName==null||packageName.isEmpty())return false;
        try {
            StatusBarNotification[] notifications=listener.getActiveNotifications(); if(notifications==null)return false;
            for(StatusBarNotification notification:notifications) {
                if(!packageName.equals(notification.getPackageName()))continue;
                MediaSession.Token token=notification.getNotification().extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
                if(token==null)continue;
                MediaController controller=new MediaController(listener,token);
                if(!packageName.equals(controller.getPackageName()))continue;
                PendingIntent intent=controller.getSessionActivity();
                if(intent==null)intent=notification.getNotification().contentIntent;
                if(intent!=null&&packageName.equals(intent.getCreatorPackage()))try{intent.send();return true;}catch(PendingIntent.CanceledException ignored) { }
            }
        } catch(RuntimeException ignored) { }
        return false;
    }
}
