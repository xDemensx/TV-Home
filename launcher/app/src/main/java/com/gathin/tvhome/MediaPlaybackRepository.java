package com.gathin.tvhome;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.service.media.MediaBrowserService;
import android.view.KeyEvent;
import org.json.JSONObject;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-owned, source-scoped media state. Choosing a source never starts playback. */
final class MediaPlaybackRepository {
    static final String SPOTIFY_TV = "com.spotify.tv.android";
    static final class Snapshot {
        final String sourcePackage, trackKey, title, artist, album, mediaId, artUri;
        final long durationMs;
        final Bitmap cover;
        final MediaTrackPolicy.Progress progress;
        final boolean hasTrack, playing;
        Snapshot(String sourcePackage, String title, String artist, String album, String mediaId,
                String artUri, long duration, Bitmap cover, MediaTrackPolicy.Progress progress) {
            this.sourcePackage = sourcePackage; this.title = title; this.artist = artist;
            this.album = album; this.mediaId = mediaId; this.artUri = artUri;
            durationMs = Math.max(0, duration); this.cover = cover; this.progress = progress;
            hasTrack = !title.isEmpty(); playing = progress.playing;
            trackKey = MediaTrackPolicy.trackKey(sourcePackage, mediaId, title, artist, album, durationMs);
        }
        long positionAt(long now) { return progress.at(now, durationMs); }
    }

    private static MediaPlaybackRepository instance;
    static synchronized MediaPlaybackRepository get(Context context) {
        if (instance == null) instance = new MediaPlaybackRepository(context.getApplicationContext());
        return instance;
    }
    static synchronized void dumpCurrent(PrintWriter writer) {
        if (instance == null) writer.println("MediaRepository notStarted"); else instance.dump(writer);
    }
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final MediaTrackStore store;
    private final MediaSessionManager sessions;
    private final ComponentName access;
    private final MediaArtworkLoader artwork;
    private final List<Runnable> listeners = new ArrayList<>();
    private final Set<MediaSession.Token> activeTokens = new HashSet<>();
    private final Set<String> activePackages = new LinkedHashSet<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionListener = this::sessionsChanged;
    private final SharedPreferences.OnSharedPreferenceChangeListener sourceListener = (prefs, key) -> {
        if (MediaSourcePrefs.KEY.equals(key)) {
            if (Looper.myLooper() == Looper.getMainLooper()) syncPreference();
            main.post(this::refresh);
        }
    };
    private volatile Snapshot snapshot;
    private volatile MediaController controller;
    private MediaController.Callback callback;
    private volatile boolean activeMember;
    private boolean observing;
    private boolean sessionsReadable;
    private String preference;
    private long epoch, revision, bindingGeneration, browserGeneration, sourceActivityAt;
    private volatile long persistRevision;
    private volatile String origin = "empty";
    private MediaBrowser browser;
    private Runnable browserFallback;
    private final Runnable artworkRetry = this::loadArtwork;
    private final Runnable persist = this::persistLatest;

    private MediaPlaybackRepository(Context context) {
        this.context = context;
        preference = MediaSourcePrefs.selected(context);
        snapshot = empty(preference);
        sessions = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        // The legacy component name stays stable; its implementation handles every media source.
        access = new ComponentName(context, SpotifySessionAccess.class);
        store = new MediaTrackStore(context);
        artwork = new MediaArtworkLoader(context, this::loadArtwork);
        artwork.start();
        PhotoBackdrop.prefs(context).registerOnSharedPreferenceChangeListener(sourceListener);
        final long loadEpoch = epoch;
        io.execute(() -> {
            MediaTrackStore.Entry entry = store.load();
            if (entry == null) return;
            main.post(() -> {
                try {
                    JSONObject json = new JSONObject(entry.metadataJson);
                    String pkg = text(json.optString("package"), 512);
                    if (json.optInt("version") != 2 || revision != 0
                            || !MediaSourcePolicy.restoreAllowed(json.optString("preference"), preference,
                                pkg, context.getPackageName(), loadEpoch, epoch, snapshot.hasTrack)) return;
                    if (!MediaSourcePrefs.installed(context, pkg)) return;
                    String title = text(json.optString("title"), 512);
                    if (!MediaTrackPolicy.isTrackTitle(pkg, MediaSourcePrefs.label(context, pkg), title,
                            json.optString("artist"), json.optLong("duration"))) return;
                    // Authenticated artwork URLs and provider media IDs are deliberately RAM-only.
                    snapshot = new Snapshot(pkg, title, text(json.optString("artist"), 512),
                        text(json.optString("album"), 512), "", "", json.optLong("duration"), entry.cover,
                        MediaTrackPolicy.restored(json.optLong("position"), json.optLong("duration"), SystemClock.elapsedRealtime()));
                    origin = "cache"; notifyChanged();
                } catch (Exception ignored) { }
            });
        });
        refresh();
    }

