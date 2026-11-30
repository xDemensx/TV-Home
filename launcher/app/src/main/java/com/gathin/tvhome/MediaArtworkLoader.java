package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Main-thread artwork state, bounded shared memory cache and recoverable background loading. */
final class MediaArtworkLoader {
    static void clearMemoryCache() { CACHE.evictAll(); }
    static long cachedBytes() { return CACHE.size(); }
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private final Context context;
    private final Runnable changed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArtworkRequests requests = new ArtworkRequests();
    private Future<?> job;
    private String address = "";
    private Bitmap current;
    private boolean active, closed;

    MediaArtworkLoader(Context context, Runnable changed) {
        this.context = context.getApplicationContext();
        this.changed = changed;
    }

    /** Called by the visible player's regular refresh; failures are retried after a bounded delay. */
    Bitmap get(String requested) {
        String next = supported(requested);
        if (!next.equals(address)) {
            cancelJob();
            requests.select(next);
            address = next;
            current = CACHE.get(next);
        }
        if (!active || closed) return current;
        long token = requests.begin(next, SystemClock.elapsedRealtime());
        if (token < 0) return current;
        if (current != null) {
            requests.complete(token, next, true, SystemClock.elapsedRealtime());
            return current;
        }
        job = worker.submit(() -> {
            Bitmap result = null;
            String error = null;
            // Spotify's own alternate image CDNs serve the same image identifier. On this
            // network i.scdn.co can stall while those endpoints remain reachable.
            for (String candidate : ArtworkSources.candidates(next)) {
                try { result = read(Uri.parse(candidate)); break; }
                catch (Exception e) {
                    error = e.getClass().getSimpleName();
                    if (Thread.currentThread().isInterrupted()) break;
                }
            }
            final Bitmap cover = result;
            final String failure = error;
            handler.post(() -> {
                if (!active || closed || !requests.complete(token, next, cover != null,
                        SystemClock.elapsedRealtime())) return;
                job = null;
                if (cover != null) {
                    CACHE.put(next, cover);
                    current = cover;
                    Log.d("TclArtwork", "Cover ready " + cover.getWidth() + "x" + cover.getHeight());
                } else {
                    Log.w("TclArtwork", "Cover unavailable; will retry (" + failure + ")");
                }
                changed.run();
            });
        });
        return current;
    }

    private static String supported(String requested) {
        if (requested == null || requested.trim().isEmpty()) return "";
        String value = requested.trim();
        String scheme = Uri.parse(value).getScheme();
        return "https".equals(scheme) || "content".equals(scheme) || "android.resource".equals(scheme)
            ? value : "";
    }

    private Bitmap read(Uri uri) throws Exception {
        HttpURLConnection connection = null;
        try {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
            InputStream source;
            if ("https".equals(uri.getScheme())) {
                connection = (HttpURLConnection) new URL(uri.toString()).openConnection();
                connection.setConnectTimeout(6000);
                connection.setReadTimeout(6000);
                connection.setRequestProperty("Accept", "image/jpeg,image/png,image/webp");
                source = connection.getInputStream();
            } else source = context.getContentResolver().openInputStream(uri);
            if (source == null) throw new IOException("Missing cover");
            byte[] data;
            long deadline = SystemClock.elapsedRealtime() + 12000;
            try (InputStream in = source; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted() || SystemClock.elapsedRealtime() > deadline)
                        throw new IOException("Cancelled or timed out");
                    if (bytes.size() + count > 4 * 1024 * 1024) throw new IOException("Cover too large");
                    bytes.write(buffer, 0, count);
                }
                data = bytes.toByteArray();
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid cover");
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (options.outWidth / options.inSampleSize > 512 || options.outHeight / options.inSampleSize > 512)
                options.inSampleSize *= 2;
            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (bitmap == null) throw new IOException("Invalid cover");
            return bitmap;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    void start() { if (!closed) active = true; }

    void stop() {
        active = false;
        requests.suspend();
        cancelJob();
    }

    private void cancelJob() {
        if (job != null) { job.cancel(true); job = null; }
    }

    void close() {
        if (closed) return;
        stop();
        closed = true;
        worker.shutdownNow();
    }
}
