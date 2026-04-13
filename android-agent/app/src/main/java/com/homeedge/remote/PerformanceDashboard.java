package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;

public class PerformanceDashboard {
    private static final String TAG = "PerformanceDashboard";

    private boolean isEnabled = false;
    private Handler handler;
    private long lastLogTime = 0;
    private static final long LOG_INTERVAL = 10000;

    private PerformanceMonitor performanceMonitor;
    private BandwidthAdaptor bandwidthAdaptor;
    private NetworkQualityMonitor networkQualityMonitor;
    private BatteryOptimizer batteryOptimizer;

    public PerformanceDashboard() {
        this.handler = new Handler(Looper.getMainLooper());
    }

    public void initialize(PerformanceMonitor performanceMonitor,
                          BandwidthAdaptor bandwidthAdaptor,
                          NetworkQualityMonitor networkQualityMonitor,
                          BatteryOptimizer batteryOptimizer) {
        this.performanceMonitor = performanceMonitor;
        this.bandwidthAdaptor = bandwidthAdaptor;
        this.networkQualityMonitor = networkQualityMonitor;
        this.batteryOptimizer = batteryOptimizer;

        AppLogger.i(TAG, "Performance dashboard initialized");
    }

    public void start() {
        if (isEnabled) {
            AppLogger.w(TAG, "Dashboard already running");
            return;
        }

        isEnabled = true;
        handler.post(monitoringRunnable);

        AppLogger.i(TAG, "Performance dashboard started");
    }

    public void stop() {
        isEnabled = false;
        handler.removeCallbacks(monitoringRunnable);

        logSummary();

        AppLogger.i(TAG, "Performance dashboard stopped");
    }

    private Runnable monitoringRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isEnabled) return;

            if (System.currentTimeMillis() - lastLogTime > LOG_INTERVAL) {
                logPerformanceMetrics();
                lastLogTime = System.currentTimeMillis();
            }

            handler.postDelayed(this, 5000);
        }
    };

    private void logPerformanceMetrics() {
        if (performanceMonitor == null || bandwidthAdaptor == null ||
            networkQualityMonitor == null || batteryOptimizer == null) {
            return;
        }

        PerformanceMonitor.Metrics metrics = performanceMonitor.collect();

        StringBuilder log = new StringBuilder();
        log.append("\n╔══════════════════════════════════════════════════════╗\n");
        log.append("║              Performance Dashboard                   ║\n");
        log.append("╠══════════════════════════════════════════════════════╣\n");

        log.append(String.format("║ Video: %-47s ║\n",
                String.format("%s | %s | %dfps | %dkbps",
                        bandwidthAdaptor.getQualityDescription(),
                        bandwidthAdaptor.getVideoWidth() + "x" + bandwidthAdaptor.getVideoHeight(),
                        (int) metrics.fps,
                        metrics.bitrate / 1000)));

        log.append(String.format("║ Frames: %-45s ║\n",
                String.format("Captured=%d | Dropped=%d | Rate=%.1f%%",
                        metrics.capturedFrames, metrics.droppedFrames, metrics.dropRate * 100)));

        log.append(String.format("║ Network: %-44s ║\n",
                String.format("%s | RTT=%dms | Loss=%.1f%%",
                        networkQualityMonitor.getNetworkQualityDescription(),
                        networkQualityMonitor.getAverageRtt(),
                        networkQualityMonitor.getAverageLossRate() * 100)));

        log.append(String.format("║ Memory: %-44s ║\n",
                String.format("%dMB/%.0f%% | Growth=%dMB",
                        metrics.usedMemory / 1024 / 1024,
                        metrics.memoryUsagePercent,
                        performanceMonitor.getMemoryGrowth() / 1024 / 1024)));

        log.append(String.format("║ Battery: %-43s ║\n",
                batteryOptimizer.getBatteryStatusDescription()));

        log.append(String.format("║ Uptime: %-44s ║\n",
                formatUptime(metrics.uptime)));

        log.append("╚══════════════════════════════════════════════════════╝");

        AppLogger.i(TAG, log.toString());
    }

    private void logSummary() {
        if (performanceMonitor == null) return;

        PerformanceMonitor.Metrics metrics = performanceMonitor.collect();

        AppLogger.i(TAG, String.format(
                "Performance Summary: FPS=%.1f, DropRate=%.1f%%, Memory=%dMB, Uptime=%s",
                metrics.fps,
                metrics.dropRate * 100,
                metrics.usedMemory / 1024 / 1024,
                formatUptime(metrics.uptime)
        ));
    }

    private String formatUptime(long uptimeMs) {
        long seconds = uptimeMs / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;

        if (hours > 0) {
            return String.format("%dh %dm %ds", hours, minutes % 60, seconds % 60);
        } else if (minutes > 0) {
            return String.format("%dm %ds", minutes, seconds % 60);
        } else {
            return String.format("%ds", seconds);
        }
    }

    public static class DashboardMetrics {
        public String videoQuality;
        public String resolution;
        public int fps;
        public int bitrate;
        public float dropRate;
        public int capturedFrames;
        public int droppedFrames;
        public String networkQuality;
        public long averageRtt;
        public float lossRate;
        public long usedMemory;
        public long maxMemory;
        public float memoryUsagePercent;
        public long memoryGrowth;
        public int batteryLevel;
        public boolean isCharging;
        public boolean isPowerSavingMode;
        public String uptime;
    }

    public DashboardMetrics collect() {
        DashboardMetrics m = new DashboardMetrics();

        if (bandwidthAdaptor != null) {
            m.videoQuality = bandwidthAdaptor.getQualityDescription();
            m.resolution = bandwidthAdaptor.getVideoWidth() + "x" + bandwidthAdaptor.getVideoHeight();
            m.bitrate = bandwidthAdaptor.getCurrentBitrate();
        }

        if (performanceMonitor != null) {
            PerformanceMonitor.Metrics perfMetrics = performanceMonitor.collect();
            m.fps = (int) perfMetrics.fps;
            m.dropRate = perfMetrics.dropRate;
            m.capturedFrames = perfMetrics.capturedFrames;
            m.droppedFrames = perfMetrics.droppedFrames;
            m.usedMemory = perfMetrics.usedMemory;
            m.maxMemory = perfMetrics.maxMemory;
            m.memoryUsagePercent = perfMetrics.memoryUsagePercent;
            m.memoryGrowth = performanceMonitor.getMemoryGrowth();
        }

        if (networkQualityMonitor != null) {
            m.networkQuality = networkQualityMonitor.getNetworkQualityDescription();
            m.averageRtt = networkQualityMonitor.getAverageRtt();
            m.lossRate = networkQualityMonitor.getAverageLossRate();
        }

        if (batteryOptimizer != null) {
            m.batteryLevel = batteryOptimizer.getBatteryLevel();
            m.isCharging = batteryOptimizer.isCharging();
            m.isPowerSavingMode = batteryOptimizer.isPowerSavingMode();
        }

        return m;
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public boolean isHealthy() {
        if (performanceMonitor != null && !performanceMonitor.isPerformanceHealthy()) {
            return false;
        }

        if (networkQualityMonitor != null && networkQualityMonitor.needsQualityReduction()) {
            return false;
        }

        return true;
    }

    public String getHealthStatus() {
        if (performanceMonitor == null || !performanceMonitor.isPerformanceHealthy()) {
            return "Performance Issues";
        }

        if (networkQualityMonitor == null || networkQualityMonitor.needsQualityReduction()) {
            return "Network Issues";
        }

        return "Healthy";
    }
}