    Snapshot snapshot() { if (Looper.myLooper() == Looper.getMainLooper()) syncPreference(); return snapshot; }
    void subscribe(Runnable changed) { if (!listeners.contains(changed)) listeners.add(changed); }
    void unsubscribe(Runnable changed) { listeners.remove(changed); }
    List<String> activeSourcePackages() { return new ArrayList<>(activePackages); }
    boolean hasSessionAccess() { return sessionsReadable; }
    void selectSource(String packageName) { MediaSourcePrefs.setSelected(context, packageName); refresh(); }

    private static Snapshot empty(String pkg) {
        return new Snapshot(pkg, "", "", "", "", "", 0, null, MediaTrackPolicy.restored(0, 0, 0));
    }
    private void syncPreference() {
        String selected = MediaSourcePrefs.selected(context);
        if (selected.equals(preference)) return;
        preference = selected;
        HomeReturnGuard.cancelCurrent("media-source-changed");
        finishBrowser(false, ""); detachController();
        invalidateSnapshot(selected);
        notifyChanged();
    }
    private void invalidateSnapshot(String pkg) {
        epoch++; revision++; persistRevision++;
        main.removeCallbacks(persist); main.removeCallbacks(artworkRetry);
        artwork.get(""); snapshot = empty(pkg); origin = "empty"; sourceActivityAt = 0;
        io.execute(store::clear);
    }
    private void detachController() {
        bindingGeneration++;
        if (controller != null && callback != null) try { controller.unregisterCallback(callback); }
        catch (RuntimeException ignored) { }
        controller = null; callback = null; activeMember = false;
    }

    void refresh() {
        syncPreference();
        if (sessions == null) { sessionsReadable = false; freeze(); return; }
        try {
            if (!observing) {
                sessions.addOnActiveSessionsChangedListener(sessionListener, access, main); observing = true;
            }
            List<MediaController> current = sessions.getActiveSessions(access);
            sessionsReadable = true;
            sessionsChanged(current);
        } catch (SecurityException | IllegalStateException ignored) {
            sessionsReadable = false;
            finishBrowser(false, "");
            activeTokens.clear(); activePackages.clear(); activeMember = false; freeze();
        }
    }
    void listenerDisconnected() {
        sessionsReadable = false;
        finishBrowser(false, "");
        if (observing && sessions != null) try { sessions.removeOnActiveSessionsChangedListener(sessionListener); }
        catch (RuntimeException ignored) { }
        observing = false; activeTokens.clear(); activePackages.clear();
        detachController(); freeze();
    }

