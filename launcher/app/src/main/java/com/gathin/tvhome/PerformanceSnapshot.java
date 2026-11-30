package com.gathin.tvhome;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Debug;
import android.os.StatFs;
import android.text.format.Formatter;

/** On-demand measurements only; never a periodic monitor or a claim of freed RAM. */
final class PerformanceSnapshot {
    final long availableRam, totalRam, appPss, availableStorage, totalStorage, cacheBytes, imageCacheBytes;
    final boolean lowMemory, cacheIncomplete;
    private PerformanceSnapshot(ActivityManager.MemoryInfo memory, Debug.MemoryInfo process,
            StatFs storage, OwnCache.Result cache) {
        availableRam = memory.availMem; totalRam = memory.totalMem; lowMemory = memory.lowMemory;
        appPss = process.getTotalPss() * 1024L;
        availableStorage = storage.getAvailableBytes(); totalStorage = storage.getTotalBytes();
        cacheBytes = cache.bytes; cacheIncomplete = cache.incomplete;
        imageCacheBytes = PerformancePrefs.imageCacheBytes();
    }
    static PerformanceSnapshot read(Context context) throws Exception {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) throw new IllegalStateException("Memory service unavailable");
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo(); manager.getMemoryInfo(memory);
        Debug.MemoryInfo process = new Debug.MemoryInfo(); Debug.getMemoryInfo(process);
        return new PerformanceSnapshot(memory, process, new StatFs(context.getFilesDir().getPath()), OwnCache.inspect(context.getCacheDir()));
    }
    static String size(Context context, long bytes) { return Formatter.formatShortFileSize(context, Math.max(0, bytes)); }
}
