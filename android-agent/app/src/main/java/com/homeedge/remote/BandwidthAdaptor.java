package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

public class BandwidthAdaptor {
    private static final String TAG = "BandwidthAdaptor";

    public enum QualityLevel {
        SD_EXTREME(50000, 160, 120, "极低", 10),
        SD_VERY_LOW(100000, 240, 160, "超低", 12),
        SD_LOW(200000, 320, 240, "很低", 15),
        SD_MEDIUM(350000, 480, 360, "低", 18),
        SD_HIGH(500000, 640, 480, "标清", 20),
        HD_LOW(800000, 854, 480, "准高清", 22),
        HD_MEDIUM(1200000, 1280, 720, "高清", 25),
        HD_HIGH(2000000, 1280, 720, "高高清", 28),
        FHD_MEDIUM(3500000, 1920, 1080, "全高清", 28),
        FHD_HIGH(5000000, 1920, 1080, "超全高清", 30),
        UHD_MEDIUM(8000000, 2560, 1440, "2K", 30),
        UHD_HIGH(12000000, 3840, 2160, "4K", 30);

        public final int bitrate;
        public final int width;
        public final int height;
        public final String description;
        public final int targetFps;

        QualityLevel(int bitrate, int width, int height, String description, int targetFps) {
            this.bitrate = bitrate;
            this.width = width;
            this.height = height;
            this.description = description;
            this.targetFps = targetFps;
        }
    }

    private QualityLevel currentLevel = QualityLevel.SD_HIGH;
    private int currentBitrate = 500000;
    private long lastRtt = 0;
    private float lastLossRate = 0f;
    private boolean isEnabled = true;
    private long lastAdjustmentTime = 0;
    private static final long MIN_ADJUSTMENT_INTERVAL = 10000;
    private boolean isInitialQualitySet = false;

    private int upgradeSamplesRequired = 4;
    private int downgradeSamplesRequired = 2;

    private static final long EMERGENCY_RTT_THRESHOLD = 400;
    private static final float EMERGENCY_LOSS_THRESHOLD = 0.15f;

    private List<Boolean> recentQualitySamples = new ArrayList<>();
    private int consecutiveGoodSamples = 0;
    private int consecutiveBadSamples = 0;

    private LinkedList<Long> rttHistory = new LinkedList<>();
    private LinkedList<Long> bandwidthHistory = new LinkedList<>();
    private LinkedList<Float> lossHistory = new LinkedList<>();
    private static final int HISTORY_SIZE = 20;

    private double rttSlope = 0;
    private double rttIntercept = 0;
    private double bwSlope = 0;
    private double bwIntercept = 0;

    private boolean predictiveEnabled = true;
    private boolean adaptiveHysteresisEnabled = true;
    private float networkStability = 1.0f;

    private QualityChangeCallback callback;

    public interface QualityChangeCallback {
        void onQualityChanged(QualityLevel newLevel);
        void onBitrateChanged(int bitrate);
        void onResolutionChanged(int width, int height);
    }

    public void setCallback(QualityChangeCallback callback) {
        this.callback = callback;
    }

    public void onRttUpdated(long rtt) {
        this.lastRtt = rtt;
        updateHistory();
        AppLogger.d(TAG, "RTT updated: " + rtt + "ms");
        checkEmergencyDowngrade();
        updateDynamicHysteresis();
    }

    public void onPacketLoss(float lossRate) {
        this.lastLossRate = lossRate;
        updateHistory();
        AppLogger.d(TAG, "Packet loss updated: " + (lossRate * 100) + "%");
        checkEmergencyDowngrade();
    }

    public void onAvailableBandwidth(long bandwidth) {
        AppLogger.d(TAG, "Available bandwidth: " + (bandwidth / 1000) + "kbps");
        adjustQualityBasedOnBandwidth(bandwidth);
    }

    private void updateHistory() {
        rttHistory.addLast(lastRtt);
        bandwidthHistory.addLast((long) currentBitrate);
        lossHistory.addLast(lastLossRate);

        if (rttHistory.size() > HISTORY_SIZE) {
            rttHistory.removeFirst();
            bandwidthHistory.removeFirst();
            lossHistory.removeFirst();
        }

        updateLinearRegression();
        calculateNetworkStability();
    }

    private void updateLinearRegression() {
        if (rttHistory.size() < 3) return;

        double[] rttResult = linearRegression(rttHistory);
        rttSlope = rttResult[0];
        rttIntercept = rttResult[1];

        double[] bwResult = linearRegression(bandwidthHistory);
        bwSlope = bwResult[0];
        bwIntercept = bwResult[1];
    }

