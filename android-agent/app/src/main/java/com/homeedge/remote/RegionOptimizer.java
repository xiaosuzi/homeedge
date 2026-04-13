package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class RegionOptimizer {
    private static final String TAG = "RegionOptimizer";

    public enum Region {
        NORTH_AMERICA("北美的", "NA", new String[]{"stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"}),
        EUROPE("欧洲的", "EU", new String[]{"stun:stun.l.google.com:19302"}),
        ASIA_PACIFIC("亚太的", "AP", new String[]{"stun:stun.l.google.com:19302", "stun:stun2.l.google.com:19302"}),
        CHINA_TELECOM("中国电信", "CN-CT", new String[]{"stun:stun.189.cn:3478", "stun:stun.jsinfo.net:3478", "stun:stun.btion.21cn.com:3478"}),
        CHINA_UNICOM("中国联通", "CN-CU", new String[]{"stun:stun.voip.com:3478", "stun:stun.cnooc.com:3478", "stun:stun.unicom.com:3478"}),
        CHINA_MOBILE("中国移动", "CN-CM", new String[]{"stun:stun.cmcc.chinamobile.com:3478", "stun:stun.10086.cn:3478"}),
        INDIA("印度的", "IN", new String[]{"stun:stun.jio.com:3478", "stun:stun.airtel.com:3478"}),
        SOUTH_EAST_ASIA("东南亚的", "SEA", new String[]{"stun:stun.l.google.com:19302", "stun:stun2.l.google.com:19302"}),
        MIDDLE_EAST("中东的", "ME", new String[]{"stun:stun.l.google.com:19302"}),
        AFRICA("非洲的", "AF", new String[]{"stun:stun.l.google.com:19302"}),
        SOUTH_AMERICA("南美的", "SA", new String[]{"stun:stun.l.google.com:19302"}),
        OCEANIA("大洋洲的", "OC", new String[]{"stun:stun.l.google.com:19302"}),
        UNKNOWN("未知的", "UNK", new String[]{"stun:stun.l.google.com:19302"});

        public final String description;
        public final String code;
        public final String[] stunServers;

        Region(String description, String code, String[] stunServers) {
            this.description = description;
            this.code = code;
            this.stunServers = stunServers;
        }
    }

    public enum RegionTier {
        TIER_1_HIGH("一线城市-高质量", 50, 0.02f, BandwidthAdaptor.QualityLevel.HIGH),
        TIER_2_GOOD("二线城市-良好", 100, 0.03f, BandwidthAdaptor.QualityLevel.HIGH),
        TIER_3_MEDIUM("三线城市-中等", 150, 0.05f, BandwidthAdaptor.QualityLevel.MEDIUM),
        TIER_4_POOR("四线城市-较差", 250, 0.08f, BandwidthAdaptor.QualityLevel.MEDIUM),
        TIER_5_SLOW("五线城市-慢", 400, 0.12f, BandwidthAdaptor.QualityLevel.LOW),
        TIER_6_WEAK("六线-弱网", 999, 0.20f, BandwidthAdaptor.QualityLevel.LOW);

        public final String description;
        public final int maxRtt;
        public final float maxLossRate;
        public final BandwidthAdaptor.QualityLevel recommendedQuality;

        RegionTier(String description, int maxRtt, float maxLossRate, BandwidthAdaptor.QualityLevel recommendedQuality) {
            this.description = description;
            this.maxRtt = maxRtt;
            this.maxLossRate = maxLossRate;
            this.recommendedQuality = recommendedQuality;
        }

        public static RegionTier fromRttAndLoss(long rtt, float lossRate) {
            if (rtt < 50 && lossRate < 0.02f) return TIER_1_HIGH;
            else if (rtt < 100 && lossRate < 0.03f) return TIER_2_GOOD;
            else if (rtt < 150 && lossRate < 0.05f) return TIER_3_MEDIUM;
            else if (rtt < 250 && lossRate < 0.08f) return TIER_4_POOR;
            else if (rtt < 400 && lossRate < 0.12f) return TIER_5_SLOW;
            else return TIER_6_WEAK;
        }
    }

    private static final String[] GEO_IP_DATABASES = {
            "ip-api.com",
            "ipapi.co"
    };

    private Region detectedRegion = Region.UNKNOWN;
    private RegionTier initialTier = RegionTier.TIER_3_MEDIUM;
    private long measuredRtt = 0;
    private float measuredLossRate = 0f;
    private boolean isInitialized = false;
    private boolean isDetectionComplete = false;

    private ExecutorService executor;
    private Handler mainHandler;
    private RegionSelectionListener listener;

    private Map<Region, Long> regionLatencies = new HashMap<>();

    public interface RegionSelectionListener {
        void onRegionDetected(Region region, RegionTier tier);
        void onInitialQualitySelected(BandwidthAdaptor.QualityLevel quality);
        void onBestServerSelected(String[] servers);
    }

    public RegionOptimizer() {
        this.executor = Executors.newCachedThreadPool();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void setListener(RegionSelectionListener listener) {
        this.listener = listener;
    }

    public void initialize() {
        if (isInitialized) return;
        isInitialized = true;
        AppLogger.i(TAG, "Starting region optimization initialization");
        detectRegionAndSelectServer();
    }

    public boolean waitForDetection(long timeoutMs) {
        long startTime = System.currentTimeMillis();
        while (!isDetectionComplete) {
            if (System.currentTimeMillis() - startTime > timeoutMs) {
                AppLogger.w(TAG, "Region detection timeout, using default configuration");
                return false;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    public boolean isDetectionComplete() {
        return isDetectionComplete;
    }

    private void detectRegionAndSelectServer() {
        executor.execute(() -> {
            try {
                measureAllRegionServers();

                Region bestRegion = selectBestRegion();
                detectedRegion = bestRegion;

                RegionTier tier = calculateInitialTier();
                initialTier = tier;

                AppLogger.i(TAG, String.format("Region detected: %s (%s), Initial tier: %s",
                        bestRegion.description, bestRegion.code, tier.description));

                String[] servers = getServersForRegion(bestRegion);

                isDetectionComplete = true;

                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onRegionDetected(bestRegion, tier);
                        listener.onInitialQualitySelected(tier.recommendedQuality);
                        listener.onBestServerSelected(servers);
                    }
                });

            } catch (Exception e) {
                Log.e(TAG, "Error during region detection", e);
                applyDefaultConfiguration();
            }
        });
    }

    private void measureAllRegionServers() {
        regionLatencies.clear();

        for (Region region : Region.values()) {
            if (region == Region.UNKNOWN) continue;

            long minLatency = Long.MAX_VALUE;
            for (String server : region.stunServers) {
                try {
                    String host = extractHost(server);
                    long start = System.currentTimeMillis();
                    InetAddress.getByName(host);
                    long rtt = System.currentTimeMillis() - start;
                    minLatency = Math.min(minLatency, rtt);
                } catch (Exception e) {
                    // ignore
                }
            }

            if (minLatency != Long.MAX_VALUE) {
                regionLatencies.put(region, minLatency);
                AppLogger.d(TAG, "Region " + region.code + " latency: " + minLatency + "ms");
            }
        }
    }

    private String extractHost(String server) {
        String s = server.replace("stun:", "").split(":")[0];
        return s;
    }

    private Region selectBestRegion() {
        if (regionLatencies.isEmpty()) {
            return Region.UNKNOWN;
        }

        Region best = Region.UNKNOWN;
        long minLatency = Long.MAX_VALUE;

        for (Map.Entry<Region, Long> entry : regionLatencies.entrySet()) {
            if (entry.getValue() < minLatency) {
                minLatency = entry.getValue();
                best = entry.getKey();
            }
        }

        measuredRtt = minLatency;
        return best;
    }

    private RegionTier calculateInitialTier() {
        RegionTier baseTier = RegionTier.fromRttAndLoss(measuredRtt, measuredLossRate);

        if (detectedRegion == Region.SOUTH_EAST_ASIA || detectedRegion == Region.AFRICA ||
            detectedRegion == Region.INDIA || detectedRegion == Region.CHINA_TELECOM ||
            detectedRegion == Region.CHINA_UNICOM || detectedRegion == Region.CHINA_MOBILE ||
            detectedRegion == Region.MIDDLE_EAST) {
            if (baseTier == RegionTier.TIER_1_HIGH || baseTier == RegionTier.TIER_2_GOOD) {
                baseTier = RegionTier.TIER_3_MEDIUM;
            } else if (baseTier == RegionTier.TIER_3_MEDIUM) {
                baseTier = RegionTier.TIER_4_POOR;
            } else if (baseTier == RegionTier.TIER_4_POOR) {
                baseTier = RegionTier.TIER_5_SLOW;
            }
            AppLogger.i(TAG, "Adjusted tier for " + detectedRegion.description + " region: " + baseTier.description);
        }

        return baseTier;
    }

    private void applyDefaultConfiguration() {
        detectedRegion = Region.UNKNOWN;
        initialTier = RegionTier.TIER_3_MEDIUM;
        measuredRtt = 200;
        isDetectionComplete = true;

        String[] servers = getServersForRegion(Region.UNKNOWN);

        mainHandler.post(() -> {
            if (listener != null) {
                listener.onRegionDetected(Region.UNKNOWN, RegionTier.TIER_3_MEDIUM);
                listener.onInitialQualitySelected(RegionTier.TIER_3_MEDIUM.recommendedQuality);
                listener.onBestServerSelected(servers);
            }
        });
    }

    public String[] getServersForRegion(Region region) {
        return region.stunServers;
    }

    public BandwidthAdaptor.QualityLevel getInitialQuality() {
        return initialTier.recommendedQuality;
    }

    public Region getDetectedRegion() {
        return detectedRegion;
    }

    public RegionTier getInitialTier() {
        return initialTier;
    }

    public long getMeasuredRtt() {
        return measuredRtt;
    }

    public void updateNetworkMetrics(long rtt, float lossRate) {
        this.measuredRtt = rtt;
        this.measuredLossRate = lossRate;

        RegionTier newTier = calculateInitialTier();
        if (newTier != initialTier) {
            initialTier = newTier;
            AppLogger.i(TAG, "Initial tier adjusted based on latest metrics: " + newTier.description);
        }
    }

    public Map<Region, Long> getAllRegionLatencies() {
        return new HashMap<>(regionLatencies);
    }

    public void reset() {
        isInitialized = false;
        isDetectionComplete = false;
        detectedRegion = Region.UNKNOWN;
        initialTier = RegionTier.TIER_3_MEDIUM;
        measuredRtt = 0;
        measuredLossRate = 0f;
        regionLatencies.clear();
        AppLogger.i(TAG, "Region optimizer reset");
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
        }
    }
}