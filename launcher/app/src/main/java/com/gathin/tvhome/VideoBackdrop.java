package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;
import android.view.PixelCopy;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native video with a retained frame covering every prepare, seek and surface replacement. */
final class VideoBackdrop extends SceneBackdrop implements SurfaceHolder.Callback {
    private static final int MAX_COPY_ATTEMPTS = 3, RETIRE_DEADLINE_MS = 140;
    private static final LruCache<String, Bitmap> POSTERS = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private static final class SavedFrame {
        final Bitmap bitmap;
        final long position;
        SavedFrame(Bitmap bitmap, long position) { this.bitmap = bitmap; this.position = position; }
    }
    // Two UI-sized ARGB frames at most: 2 * 1920 * 1080 * 4 bytes, independent Home/saver keys.
    private static final Map<String, SavedFrame> SAVED = new LinkedHashMap<String, SavedFrame>(3, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, SavedFrame> eldest) { return size() > 2; }
    };

    private final Context context;
    private final FrameLayout container;
    private final SurfaceView surface;
    private final ImageView poster;
    private final int selected;
    private final String videoAsset, posterAsset, thumbAsset, cacheKey;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final VideoFrameGate frames = new VideoFrameGate();
    private SilentVideoPlayer player;
    // Main-thread ownership persists until the worker has actually stopped every producer.
    private final Set<SilentVideoPlayer> releasing=new HashSet<>();
    private boolean resetSurfaceAfterRelease,prepareAfterRelease,closedCleanup;
    private Runnable timeout, copyRetry, firstRevealFrame, secondRevealFrame;
    private Runnable surfaceActivation, coverCommitCallback;
    private ViewTreeObserver coverObserver;
    private ViewTreeObserver.OnDrawListener coverDrawListener;
    private Retirement retiring;
    private Bitmap frozenFrame;
    private long resumePosition, surfaceEpoch, activationEpoch;
    private boolean activationPending;
    private boolean active, closed, surfaceReady, playbackStarted, awaitingSeek, gotRenderSignal;
    private int attempts, copyAttempts;

    private static final class Retirement {
        final SilentVideoPlayer player;
        final long surfaceEpoch, position;
        Runnable deadline;
        Retirement(SilentVideoPlayer player, long surfaceEpoch, long position) {
            this.player = player; this.surfaceEpoch = surfaceEpoch; this.position = position;
        }
    }

    VideoBackdrop(Context context, FrameLayout root, boolean ambient) {
        this.context = context;
        selected = LiveWallpapers.selected(context, ambient);
        videoAsset = LiveWallpapers.asset(context, selected);
        posterAsset = LiveWallpapers.poster(context, selected);
        thumbAsset = LiveWallpapers.thumb(context, selected);
        cacheKey = (ambient ? "saver:" : "home:") + videoAsset;
        container = new FrameLayout(context);
        container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        container.setFocusable(false);
        root.addView(container, 0, new FrameLayout.LayoutParams(-1, -1));
        surface = new SurfaceView(context);
        // The first window buffer must contain the opaque cover, not an empty native surface.
        surface.setVisibility(View.INVISIBLE);
        surface.setFocusable(false);
        surface.setClickable(false);
        surface.getHolder().addCallback(this);
        container.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        poster = new ImageView(context);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        container.addView(poster, new FrameLayout.LayoutParams(-1, -1));
        synchronized (SAVED) {
            SavedFrame saved = SAVED.get(cacheKey);
            if (saved != null) { frozenFrame = saved.bitmap; resumePosition = saved.position; }
        }
        if (frozenFrame != null) poster.setImageBitmap(frozenFrame);
        else loadPoster();
    }

    private void loadPoster() {
        Bitmap cached = POSTERS.get(posterAsset);
        if (cached != null) { poster.setImageBitmap(cached); return; }
        try (InputStream in = context.getAssets().open(thumbAsset)) {
            poster.setImageBitmap(BitmapFactory.decodeStream(in));
        } catch (Exception | OutOfMemoryError ignored) {}
        decoder.execute(() -> {
            Bitmap bitmap = null;
            try {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                try (InputStream in = context.getAssets().open(posterAsset)) { BitmapFactory.decodeStream(in, null, options); }
                options.inSampleSize = 1;
                while (options.outWidth / options.inSampleSize > 1920
                        || options.outHeight / options.inSampleSize > 1080) options.inSampleSize *= 2;
                options.inJustDecodeBounds = false;
                options.inPreferredConfig = Bitmap.Config.RGB_565;
                try (InputStream in = context.getAssets().open(posterAsset)) { bitmap = BitmapFactory.decodeStream(in, null, options); }
            } catch (Exception | OutOfMemoryError failure) { Log.w("TclVideo", "Poster unavailable", failure); }
            final Bitmap result = bitmap;
            handler.post(() -> {
                if (result != null) POSTERS.put(posterAsset, result);
                // A slow packaged-poster decode must never replace an actual retained video frame.
                if (!closed && frozenFrame == null && result != null) poster.setImageBitmap(result);
            });
        });
    }

    private boolean visible() {
        return active && !closed && surface.getVisibility() == View.VISIBLE
            && surfaceReady && surface.getHolder().getSurface().isValid()
            && container.getWindowVisibility() == View.VISIBLE && container.isShown();
    }
    private boolean windowActive() {
        return active && !closed && container.getWindowVisibility() == View.VISIBLE && container.isShown();
    }
    private void clearCoverObserver() {
        ViewTreeObserver observer = coverObserver;
        if (observer != null && !observer.isAlive()) observer = poster.getViewTreeObserver();
        if (observer != null && observer.isAlive()) {
            if (coverDrawListener != null) observer.removeOnDrawListener(coverDrawListener);
            if (coverCommitCallback != null && Build.VERSION.SDK_INT >= 29) {
                observer.unregisterFrameCommitCallback(coverCommitCallback);
            }
        }
        coverObserver = null;
        coverDrawListener = null;
        coverCommitCallback = null;
    }
    private void cancelSurfaceActivation() {
        activationEpoch++;
        activationPending = false;
        if (surfaceActivation != null) { poster.removeCallbacks(surfaceActivation); surfaceActivation = null; }
        clearCoverObserver();
    }
    private void hideSurface() {
        if(!releasing.isEmpty()){resetSurfaceAfterRelease=true;return;}
        surfaceReady = false;
        if (surface.getVisibility() != View.INVISIBLE) surface.setVisibility(View.INVISIBLE);
    }
    private void activateAfterCoverDraw() {
        if (!active || closed || retiring != null || player != null || activationPending || !releasing.isEmpty()) return;
        cancelSurfaceActivation();
        showCover();
        hideSurface();
        final long token = activationEpoch;
        activationPending = true;
        surfaceActivation = () -> {
            if (token != activationEpoch || !activationPending || !windowActive() || retiring != null || !releasing.isEmpty()) return;
            activationPending = false;
            surfaceActivation = null;
            surface.setVisibility(View.VISIBLE);
            prepare();
        };
        Runnable committed = () -> handler.post(() -> {
            if (token != activationEpoch || !activationPending || !windowActive()) return;
            clearCoverObserver();
            if (surfaceActivation != null) poster.postOnAnimation(surfaceActivation);
        });
        coverObserver = poster.getViewTreeObserver();
        if (Build.VERSION.SDK_INT >= 29 && poster.isHardwareAccelerated()) {
            coverCommitCallback = committed;
            coverObserver.registerFrameCommitCallback(coverCommitCallback);
        } else {
            coverDrawListener = new ViewTreeObserver.OnDrawListener() {
                private boolean submitted;
                @Override public void onDraw() {
                    if (!submitted && token == activationEpoch && activationPending) {
                        submitted = true;
                        committed.run();
                    }
                }
            };
            coverObserver.addOnDrawListener(coverDrawListener);
        }
        poster.postInvalidateOnAnimation();
    }
    private boolean current(SilentVideoPlayer instance, long token) {
        return !closed && player == instance && frames.current(token, surfaceEpoch);
    }
    private void remember(Bitmap bitmap, long position) {
        if (bitmap != null) frozenFrame = bitmap;
        resumePosition = Math.max(0, position);
        synchronized (SAVED) { SAVED.put(cacheKey, new SavedFrame(frozenFrame, resumePosition)); }
    }
    private long position(SilentVideoPlayer source) {
        try { return Math.max(0, source.getCurrentPosition()); }
        catch (RuntimeException ignored) { return resumePosition; }
    }
    private Bitmap copyTarget() {
        int width = surface.getWidth(), height = surface.getHeight();
        if (width <= 0 || height <= 0) return null;
        double ratio = Math.min(1d, Math.min(1920d / width, 1080d / height));
        try { return Bitmap.createBitmap(Math.max(1, (int) (width * ratio)),
            Math.max(1, (int) (height * ratio)), Bitmap.Config.ARGB_8888); }
        catch (RuntimeException | OutOfMemoryError failure) {
            Log.w("TclVideo", "Frame snapshot unavailable; retaining existing cover", failure);
            return null;
        }
    }
    private static void discard(Bitmap bitmap) {
        // Only unpublished destinations, after their asynchronous PixelCopy has finished.
        if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
    }

    private void prepare() {
        if (!visible() || player != null || retiring != null || attempts >= 2) return;
        if(!releasing.isEmpty()){prepareAfterRelease=true;return;}
        handler.removeCallbacks(retry);
        attempts++;
        showCover();
        copyAttempts = 0;
        gotRenderSignal = playbackStarted = awaitingSeek = false;
        final long token = frames.begin(surfaceEpoch);
        final SilentVideoPlayer next;
        try { next = new SilentVideoPlayer(context, cacheKey); }
        catch (RuntimeException failure) {
            Log.w("TclVideo", "Video player unavailable; retaining poster", failure);
            if (visible() && attempts < 2) handler.postDelayed(retry, 2500);
            return;
        }
        player = next;
        next.setOnPreparedListener(source -> {
            if (!current(source, token)) return;
            if (!visible()) { releasePlayer(); return; }
            try {
                source.setLooping(true);
                source.setVideoScalingMode(SilentVideoPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                int duration = source.getDuration();
                long target = duration > 0 ? resumePosition % duration : resumePosition;
                if (target > 0) {
                    awaitingSeek = true;
                    frames.seeking(token);
                    source.seekTo(target, SilentVideoPlayer.SEEK_CLOSEST);
                } else startPlayback(source, token);
            } catch (RuntimeException failure) { fail(source, token, "Prepare/seek failed"); }
        });
        next.setOnSeekCompleteListener(source -> {
            if (current(source, token) && awaitingSeek) startPlayback(source, token);
        });
        next.setOnInfoListener((source, what, extra) -> {
            if (!current(source, token) || what != SilentVideoPlayer.MEDIA_INFO_VIDEO_RENDERING_START) return false;
            if (!visible()) { releasePlayer(); return true; }
            frames.renderingStarted(token);
            if (!gotRenderSignal) {
                gotRenderSignal = true;
                String codec = source.getCodecName();
                Log.i("TclVideo", "Video rendering scene " + (selected + 1) + "; decoder=" + codec);
            }
            // A preview signal during seek is retained, but cannot reveal a pre-seek frame.
            if (playbackStarted && !awaitingSeek) copyForReveal(source, token);
            return true;
        });
        next.setOnErrorListener((source, what, extra) -> { fail(source, token, "Video error " + what + "/" + extra); return true; });
        try (AssetFileDescriptor file = context.getAssets().openFd(videoAsset)) {
            next.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            next.setSurface(surface.getHolder().getSurface());
            timeout = () -> {
                if (current(next, token) && !frames.isRevealed()) fail(next, token, "First frame handoff timed out");
            };
            handler.postDelayed(timeout, 12000);
            next.prepareAsync();
        } catch (Exception failure) { fail(next, token, "Video unavailable"); }
    }

    private void startPlayback(SilentVideoPlayer source, long token) {
        if (!current(source, token)) return;
        if (!visible()) { releasePlayer(); return; }
        if (playbackStarted || !frames.start(token)) return;
        awaitingSeek = false;
        playbackStarted = true;
        try { source.start(); }
        catch (RuntimeException failure) { fail(source, token, "Start failed"); return; }
        // Some players send their sole rendering-start event while seeking in Prepared state.
        // Let post-seek output advance before querying a fresh buffer; never await another INFO.
        if (frames.mayCopy(token)) scheduleCopy(source, token);
    }

    private void scheduleCopy(SilentVideoPlayer source, long token) {
        if (copyRetry != null) handler.removeCallbacks(copyRetry);
        copyRetry = new Runnable() {
            @Override public void run() {
                if (copyRetry != this || !current(source, token)) return;
                copyRetry = null;
                copyForReveal(source, token);
            }
        };
        handler.postDelayed(copyRetry, 80);
    }

    private void copyForReveal(SilentVideoPlayer source, long token) {
        if (!current(source, token)) return;
        if (!visible()) { releasePlayer(); return; }
        VideoFrameGate.Copy copy = frames.requestCopy(token, surfaceEpoch);
        if (copy == null) return;
        copyAttempts++;
        Bitmap target = copyTarget();
        if (target == null) { frames.finishCopy(copy); fail(source, token, "No frame snapshot memory"); return; }
        try {
            PixelCopy.request(surface, target, result -> {
                if (!frames.finishCopy(copy) || !current(source, token)) { discard(target); return; }
                if (!visible()) { discard(target); releasePlayer(); return; }
                if (result != PixelCopy.SUCCESS) {
                    discard(target);
                    if (copyAttempts < MAX_COPY_ATTEMPTS) scheduleCopy(source, token);
                    else fail(source, token, "Frame copy failed " + result);
                    return;
                }
                remember(target, position(source));
                if (frames.beginReveal(copy)) revealAfterFrames(source, token, copy);
            }, handler);
        } catch (RuntimeException | OutOfMemoryError failure) {
            frames.finishCopy(copy);
            discard(target);
            fail(source, token, "Frame copy unavailable");
        }
    }

    private void revealAfterFrames(SilentVideoPlayer source, long token, VideoFrameGate.Copy copy) {
        firstRevealFrame = () -> {
            if (!current(source, token) || !frames.mayReveal(copy)) return;
            firstRevealFrame = null;
            if (!visible()) { releasePlayer(); return; }
            secondRevealFrame = () -> {
                if (!current(source, token) || !frames.mayReveal(copy)) return;
                secondRevealFrame = null;
                if (!visible()) { releasePlayer(); return; }
                // SurfaceView alpha is deliberately untouched on Android 11.
                poster.animate().alpha(0f).setDuration(160).setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        if (!current(source, token) || !frames.mayReveal(copy)) return;
                        if (!visible()) { releasePlayer(); return; }
                        if (!frames.revealed(copy)) return;
                        poster.setVisibility(View.GONE);
                        poster.setAlpha(1f);
                        if (frozenFrame != null) poster.setImageBitmap(frozenFrame);
                        cancelTimeout();
                        Log.i("TclVideo", "Cover revealed scene " + (selected + 1) + "; resumed_ms=" + resumePosition);
                    }
                }).start();
            };
            poster.postOnAnimation(secondRevealFrame);
        };
        poster.postOnAnimation(firstRevealFrame);
    }

    private void fail(SilentVideoPlayer source, long token, String reason) {
        if (!current(source, token)) return;
        Log.w("TclVideo", reason + "; retaining frame for scene " + (selected + 1));
        releasePlayer();
        if (visible() && attempts < 2) handler.postDelayed(retry, 2500);
    }
    private final Runnable retry = this::prepare;

    private void cancelTimeout() {
        if (timeout != null) { handler.removeCallbacks(timeout); timeout = null; }
    }
    private void cancelPending() {
        cancelTimeout();
        handler.removeCallbacks(retry);
        if (copyRetry != null) { handler.removeCallbacks(copyRetry); copyRetry = null; }
        if (firstRevealFrame != null) { poster.removeCallbacks(firstRevealFrame); firstRevealFrame = null; }
        if (secondRevealFrame != null) { poster.removeCallbacks(secondRevealFrame); secondRevealFrame = null; }
    }
    private void cancelCoverAnimation() {
        // Cancelled animations may call onAnimationEnd: remove its listener before cancelling.
        poster.animate().setListener(null);
        poster.animate().cancel();
    }
    private void showCover() {
        cancelCoverAnimation();
        if (frozenFrame != null) poster.setImageBitmap(frozenFrame);
        poster.setAlpha(1f);
        poster.setVisibility(View.VISIBLE);
    }
    private static void detach(SilentVideoPlayer source) {
        source.setOnPreparedListener(null);
        source.setOnSeekCompleteListener(null);
        source.setOnInfoListener(null);
        source.setOnErrorListener(null);
    }
    private void release(SilentVideoPlayer source) {
        if (source == null) return;
        detach(source);
        if(!releasing.add(source))return;
        source.release(()->{
            // Always remove this instance, even if the surface epoch or closed state changed.
            releasing.remove(source);afterReleases();
        });
    }
    private void afterReleases(){
        if(!releasing.isEmpty())return;
        if(closed){
            if(closedCleanup)return;closedCleanup=true;
            hideSurface();surface.getHolder().removeCallback(this);
            poster.setImageDrawable(null);frozenFrame=null;decoder.shutdownNow();
        }else if(resetSurfaceAfterRelease){
            resetSurfaceAfterRelease=false;prepareAfterRelease=false;hideSurface();
            if(active)activateAfterCoverDraw();
        }else if(prepareAfterRelease){prepareAfterRelease=false;prepare();}
    }
    private void releasePlayer() {
        if (player != null && playbackStarted) remember(null, position(player));
        frames.invalidate();
        cancelPending();
        showCover();
        SilentVideoPlayer previous = player;
        player = null;
        playbackStarted = awaitingSeek = gotRenderSignal = false;
        release(previous);
    }

    private void finishRetirement() {
        Retirement previous = retiring;
        retiring = null;
        if (previous != null) {
            handler.removeCallbacks(previous.deadline);
            // Also covers deadline/cancellation paths where PixelCopy could not supply a new frame.
            showCover();
            resetSurfaceAfterRelease=true;
            release(previous.player);
        }
    }
    private void retirePlayer() {
        finishRetirement();
        SilentVideoPlayer previous = player;
        boolean capture = previous != null && playbackStarted && gotRenderSignal && surfaceReady
            && surface.getHolder().getSurface().isValid();
        if (previous != null) {
            detach(previous);
            if (capture) {
                try { previous.pause(); }
                catch (RuntimeException ignored) { capture = false; }
            }
            if (playbackStarted) remember(null, position(previous));
        }
        frames.invalidate();
        cancelPending();
        // Retain the actual paused surface until its final copy arrives, not an old first-frame poster.
        cancelCoverAnimation();
        player = null;
        playbackStarted = awaitingSeek = gotRenderSignal = false;
        if (!capture) { showCover();resetSurfaceAfterRelease=true;release(previous);afterReleases();return; }
        Retirement pending = new Retirement(previous, surfaceEpoch, resumePosition);
        retiring = pending;
        pending.deadline = () -> { if (retiring == pending) finishRetirement(); };
        handler.postAtTime(pending.deadline, SystemClock.uptimeMillis() + RETIRE_DEADLINE_MS);
        Bitmap target = copyTarget();
        if (target == null) { finishRetirement(); return; }
        try {
            PixelCopy.request(surface, target, result -> {
                if (retiring != pending || closed || player != null || pending.surfaceEpoch != surfaceEpoch) { discard(target); return; }
                if (result != PixelCopy.SUCCESS) { discard(target); finishRetirement(); return; }
                remember(target, pending.position);
                showCover();
                // Let the opaque cover traverse once; the independent 140ms deadline still caps retention.
                poster.postOnAnimation(() -> poster.postOnAnimation(() -> {
                    if (retiring == pending) finishRetirement();
                }));
            }, handler);
        } catch (RuntimeException | OutOfMemoryError failure) { discard(target); finishRetirement(); }
    }

    @Override void start() {
        if (closed) return;
        if (!active) {
            active = true;
            attempts = 0;
            if (retiring == null && releasing.isEmpty()) activateAfterCoverDraw();
        }
        // A rapid return waits for the already running pause-copy, bounded by its original deadline.
        if (surface.getVisibility() == View.VISIBLE) prepare();
    }
    @Override void stop() {
        if (closed) return;
        active = false;
        cancelSurfaceActivation();
        if (player != null) retirePlayer();
        else {
            frames.invalidate();
            cancelPending();
            if (retiring == null) { showCover();hideSurface(); }
        }
    }
    @Override void close() {
        if (closed) return;
        closed=true;active=false;
        cancelSurfaceActivation();
        releasePlayer();
        finishRetirement();
        afterReleases();
    }
    @Override public void surfaceCreated(SurfaceHolder holder) {
        surfaceEpoch++;
        surfaceReady = true;
        attempts = 0;
        if (player != null) releasePlayer();
        finishRetirement();
        prepare();
    }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { prepare(); }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceEpoch++;
        surfaceReady = false;
        cancelSurfaceActivation();
        releasePlayer();
        finishRetirement();
        // The system can destroy the Surface before an ordinary async completion reaches main.
        // Keep references until their callbacks remove them; never wait for those main callbacks.
        resetSurfaceAfterRelease=false;prepareAfterRelease=false;
        for(SilentVideoPlayer source:releasing.toArray(new SilentVideoPlayer[0]))source.releaseAndWait();
    }
}