    private double[] linearRegression(LinkedList<Long> data) {
        int n = data.size();
        if (n < 3) return new double[]{0, data.peekLast() != null ? data.peekLast() : 0};

        double sumX = 0, sumY = 0, sumXY = 0, sumX2 = 0;
        int x = 0;
        for (Long y : data) {
            sumX += x;
            sumY += y;
            sumXY += x * y;
            sumX2 += x * x;
            x++;
        }

        double slope = (n * sumXY - sumX * sumY) / (n * sumX2 - sumX * sumX);
        double intercept = (sumY - slope * sumX) / n;

        return new double[]{slope, intercept};
    }

    private void calculateNetworkStability() {
        if (rttHistory.size() < 5) {
            networkStability = 1.0f;
            return;
        }

        double mean = 0;
        for (Long rtt : rttHistory) {
            mean += rtt;
        }
        mean /= rttHistory.size();

        double variance = 0;
        for (Long rtt : rttHistory) {
            variance += (rtt - mean) * (rtt - mean);
        }
        variance /= rttHistory.size();

        double stdDev = Math.sqrt(variance);
        networkStability = (float) Math.max(0, Math.min(1, 1 - stdDev / mean));
    }

    private void updateDynamicHysteresis() {
        if (!adaptiveHysteresisEnabled) return;

        if (networkStability < 0.3) {
            upgradeSamplesRequired = 6;
            downgradeSamplesRequired = 3;
        } else if (networkStability > 0.8) {
            upgradeSamplesRequired = 2;
            downgradeSamplesRequired = 1;
        } else {
            upgradeSamplesRequired = 4;
            downgradeSamplesRequired = 2;
        }
    }

    private QualityLevel predictNextQuality(int horizonSeconds) {
        if (!predictiveEnabled || rttHistory.size() < 5) {
            return currentLevel;
        }

        long predictedRtt = (long) (rttIntercept + rttSlope * horizonSeconds);
        long predictedBw = (long) (bwIntercept + bwSlope * horizonSeconds);

        if (predictedRtt > EMERGENCY_RTT_THRESHOLD) {
            AppLogger.w(TAG, "Predictive downgrade: predicted RTT " + predictedRtt + "ms exceeds threshold");
            return QualityLevel.SD_EXTREME;
        }

        if (rttSlope > 10 && predictedRtt > 300) {
            AppLogger.w(TAG, "Predictive downgrade: RTT trending up");
            return getLowerLevel(currentLevel);
        }

        if (bwSlope < -100000 && predictedBw < currentLevel.bitrate) {
            AppLogger.w(TAG, "Predictive downgrade: bandwidth trending down");
            return getLowerLevel(currentLevel);
        }

        if (rttSlope < -5 && bwSlope > 50000) {
            AppLogger.i(TAG, "Predictive upgrade: network improving");
            return getHigherLevel(currentLevel);
        }

        return currentLevel;
    }

    public void onFpsUpdated(int currentFps) {
        int targetFps = currentLevel.targetFps;
        if (currentFps < targetFps * 0.5f) {
            AppLogger.w(TAG, String.format("FPS alert: %d < %d (50%% of target), triggering downgrade",
                    currentFps, targetFps));
            triggerImmediateDowngrade();
        }
    }

    private void checkEmergencyDowngrade() {
        if (lastRtt > EMERGENCY_RTT_THRESHOLD || lastLossRate > EMERGENCY_LOSS_THRESHOLD) {
            if (currentLevel != QualityLevel.SD_EXTREME) {
                AppLogger.w(TAG, String.format("EMERGENCY DOWNGRADE: RTT=%dms (>%d) or Loss=%.1f%% (>%.1f%%)",
                        lastRtt, EMERGENCY_RTT_THRESHOLD, lastLossRate * 100, EMERGENCY_LOSS_THRESHOLD * 100));
                immediateDowngrade();
            }
        }
    }

    private void immediateDowngrade() {
        QualityLevel lowerLevel = getLowerLevel(currentLevel);
        if (lowerLevel != currentLevel) {
            changeQuality(lowerLevel);
            lastAdjustmentTime = System.currentTimeMillis();
            consecutiveGoodSamples = 0;
            consecutiveBadSamples = 0;
        }
    }

    private void triggerImmediateDowngrade() {
        immediateDowngrade();
    }

