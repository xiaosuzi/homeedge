package com.homeedge.remote;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

public class PerformanceMonitor {
    private static final String TAG = "PerformanceMonitor";

    private Context context;
    private boolean isMonitoring = false;
    private Handler handler;
    private long startMemory = 0;
    private long startTime = 0;

    private int droppedFrames = 0;
    private int totalFrames = 0;
    private int capturedFrames = 0;
    private long lastFrameTime = 0;

    private List<Long> frameTimestamps = new ArrayList<>();
    private static final int FRAME_WINDOW_SIZE = 60;

    private long lastReportTime = 0;
    private static final long REPORT_INTERVAL = 5000;

    public PerformanceMonitor(Context context) {
        this.context = context;
        this.handler = new Handler(Looper.getMainLooper());
    }

    public void startMonitoring() {
        if (isMonitoring) {
            AppLogger.w(TAG, "Already monitoring");
            return;
        }

        isMonitoring = true;
        startMemory = getUsedMemory();
        startTime = System.currentTimeMillis();

        AppLogger.i(TAG, String.format("Performance monitoring started. Initial memory: %dMB",
                startMemory / 1024 / 1024));

        handler.post(monitoringRunnable);
    }

    private Runnable monitoringRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isMonitoring) return;

            collectMetrics();

            if (System.currentTimeMillis() - lastReportTime > REPORT_INTERVAL) {
                logMetrics();
                lastReportTime = System.currentTimeMillis();
            }

            handler.postDelayed(this, 1000);
        }
    };

    public void stopMonitoring() {
        isMonitoring = false;
        handler.removeCallbacks(monitoringRunnable);

        long uptime = System.currentTimeMillis() - startTime;
        long usedMemory = getUsedMemory();
        long memoryGrowth = usedMemory - startMemory;

        AppLogger.i(TAG, String.format(
                "Performance monitoring stopped. Uptime: %ds, Memory: %dMB, Growth: %dMB",
                uptime / 1000, usedMemory / 1024 / 1024, memoryGrowth / 1024 / 1024
        ));

        if (memoryGrowth > 50 * 1024 * 1024) {
            AppLogger.w(TAG, "Significant memory growth detected: " + (memoryGrowth / 1024 / 1024) + "MB");
        }
    }

    private void collectMetrics() {
        // 清理过时的帧时间戳
        long now = System.currentTimeMillis();
        while (!frameTimestamps.isEmpty() && now - frameTimestamps.get(0) > 5000) {
            frameTimestamps.remove(0);
        }
    }

    public void onFrameCaptured() {
        capturedFrames++;
        totalFrames++;
        lastFrameTime = System.currentTimeMillis();
        frameTimestamps.add(lastFrameTime);

        if (frameTimestamps.size() > FRAME_WINDOW_SIZE) {
            frameTimestamps.remove(0);
        }
    }

    public void onFrameDropped() {
        droppedFrames++;
        totalFrames++;
        AppLogger.d(TAG, "Frame dropped. Total: " + droppedFrames + "/" + totalFrames);
    }

    public int getCapturedFrames() {
        return capturedFrames;
    }

    public int getDroppedFrames() {
        return droppedFrames;
    }

    public int getTotalFrames() {
        return totalFrames;
    }

    public float getDropRate() {
        return totalFrames > 0 ? (float) droppedFrames / totalFrames : 0;
    }

    public float getCurrentFps() {
        if (frameTimestamps.size() < 2) {
            return 0;
        }

        long duration = frameTimestamps.get(frameTimestamps.size() - 1) - frameTimestamps.get(0);
        if (duration <= 0) {
            return 0;
        }

        return (float) (frameTimestamps.size() - 1) * 1000 / duration;
    }

    public long getUsedMemory() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    public long getMaxMemory() {
        return Runtime.getRuntime().maxMemory();
    }

    public long getFreeMemory() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.freeMemory();
    }

    public float getMemoryUsagePercent() {
        Runtime runtime = Runtime.getRuntime();
        long totalMemory = runtime.totalMemory();
        long freeMemory = runtime.freeMemory();
        return (float) (totalMemory - freeMemory) / totalMemory * 100;
    }

    public boolean shouldReduceQuality() {
        return getDropRate() > 0.1f || getCurrentFps() < 15;
    }

    public boolean isMemoryHealthy() {
        long usedMemory = getUsedMemory();
        long maxMemory = getMaxMemory();
        return usedMemory < maxMemory * 0.8;
    }

    public boolean isPerformanceHealthy() {
        return getCurrentFps() > 20 && getDropRate() < 0.05f;
    }

    public void logMetrics() {
        long usedMemory = getUsedMemory();

        AppLogger.i(TAG, String.format(
                "Performance: FPS=%.1f, DropRate=%.1f%%, Memory=%dMB/%.0f%%, Frames=%d/%d",
                getCurrentFps(),
                getDropRate() * 100,
                usedMemory / 1024 / 1024,
                getMemoryUsagePercent(),
                capturedFrames,
                totalFrames
        ));
    }

    public static class Metrics {
        public long timestamp;
        public float fps;
        public float dropRate;
        public int capturedFrames;
        public int droppedFrames;
        public int totalFrames;
        public long usedMemory;
        public long maxMemory;
        public float memoryUsagePercent;
        public long uptime;
    }

    public Metrics collect() {
        Metrics m = new Metrics();
        m.timestamp = System.currentTimeMillis();
        m.fps = getCurrentFps();
        m.dropRate = getDropRate();
        m.capturedFrames = capturedFrames;
        m.droppedFrames = droppedFrames;
        m.totalFrames = totalFrames;
        m.usedMemory = getUsedMemory();
        m.maxMemory = getMaxMemory();
        m.memoryUsagePercent = getMemoryUsagePercent();
        m.uptime = System.currentTimeMillis() - startTime;
        return m;
    }

    public void reset() {
        droppedFrames = 0;
        totalFrames = 0;
        capturedFrames = 0;
        frameTimestamps.clear();
        AppLogger.i(TAG, "Performance monitor reset");
    }
}
