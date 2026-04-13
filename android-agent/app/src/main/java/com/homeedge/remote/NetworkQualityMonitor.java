package com.homeedge.remote;

import java.util.ArrayList;
import java.util.List;

public class NetworkQualityMonitor {
    private static final String TAG = "NetworkQualityMonitor";

    private static final int WINDOW_SIZE = 10;

    private List<Long> rttHistory = new ArrayList<>();
    private List<Float> lossRateHistory = new ArrayList<>();

    private long totalRtt = 0;
    private int rttCount = 0;
    private long minRtt = Long.MAX_VALUE;
    private long maxRtt = 0;

    private int packetsSent = 0;
    private int packetsLost = 0;

    private long lastReportTime = 0;

    public void onRttReport(long rtt) {
        if (rtt <= 0) return;

        rttHistory.add(rtt);
        if (rttHistory.size() > WINDOW_SIZE) {
            rttHistory.remove(0);
        }

        totalRtt += rtt;
        rttCount++;
        minRtt = Math.min(minRtt, rtt);
        maxRtt = Math.max(maxRtt, rtt);

        AppLogger.d(TAG, "RTT report: " + rtt + "ms (avg: " + getAverageRtt() + "ms)");
    }

    public void onPacketSent(int count) {
        packetsSent += count;
    }

    public void onPacketLost(int count) {
        packetsLost += count;
    }

    public void onPacketLossRate(float lossRate) {
        if (lossRate < 0 || lossRate > 1) return;

        lossRateHistory.add(lossRate);
        if (lossRateHistory.size() > WINDOW_SIZE) {
            lossRateHistory.remove(0);
        }

        AppLogger.d(TAG, "Packet loss rate: " + (lossRate * 100) + "%");
    }

    public long getAverageRtt() {
        if (rttHistory.isEmpty()) return 0;
        long sum = 0;
        for (Long rtt : rttHistory) {
            sum += rtt;
        }
        return sum / rttHistory.size();
    }

    public long getMinRtt() {
        return minRtt == Long.MAX_VALUE ? 0 : minRtt;
    }

    public long getMaxRtt() {
        return maxRtt;
    }

    public float getAverageLossRate() {
        if (lossRateHistory.isEmpty()) return 0;
        float sum = 0;
        for (Float rate : lossRateHistory) {
            sum += rate;
        }
        return sum / lossRateHistory.size();
    }

    public int getTotalPacketsSent() {
        return packetsSent;
    }

    public int getTotalPacketsLost() {
        return packetsLost;
    }

    public float getOverallLossRate() {
        if (packetsSent == 0) return 0;
        return (float) packetsLost / packetsSent;
    }

    public Quality getNetworkQuality() {
        long avgRtt = getAverageRtt();
        float avgLoss = getAverageLossRate();

        if (avgRtt < 50 && avgLoss < 0.01f) {
            return Quality.EXCELLENT;
        } else if (avgRtt < 100 && avgLoss < 0.02f) {
            return Quality.GOOD;
        } else if (avgRtt < 200 && avgLoss < 0.05f) {
            return Quality.FAIR;
        } else if (avgRtt < 500 && avgLoss < 0.10f) {
            return Quality.POOR;
        } else {
            return Quality.VERY_POOR;
        }
    }

    public enum Quality {
        EXCELLENT("极好", 5),
        GOOD("优秀", 4),
        FAIR("一般", 3),
        POOR("较差", 2),
        VERY_POOR("很差", 1);

        public final String description;
        public final int level;

        Quality(String description, int level) {
            this.description = description;
            this.level = level;
        }
    }

    public String getNetworkQualityDescription() {
        return getNetworkQuality().description;
    }

    public void reportMetrics() {
        long now = System.currentTimeMillis();
        if (now - lastReportTime < 5000) {
            return;
        }
        lastReportTime = now;

        AppLogger.i(TAG, String.format(
                "Network Quality: %s | RTT: avg=%dms, min=%dms, max=%dms | Loss: avg=%.1f%%, total=%d/%d",
                getNetworkQualityDescription(),
                getAverageRtt(),
                getMinRtt(),
                getMaxRtt(),
                getAverageLossRate() * 100,
                packetsLost,
                packetsSent
        ));
    }

    public void reset() {
        rttHistory.clear();
        lossRateHistory.clear();
        totalRtt = 0;
        rttCount = 0;
        minRtt = Long.MAX_VALUE;
        maxRtt = 0;
        packetsSent = 0;
        packetsLost = 0;
        lastReportTime = 0;

        AppLogger.i(TAG, "Network quality monitor reset");
    }

    public boolean isHealthy() {
        return getNetworkQuality().level >= Quality.FAIR.level;
    }

    public boolean needsQualityReduction() {
        return getNetworkQuality().level <= Quality.POOR.level;
    }
}