    public QualityLevel getLowerLevel(QualityLevel level) {
        switch (level) {
            case UHD_HIGH: return QualityLevel.UHD_MEDIUM;
            case UHD_MEDIUM: return QualityLevel.FHD_HIGH;
            case FHD_HIGH: return QualityLevel.FHD_MEDIUM;
            case FHD_MEDIUM: return QualityLevel.HD_HIGH;
            case HD_HIGH: return QualityLevel.HD_MEDIUM;
            case HD_MEDIUM: return QualityLevel.HD_LOW;
            case HD_LOW: return QualityLevel.SD_HIGH;
            case SD_HIGH: return QualityLevel.SD_MEDIUM;
            case SD_MEDIUM: return QualityLevel.SD_LOW;
            case SD_LOW: return QualityLevel.SD_VERY_LOW;
            case SD_VERY_LOW: return QualityLevel.SD_EXTREME;
            case SD_EXTREME: return QualityLevel.SD_EXTREME;
            default: return QualityLevel.SD_EXTREME;
        }
    }

    public QualityLevel getHigherLevel(QualityLevel level) {
        switch (level) {
            case SD_EXTREME: return QualityLevel.SD_VERY_LOW;
            case SD_VERY_LOW: return QualityLevel.SD_LOW;
            case SD_LOW: return QualityLevel.SD_MEDIUM;
            case SD_MEDIUM: return QualityLevel.SD_HIGH;
            case SD_HIGH: return QualityLevel.HD_LOW;
            case HD_LOW: return QualityLevel.HD_MEDIUM;
            case HD_MEDIUM: return QualityLevel.HD_HIGH;
            case HD_HIGH: return QualityLevel.FHD_MEDIUM;
            case FHD_MEDIUM: return QualityLevel.FHD_HIGH;
            case FHD_HIGH: return QualityLevel.UHD_MEDIUM;
            case UHD_MEDIUM: return QualityLevel.UHD_HIGH;
            case UHD_HIGH: return QualityLevel.UHD_HIGH;
            default: return QualityLevel.SD_HIGH;
        }
    }

    public void evaluateNetworkQuality() {
        if (!isEnabled) return;

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastAdjustmentTime < MIN_ADJUSTMENT_INTERVAL) {
            return;
        }

        QualityLevel predictedQuality = predictNextQuality(3);
        if (predictedQuality != currentLevel) {
            changeQuality(predictedQuality);
            lastAdjustmentTime = currentTime;
            return;
        }

        boolean isGoodQuality = isGoodNetworkCondition();
        recentQualitySamples.add(isGoodQuality);
        if (recentQualitySamples.size() > Math.max(upgradeSamplesRequired, downgradeSamplesRequired)) {
            recentQualitySamples.remove(0);
        }