    private void sessionsChanged(List<MediaController> list) {
        syncPreference();
        activeTokens.clear(); activePackages.clear();
        List<MediaController> usable = new ArrayList<>();
        List<MediaSourcePolicy.Candidate> candidates = new ArrayList<>();
        if (list != null) for (MediaController candidate : list) try {
            String pkg = candidate.getPackageName();
            if (!MediaSourcePolicy.accepts("", pkg, context.getPackageName())) continue;
            activeTokens.add(candidate.getSessionToken()); activePackages.add(pkg);
            PlaybackState state = candidate.getPlaybackState();
            MediaMetadata metadata = candidate.getMetadata();
            boolean playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
            // A paused empty Bluetooth/system session must not replace the last real player in Auto.
            if (preference.isEmpty() && !playing && metadataTitle(metadata).isEmpty()
                    && (controller == null || !controller.getSessionToken().equals(candidate.getSessionToken()))) continue;
            usable.add(candidate);
            candidates.add(new MediaSourcePolicy.Candidate(pkg, candidate.getSessionToken().toString(), playing,
                Math.max(state == null ? 0 : state.getLastPositionUpdateTime(),
                    controller != null && controller.getSessionToken().equals(candidate.getSessionToken()) ? sourceActivityAt : 0)));
        } catch (RuntimeException ignored) { }
        if (!preference.isEmpty() && !activePackages.contains(preference) && !MediaSourcePrefs.installed(context, preference)) {
            MediaSourcePrefs.setSelected(context, ""); syncPreference();
        }
        if (preference.isEmpty() && !snapshot.sourcePackage.isEmpty()
                && !activePackages.contains(snapshot.sourcePackage) && !MediaSourcePrefs.installed(context, snapshot.sourcePackage)) {
            detachController(); invalidateSnapshot("");
        }
        // Retain the genuinely latest paused source even when Android unlists it.
        // Its stale raw PLAYING flag never participates as a playing candidate.
        if (controller != null && !activeTokens.contains(controller.getSessionToken())) {
            if (activeMember) sourceActivityAt = SystemClock.elapsedRealtime();
            usable.add(controller);
            candidates.add(new MediaSourcePolicy.Candidate(controller.getPackageName(),
                controller.getSessionToken().toString(), false, sourceActivityAt));
        }
        String token = controller == null ? "" : controller.getSessionToken().toString();
        int selected = MediaSourcePolicy.choose(preference, token, candidates);
        if (selected >= 0) attach(usable.get(selected), "session");
        activeMember = controller != null && activeTokens.contains(controller.getSessionToken());
        readController();
    }

    void notification(StatusBarNotification notification) {
        syncPreference();
        if (notification == null) return;
        String pkg = notification.getPackageName();
        if (!MediaSourcePolicy.accepts(preference, pkg, context.getPackageName())) return;
        // Notifications are only a token-recovery route, never an Auto source-selection signal.
        if (controller != null || (preference.isEmpty() && !snapshot.sourcePackage.isEmpty()
                && !snapshot.sourcePackage.equals(pkg))) return;
        try {
            MediaSession.Token token = notification.getNotification().extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
            if (token == null) return;
            MediaController rescued = new MediaController(context, token);
            if (pkg.equals(rescued.getPackageName())) attach(rescued, "notification");
        } catch (RuntimeException ignored) { }
    }

    private void attach(MediaController next, String selectedOrigin) {
        String pkg = next.getPackageName();
        if (!MediaSourcePolicy.accepts(preference, pkg, context.getPackageName())) return;
        if (controller != null && controller.getSessionToken().equals(next.getSessionToken())) return;
        boolean changedPackage = !snapshot.sourcePackage.equals(pkg);
        detachController();
        if (changedPackage) {
            // A validated browser connection must stay bound until its Play command is queued.
            if (!"browser".equals(selectedOrigin)) finishBrowser(false, "");
            invalidateSnapshot(pkg);
        }
        controller = next; origin = selectedOrigin;
        activeMember = activeTokens.contains(next.getSessionToken());
        long generation = ++bindingGeneration;
        callback = new MediaController.Callback() {
            private boolean current() { return controller == next && bindingGeneration == generation; }
            @Override public void onMetadataChanged(MediaMetadata metadata) { if (current()) { syncPreference(); if (current()) readController(); } }
            @Override public void onPlaybackStateChanged(PlaybackState state) { if (current()) { syncPreference(); if (current()) readController(); } }
            @Override public void onSessionDestroyed() {
                if (!current()) return;
                detachController(); freeze(); refresh();
            }
        };
        next.registerCallback(callback, main); readController();
    }

