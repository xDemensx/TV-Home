package com.gathin.tvhome;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.PrintWriter;
import java.lang.ref.WeakReference;

/** Short, cancelable return after Spotify foregrounds itself in response to Home's explicit Play. */
final class HomeReturnGuard {
    private static volatile WeakReference<HomeReturnGuard> current = new WeakReference<>(null);
    private final WeakReference<Activity> home;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HomeReturnPolicy policy = new HomeReturnPolicy();
    private volatile String reason = "none";
    private volatile long armedAt = -1, focusLosses, pauses, focusAfterArmMs = -1, pauseAfterArmMs = -1;
    private boolean watchingScreen;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { cancel("screen-off"); }
    };
    private final Runnable timeout = () -> {
        if (policy.expire(SystemClock.uptimeMillis())) reason = "timeout";
        stopWatchingScreen();
    };

    HomeReturnGuard(Activity activity) {
        cancelCurrent("new-home");
        home = new WeakReference<>(activity);
        context = activity.getApplicationContext();
        current = new WeakReference<>(this);
    }

    static void cancelCurrent(String reason) {
        HomeReturnGuard guard = current.get();
        if (guard != null) guard.cancel(reason);
    }

    void arm(boolean acceptedControllerPlay, boolean homeReady) {
        long now = SystemClock.uptimeMillis();
        if (!policy.arm(acceptedControllerPlay, homeReady && allowed(), now)) return;
        armedAt = now; focusAfterArmMs = -1; pauseAfterArmMs = -1;
        reason = "explicit-play";
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, HomeReturnPolicy.TTL_MS);
        if (!watchingScreen) {
            try {
                context.registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
                watchingScreen = true;
            } catch (RuntimeException ignored) { cancel("screen-watch-unavailable"); }
        }
    }

    void onHomePaused() {
        pauses++;
        pauseAfterArmMs = armedAt < 0 ? -1 : SystemClock.uptimeMillis() - armedAt;
        consumeAndPost("pause");
    }

    void onHomeFocusLost() {
        focusLosses++;
        focusAfterArmMs = armedAt < 0 ? -1 : SystemClock.uptimeMillis() - armedAt;
        // A translucent/multiresume Spotify window can take focus without pausing Home.
        consumeAndPost("focus");
    }

    private void consumeAndPost(String signal) {
        if (!allowed()) { cancel("screen-or-keyguard"); return; }
        long ticket = policy.consume(SystemClock.uptimeMillis());
        if (ticket < 0) return;
        reason = signal + "-consumed";
        // Keep normal onPause cleanup. A later input/navigation can invalidate this queued return.
        main.post(() -> {
            if (!allowed()) { cancel("screen-or-keyguard"); return; }
            Activity activity = home.get();
            if (activity == null || !policy.complete(ticket, SystemClock.uptimeMillis())) return;
            main.removeCallbacks(timeout); stopWatchingScreen();
            reason = "returned";
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClass(context, TclHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            try { activity.startActivity(intent); activity.overridePendingTransition(0, 0); }
            catch (RuntimeException ignored) { reason = "return-failed"; }
        });
    }

    private boolean allowed() {
        Activity activity = home.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        return power != null && power.isInteractive() && (keyguard == null || !keyguard.isKeyguardLocked());
    }

    private void cancel(String why) {
        if (policy.cancel()) reason = why;
        main.removeCallbacks(timeout); stopWatchingScreen();
    }

    private void stopWatchingScreen() {
        if (watchingScreen) { watchingScreen = false; context.unregisterReceiver(screenOff); }
    }

    void close() {
        cancel("destroyed"); home.clear();
        if (current.get() == this) current = new WeakReference<>(null);
    }

    static void dumpCurrent(PrintWriter writer) {
        HomeReturnGuard guard = current.get();
        writer.println("SpotifyHomeReturn " + (guard == null ? "unavailable" : guard.policy.diagnostics() + " reason=" + guard.reason));
        if (guard != null) writer.println("SpotifyHomeReturnSignals focusLosses=" + guard.focusLosses
            + " pauses=" + guard.pauses + " focusAfterArmMs=" + guard.focusAfterArmMs + " pauseAfterArmMs=" + guard.pauseAfterArmMs);
    }
}