        QualityLevel targetLevel = calculateTargetLevelWithHysteresis();
        if (targetLevel != currentLevel) {
            changeQuality(targetLevel);
            lastAdjustmentTime = currentTime;
        }
    }

    private boolean isGoodNetworkCondition() {
        return lastRtt < 100 && lastLossRate < 0.03f;
    }

    private boolean isPoorNetworkCondition() {
        return lastRtt > 200 || lastLossRate > 0.08f;
    }

    private QualityLevel calculateTargetLevelWithHysteresis() {
        int goodSampleCount = 0;
        int badSampleCount = 0;

        for (Boolean sample : recentQualitySamples) {
            if (sample) goodSampleCount++;
            else badSampleCount++;
        }

        if (isPoorNetworkCondition()) {
            consecutiveBadSamples++;
            consecutiveGoodSamples = 0;

            if (consecutiveBadSamples >= downgradeSamplesRequired) {
                AppLogger.d(TAG, String.format("Hysteresis downgrade: bad=%d samples, current=%s",
                        badSampleCount, currentLevel.name()));
                return getLowerLevel(currentLevel);
            }
        } else if (isGoodNetworkCondition()) {
            consecutiveGoodSamples++;
            consecutiveBadSamples = 0;

            if (consecutiveGoodSamples >= upgradeSamplesRequired) {
                QualityLevel higher = getHigherLevel(currentLevel);
                if (higher != currentLevel) {
                    AppLogger.d(TAG, String.format("Hysteresis upgrade: good=%d samples, current=%s -> %s",
                            goodSampleCount, currentLevel.name(), higher.name()));
                    return higher;
                }
            }
        } else {
            consecutiveGoodSamples = 0;
            consecutiveBadSamples = 0;
        }

        return currentLevel;
    }

    private void adjustQualityBasedOnBandwidth(long bandwidth) {
        if (bandwidth <= 0) return;

        QualityLevel targetLevel;
        if (bandwidth < 50000) {
            targetLevel = QualityLevel.SD_EXTREME;
        } else if (bandwidth < 100000) {
            targetLevel = QualityLevel.SD_VERY_LOW;
        } else if (bandwidth < 200000) {
            targetLevel = QualityLevel.SD_LOW;
        } else if (bandwidth < 350000) {
            targetLevel = QualityLevel.SD_MEDIUM;
        } else if (bandwidth < 500000) {
            targetLevel = QualityLevel.SD_HIGH;
        } else if (bandwidth < 800000) {
            targetLevel = QualityLevel.HD_LOW;
        } else if (bandwidth < 1200000) {
            targetLevel = QualityLevel.HD_MEDIUM;
        } else if (bandwidth < 2000000) {
            targetLevel = QualityLevel.HD_HIGH;
        } else if (bandwidth < 3500000) {
            targetLevel = QualityLevel.FHD_MEDIUM;
        } else if (bandwidth < 5000000) {
            targetLevel = QualityLevel.FHD_HIGH;
        } else if (bandwidth < 8000000) {
            targetLevel = QualityLevel.UHD_MEDIUM;
        } else {
            targetLevel = QualityLevel.UHD_HIGH;
        }

        if (targetLevel != currentLevel || !isInitialQualitySet) {
            AppLogger.i(TAG, String.format("Initial quality from bandwidth: %s (bandwidth: %dkbps)",
                    targetLevel.description, bandwidth / 1000));
            changeQuality(targetLevel);
            lastAdjustmentTime = System.currentTimeMillis();
            isInitialQualitySet = true;
        }
    }

    private void changeQuality(QualityLevel newLevel) {
        if (newLevel == currentLevel) return;

        AppLogger.i(TAG, String.format("Changing quality: %s (%s) -> %s (%s), bitrate: %dkbps -> %dkbps",
                currentLevel.name(), currentLevel.description,
                newLevel.name(), newLevel.description,
                currentBitrate / 1000, newLevel.bitrate / 1000));

        QualityLevel oldLevel = currentLevel;
        currentLevel = newLevel;
        currentBitrate = newLevel.bitrate;

        if (callback != null) {
            callback.onQualityChanged(newLevel);
            callback.onBitrateChanged(newLevel.bitrate);
            callback.onResolutionChanged(newLevel.width, newLevel.height);
        }

        notifyQualityChange(oldLevel, newLevel);
    }

    private void notifyQualityChange(QualityLevel oldLevel, QualityLevel newLevel) {
        String message = String.format("画质已调整为%s（%s）",
                newLevel.description,
                newLevel.width + "x" + newLevel.height);

        AppLogger.i(TAG, message);
    }

    public void setQualityLevel(QualityLevel level) {
        if (level != currentLevel) {
            changeQuality(level);
            lastAdjustmentTime = System.currentTimeMillis();
        }
    }

    public void setBitrate(int bitrate) {
        this.currentBitrate = bitrate;
        if (callback != null) {
            callback.onBitrateChanged(bitrate);
        }
    }

    public void enable() {
        isEnabled = true;
        AppLogger.i(TAG, "Bandwidth adaptor enabled");
    }

    public void disable() {
        isEnabled = false;
        AppLogger.i(TAG, "Bandwidth adaptor disabled");
    }

    public void enablePredictive(boolean enable) {
        this.predictiveEnabled = enable;
    }

    public void enableAdaptiveHysteresis(boolean enable) {
        this.adaptiveHysteresisEnabled = enable;
    }

    public int getCurrentBitrate() {
        return currentBitrate;
    }

    public QualityLevel getCurrentLevel() {
        return currentLevel;
    }

    public int getVideoWidth() {
        return currentLevel.width;
    }

    public int getVideoHeight() {
        return currentLevel.height;
    }

    public String getQualityDescription() {
        return currentLevel.description;
    }

    public long getLastRtt() {
        return lastRtt;
    }

    public float getLastLossRate() {
        return lastLossRate;
    }

    public float getNetworkStability() {
        return networkStability;
    }

    public String getNetworkQualityDescription() {
        if (lastRtt < 50) return "极好";
        if (lastRtt < 100) return "优秀";
        if (lastRtt < 200) return "良好";
        if (lastRtt < 300) return "一般";
        if (lastRtt < 500) return "较差";
        return "很差";
    }

    public void reset() {
        recentQualitySamples.clear();
        consecutiveGoodSamples = 0;
        consecutiveBadSamples = 0;
        lastAdjustmentTime = System.currentTimeMillis();
        isInitialQualitySet = false;
        rttHistory.clear();
        bandwidthHistory.clear();
        lossHistory.clear();
        networkStability = 1.0f;
    }
}