    private void freeze() {
        Snapshot old = snapshot; long now = SystemClock.elapsedRealtime();
        snapshot = new Snapshot(old.sourcePackage, old.title, old.artist, old.album, old.mediaId, old.artUri,
            old.durationMs, old.cover, MediaTrackPolicy.restored(old.positionAt(now), old.durationMs, now));
        if (old.playing && old.hasTrack) { revision++; queuePersist(); }
        notifyChanged();
    }
    private void readController() {
        Snapshot old = snapshot;
        if (controller == null) { freeze(); return; }
        if (!MediaSourcePolicy.accepts(preference, controller.getPackageName(), context.getPackageName())) return;
        MediaMetadata metadata; PlaybackState state;
        try { metadata = controller.getMetadata(); state = controller.getPlaybackState(); }
        catch (RuntimeException ignored) { activeMember = false; freeze(); return; }
        String pkg = controller.getPackageName();
        String title = metadataTitle(metadata), artist = old.artist, album = old.album;
        String mediaId = old.mediaId, uri = old.artUri;
        long duration = old.durationMs; Bitmap cover = old.cover; boolean newTrack = false;
        if (MediaTrackPolicy.isTrackTitle(pkg, MediaSourcePrefs.label(context, pkg), title,
                metadataArtist(metadata),
                metadata == null ? 0 : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION))) {
            artist = metadataArtist(metadata);
            album = text(metadata.getString(MediaMetadata.METADATA_KEY_ALBUM), 512);
            mediaId = text(metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID), 2048);
            duration = Math.max(0, metadata.getLong(MediaMetadata.METADATA_KEY_DURATION));
            String nextUri = text(metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI), 4096);
            if (nextUri.isEmpty()) nextUri = text(metadata.getString(MediaMetadata.METADATA_KEY_ART_URI), 4096);
            if (nextUri.isEmpty() && !SPOTIFY_TV.equals(pkg)) nextUri = text(metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI), 4096);
            String key = MediaTrackPolicy.trackKey(pkg, mediaId, title, artist, album, duration);
            boolean restoredSameTrack = old.mediaId.isEmpty() && old.artUri.isEmpty() && old.sourcePackage.equals(pkg)
                && old.title.equals(title) && old.artist.equals(artist) && old.album.equals(album) && old.durationMs == duration;
            newTrack = !old.hasTrack || (!old.trackKey.equals(key) && !restoredSameTrack);
            if (newTrack || (!nextUri.isEmpty() && !old.artUri.isEmpty() && !old.artUri.equals(nextUri))) cover = null;
            uri = !newTrack && nextUri.isEmpty() ? old.artUri : nextUri;
            Bitmap embedded = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (embedded == null) embedded = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (embedded == null && !SPOTIFY_TV.equals(pkg)) embedded = metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if (embedded != null && cover == null) cover = embedded;
        } else title = old.title;
        long now = SystemClock.elapsedRealtime();
        MediaTrackPolicy.Progress progress = MediaTrackPolicy.update(old.progress, activeMember,
            state != null && state.getState() == PlaybackState.STATE_PLAYING,
            state == null ? old.positionAt(now) : state.getPosition(), state == null ? 0 : state.getLastPositionUpdateTime(),
            state == null ? 0 : state.getPlaybackSpeed(), now, duration, newTrack);
        Snapshot next = new Snapshot(pkg, title, artist, album, mediaId, uri, duration, cover, progress);
        boolean durable = !old.trackKey.equals(next.trackKey) || old.cover != cover || old.durationMs != duration
            || (old.playing && !next.playing);
        snapshot = next;
        if (next.playing || old.playing != next.playing) sourceActivityAt = now;
        else if (newTrack && state != null) sourceActivityAt = Math.max(sourceActivityAt, state.getLastPositionUpdateTime());
        if (durable && next.hasTrack) { revision++; queuePersist(); }
        notifyChanged(); loadArtwork();
    }
    private static String metadataArtist(MediaMetadata metadata) {
        if (metadata == null) return "";
        String artist = text(metadata.getString(MediaMetadata.METADATA_KEY_ARTIST), 512);
        if (artist.isEmpty()) artist = text(metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE), 512);
        if (artist.isEmpty()) artist = text(metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST), 512);
        return artist;
    }
    private static String metadataTitle(MediaMetadata metadata) {
        if (metadata == null) return "";
        String value = text(metadata.getString(MediaMetadata.METADATA_KEY_TITLE), 512);
        return value.isEmpty() ? text(metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE), 512) : value;
    }

    private void loadArtwork() {
        syncPreference();
        main.removeCallbacks(artworkRetry); Snapshot selected = snapshot;
        if (!selected.hasTrack || selected.artUri.isEmpty()) return;
        Bitmap cover = artwork.get(selected.artUri);
        if (cover != null) {
            Snapshot current = snapshot;
            if (current.trackKey.equals(selected.trackKey) && current.artUri.equals(selected.artUri) && current.cover != cover) {
                snapshot = new Snapshot(current.sourcePackage, current.title, current.artist, current.album,
                    current.mediaId, current.artUri, current.durationMs, cover, current.progress);
                revision++; queuePersist(); notifyChanged();
            }
        } else main.postDelayed(artworkRetry, 10_000);
    }
    private void queuePersist() { persistRevision++; main.removeCallbacks(persist); main.postDelayed(persist, 300); }
    private void persistLatest() {
        Snapshot selected = snapshot; if (!selected.hasTrack) return;
        long selectedRevision = persistRevision;
        try {
            // Artwork addresses/media IDs can contain provider auth queries. They never enter the disk cache.
            String json = new JSONObject().put("version", 2).put("preference", preference).put("package", selected.sourcePackage)
                .put("title", selected.title).put("artist", selected.artist).put("album", selected.album)
                .put("duration", selected.durationMs).put("position", selected.positionAt(SystemClock.elapsedRealtime())).toString();
            io.execute(() -> { if (selectedRevision == persistRevision) store.save(json, selected.cover); });
        } catch (Exception ignored) { }
    }

    /** The result only authorizes the existing Spotify-specific foreground compatibility workaround. */
    boolean transport(int action) {
        syncPreference();
        if (!sessionsReadable) { finishBrowser(false, ""); return false; }
        String pkg = controller == null ? (preference.isEmpty() ? snapshot.sourcePackage : preference) : controller.getPackageName();
        boolean spotifyPlay = SPOTIFY_TV.equals(pkg) && HomeReturnPolicy.controllerPlay(action,
            controller != null, snapshot.hasTrack, snapshot.playing);
        if (controller == null) {
            if (pkg.isEmpty()) openPicker(); else if (action == 1) browseAndPlay(pkg); else AppOpener.open(context, pkg);
            return false;
        }
        if (!MediaSourcePolicy.accepts(preference, pkg, context.getPackageName())) return false;
        finishBrowser(false, "");
        try {
            // Spotify TV retains stale PLAYING after focus loss. The addressed PLAY key bypasses toggle semantics.
            if (spotifyPlay && !activeMember) {
                long now = SystemClock.uptimeMillis();
                boolean sent = controller.dispatchMediaButtonEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                controller.dispatchMediaButtonEvent(new KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                if (sent) return true;
            }
            MediaController.TransportControls controls = controller.getTransportControls();
            if (action == 0) controls.skipToPrevious(); else if (action == 2) controls.skipToNext();
            else if (snapshot.playing) controls.pause(); else controls.play();
            return spotifyPlay;
        } catch (RuntimeException ignored) { AppOpener.open(context, pkg); return false; }
    }
    /** Cancel a deferred cold-player Play when the user navigates elsewhere. Retained sessions stay intact. */
    void cancelPendingPlay() { finishBrowser(false, ""); }
    void openCurrentApp() {
        syncPreference(); String pkg = preference.isEmpty() ? snapshot.sourcePackage : preference;
        if (pkg.isEmpty()) openPicker(); else AppOpener.open(context, pkg);
    }
    private void openPicker() {
        context.startActivity(new Intent(context, MediaSourcePickerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    PendingIntent getSessionActivity(String packageName) {
        try {
            if (controller == null || !packageName.equals(controller.getPackageName())) return null;
            PendingIntent intent = controller.getSessionActivity();
            return intent != null && packageName.equals(intent.getCreatorPackage()) ? intent : null;
        } catch (RuntimeException ignored) { return null; }
    }

    private void browseAndPlay(String pkg) {
        if (browser != null) return;
        List<ResolveInfo> services = context.getPackageManager().queryIntentServices(
            new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg), 0);
        ComponentName service = null;
        for (ResolveInfo info : services) if (info.serviceInfo != null && info.serviceInfo.enabled
                && info.serviceInfo.exported && pkg.equals(info.serviceInfo.packageName)) {
            service = new ComponentName(pkg, info.serviceInfo.name); break;
        }
        if (service == null) { AppOpener.open(context, pkg); return; }
        long attempt = ++browserGeneration, selectedEpoch = epoch;
        browser = new MediaBrowser(context, service, new MediaBrowser.ConnectionCallback() {
            private boolean current() { syncPreference(); return MediaSourcePolicy.pendingPlayMatches(attempt, browserGeneration,
                browser != null, preference, pkg, context.getPackageName(), selectedEpoch, epoch); }
            @Override public void onConnected() {
                if (!current()) return;
                try {
                    MediaController rescued = new MediaController(context, browser.getSessionToken());
                    if (!pkg.equals(rescued.getPackageName()) || !MediaSourcePolicy.accepts(preference, pkg, context.getPackageName())) {
                        finishBrowser(true, pkg); return;
                    }
                    attach(rescued, "browser");
                    // Queue Play before unbinding: bind-only services can be destroyed on disconnect.
                    rescued.getTransportControls().play();
                    finishBrowser(false, ""); refresh();
                } catch (RuntimeException ignored) {
                    if (browser != null) finishBrowser(true, pkg);
                    else if (MediaSourcePolicy.accepts(preference, pkg, context.getPackageName())) AppOpener.open(context, pkg);
                }
            }
            @Override public void onConnectionFailed() { if (current()) finishBrowser(true, pkg); }
            @Override public void onConnectionSuspended() { if (current()) finishBrowser(true, pkg); }
        }, null);
        browserFallback = () -> {
            syncPreference();
            if (MediaSourcePolicy.pendingPlayMatches(attempt, browserGeneration, browser != null,
                    preference, pkg, context.getPackageName(), selectedEpoch, epoch)) finishBrowser(true, pkg);
        };
        main.postDelayed(browserFallback, 2500);
        try { browser.connect(); } catch (RuntimeException ignored) { finishBrowser(true, pkg); }
    }
    private void finishBrowser(boolean fallback, String pkg) {
        if (browser == null) return;
        browserGeneration++; MediaBrowser pending = browser; browser = null;
        main.removeCallbacks(browserFallback); browserFallback = null;
        try { pending.disconnect(); } catch (RuntimeException ignored) { }
        if (fallback && MediaSourcePolicy.accepts(preference, pkg, context.getPackageName())) AppOpener.open(context, pkg);
    }

    void dump(PrintWriter writer) {
        Snapshot current = snapshot;
        writer.println("MediaRepository hasTrack=" + current.hasTrack + " hasController=" + (controller != null)
            + " auto=" + preference.isEmpty() + " activeMember=" + activeMember + " effectivePlaying=" + current.playing
            + " positionMs=" + current.positionAt(SystemClock.elapsedRealtime()) + " hasCover=" + (current.cover != null)
            + " origin=" + origin);
        HomeReturnGuard.dumpCurrent(writer);
    }
    private void notifyChanged() { for (Runnable listener : new ArrayList<>(listeners)) listener.run(); }
    private static String text(String value, int limit) {
        if (value == null) return ""; value = value.trim(); return value.length() <= limit ? value : value.substring(0, limit);
    }
}
