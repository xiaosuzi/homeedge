package com.homeedge.remote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Debug;

public class LeakDetector {
    private static final String TAG = "LeakDetector";

    private static final long CHECK_INTERVAL = 60000;
    private static final long MEMORY_WARNING_THRESHOLD = 50 * 1024 * 1024;
    private static final long MEMORY_CRITICAL_THRESHOLD = 80 * 1024 * 1024;

    private Context context;
    private boolean isMonitoring = false;
    private Handler handler;
    private long startMemory = 0;
    private long lastMemory = 0;
    private int consecutiveGrowthCount = 0;

    private MemoryLeakCallback callback;

    public interface MemoryLeakCallback {
        void onMemoryLeakSuspected(long growth);
        void onMemoryCritical(long usedMemory);
        void onMemoryRecovered();
    }

    public LeakDetector(Context context) {
        this.context = context;
        this.handler = new Handler(Looper.getMainLooper());
    }

    public void setCallback(MemoryLeakCallback callback) {
        this.callback = callback;
    }

    public void startMonitoring() {
        if (isMonitoring) {
            AppLogger.w(TAG, "Already monitoring");
            return;
        }

        isMonitoring = true;
        startMemory = getUsedMemory();
        lastMemory = startMemory;

        AppLogger.i(TAG, String.format("Memory leak detection started. Base memory: %dMB",
                startMemory / 1024 / 1024));

        handler.post(monitoringRunnable);
    }

    private Runnable monitoringRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isMonitoring) return;

            checkMemory();

            handler.postDelayed(this, CHECK_INTERVAL);
        }
    };

    private void checkMemory() {
        long usedMemory = getUsedMemory();
        long maxMemory = getMaxMemory();
        long growth = usedMemory - startMemory;
        long delta = usedMemory - lastMemory;

        lastMemory = usedMemory;

        AppLogger.d(TAG, String.format(
                "Memory check: Used=%dMB, Max=%dMB, Growth=%dMB, Delta=%dKB",
                usedMemory / 1024 / 1024,
                maxMemory / 1024 / 1024,
                growth / 1024 / 1024,
                delta / 1024
        ));

        if (usedMemory > maxMemory * 0.85) {
            AppLogger.e(TAG, "Memory usage critical!");
            if (callback != null) {
                callback.onMemoryCritical(usedMemory);
            }
            triggerGC();
            clearCaches();
        } else if (growth > MEMORY_WARNING_THRESHOLD) {
            consecutiveGrowthCount++;
            AppLogger.w(TAG, String.format(
                    "Potential memory leak! Growth: %dMB, Consecutive: %d",
                    growth / 1024 / 1024, consecutiveGrowthCount));

            if (consecutiveGrowthCount >= 3) {
                AppLogger.e(TAG, "Memory leak suspected!");
                if (callback != null) {
                    callback.onMemoryLeakSuspected(growth);
                }
            }

            if (consecutiveGrowthCount >= 5) {
                AppLogger.e(TAG, "Forcing garbage collection");
                triggerGC();
                clearCaches();
                consecutiveGrowthCount = 0;
            }
        } else {
            if (consecutiveGrowthCount > 0) {
                consecutiveGrowthCount = 0;
                AppLogger.i(TAG, "Memory usage stabilized");
                if (callback != null) {
                    callback.onMemoryRecovered();
                }
            }
        }
    }

    public void stopMonitoring() {
        isMonitoring = false;
        handler.removeCallbacks(monitoringRunnable);

        long usedMemory = getUsedMemory();
        long growth = usedMemory - startMemory;

        AppLogger.i(TAG, String.format(
                "Memory leak detection stopped. Final growth: %dMB",
                growth / 1024 / 1024
        ));
    }

    private void triggerGC() {
        AppLogger.i(TAG, "Triggering garbage collection");
        System.gc();
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            AppLogger.e(TAG, "GC interrupted", e);
        }
    }

    private void clearCaches() {
        AppLogger.i(TAG, "Clearing caches");

        Runtime runtime = Runtime.getRuntime();
        runtime.gc();

        long before = getUsedMemory();
        long after = runtime.totalMemory() - runtime.freeMemory();
        long freed = before - after;

        AppLogger.i(TAG, String.format("Cache cleared. Freed: %dKB", freed / 1024));
    }

    public long getUsedMemory() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    public long getMaxMemory() {
        return Runtime.getRuntime().maxMemory();
    }

    public long getStartMemory() {
        return startMemory;
    }

    public long getMemoryGrowth() {
        return getUsedMemory() - startMemory;
    }

    public float getMemoryGrowthPercent() {
        return (float) getMemoryGrowth() / getStartMemory() * 100;
    }

    public boolean isHealthy() {
        return getMemoryGrowth() < MEMORY_WARNING_THRESHOLD;
    }

    public void forceGC() {
        triggerGC();
    }

    public void dumpMemoryInfo() {
        Runtime runtime = Runtime.getRuntime();

        AppLogger.i(TAG, String.format(
                "Memory Info:\n" +
                "  Used: %dMB\n" +
                "  Free: %dMB\n" +
                "  Total: %dMB\n" +
                "  Max: %dMB\n" +
                "  Growth: %dMB",
                (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024,
                runtime.freeMemory() / 1024 / 1024,
                runtime.totalMemory() / 1024 / 1024,
                runtime.maxMemory() / 1024 / 1024,
                getMemoryGrowth() / 1024 / 1024
        ));
    }

    public void reset() {
        startMemory = getUsedMemory();
        lastMemory = startMemory;
        consecutiveGrowthCount = 0;
        AppLogger.i(TAG, "Leak detector reset");
    }
}
