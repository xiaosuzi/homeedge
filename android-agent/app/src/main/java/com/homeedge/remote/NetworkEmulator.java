package com.homeedge.remote;

import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class NetworkEmulator {
    private static final String TAG = "NetworkEmulator";

    public enum NetworkProfile {
        WIFI_QUALITY("WiFi优质", 30, 0.005f, 5000000, 30),
        WIFI_GENERAL("WiFi一般", 80, 0.015f, 2000000, 25),
        WIFI_POOR("WiFi较差", 150, 0.05f, 1000000, 20),
        LTE_GOOD("4G良好", 120, 0.025f, 1500000, 25),
        LTE_GENERAL("4G一般", 200, 0.05f, 800000, 20),
        LTE_POOR("4G较差", 300, 0.10f, 400000, 15),
        3G_GOOD("3G良好", 200, 0.03f, 500000, 20),
        3G_GENERAL("3G一般", 400, 0.08f, 250000, 15),
        3G_POOR("3G较差", 600, 0.15f, 100000, 10),
        EDGE("Edge/2G", 800, 0.20f, 50000, 8),
        LOSSLY("高丢包", 100, 0.25f, 500000, 15),
        HIGH_LATENCY("高延迟", 1000, 0.05f, 500000, 15),
        UNSTABLE("不稳定", 300, 0.15f, 800000, 20),
        BANDWIDTH_DROP("带宽骤降", 200, 0.10f, 200000, 15),
        PACKET_CORRUPTION("数据包损坏", 50, 0.30f, 1000000, 25);

        public final String name;
        public final long baseRtt;
        public final float baseLossRate;
        public final long baseBandwidth;
        public final int targetFps;

        NetworkProfile(String name, long baseRtt, float baseLossRate, long baseBandwidth, int targetFps) {
            this.name = name;
            this.baseRtt = baseRtt;
            this.baseLossRate = baseLossRate;
            this.baseBandwidth = baseBandwidth;
            this.targetFps = targetFps;
        }
    }

    public static final class EmulatedStats {
        public long rtt;
        public float lossRate;
        public long bandwidth;
        public int fps;
        public long timestamp;

        public EmulatedStats(long rtt, float lossRate, long bandwidth, int fps) {
            this.rtt = rtt;
            this.lossRate = lossRate;
            this.bandwidth = bandwidth;
            this.fps = fps;
            this.timestamp = System.currentTimeMillis();
        }
    }

    public interface NetworkStatsListener {
        void onNetworkStats(EmulatedStats stats);
    }

    private NetworkProfile currentProfile;
    private NetworkProfile targetProfile;
    private long transitionStartTime;
    private long transitionDuration;
    private boolean isEmulating = false;
    private boolean isTransitioning = false;

    private Random random;
    private NetworkStatsListener listener;
    private List<Long> rttHistory;
    private List<Float> lossHistory;
    private List<Long> bandwidthHistory;

    private static final long JITTER_RANGE = 20;
    private static final float LOSS_VARIATION = 0.02f;
    private static final long BANDWIDTH_VARIATION = 0.1f;

    public NetworkEmulator() {
        this.random = new Random();
        this.rttHistory = new ArrayList<>();
        this.lossHistory = new ArrayList<>();
        this.bandwidthHistory = new ArrayList<>();
        this.currentProfile = NetworkProfile.WIFI_QUALITY;
    }

    public void setListener(NetworkStatsListener listener) {
        this.listener = listener;
    }

    public void startEmulation(NetworkProfile profile) {
        this.currentProfile = profile;
        this.targetProfile = profile;
        this.isEmulating = true;
        this.isTransitioning = false;
        Log.i(TAG, "Network emulation started: " + profile.name);
    }

    public void transitionTo(NetworkProfile targetProfile, long durationMs) {
        this.targetProfile = targetProfile;
        this.transitionStartTime = System.currentTimeMillis();
        this.transitionDuration = durationMs;
        this.isTransitioning = true;
        Log.i(TAG, "Network transition started: " + currentProfile.name + " -> " + targetProfile.name);
    }

    public void stopEmulation() {
        this.isEmulating = false;
        this.isTransitioning = false;
        Log.i(TAG, "Network emulation stopped");
    }

    public EmulatedStats generateStats() {
        if (!isEmulating) {
            return new EmulatedStats(50, 0.01f, 5000000, 30);
        }

        long rtt;
        float lossRate;
        long bandwidth;

        if (isTransitioning) {
            long elapsed = System.currentTimeMillis() - transitionStartTime;
            float progress = Math.min(1.0f, (float) elapsed / transitionDuration);

            if (progress >= 1.0f) {
                isTransitioning = false;
                currentProfile = targetProfile;
                Log.i(TAG, "Network transition completed: " + currentProfile.name);
            }

            rtt = interpolate(currentProfile.baseRtt, targetProfile.baseRtt, progress);
            lossRate = interpolateLoss(currentProfile.baseLossRate, targetProfile.baseLossRate, progress);
            bandwidth = interpolateBandwidth(currentProfile.baseBandwidth, targetProfile.baseBandwidth, progress);
        } else {
            rtt = currentProfile.baseRtt;
            lossRate = currentProfile.baseLossRate;
            bandwidth = currentProfile.baseBandwidth;
        }

        rtt += random.nextInt((int) JITTER_RANGE * 2) - JITTER_RANGE;
        rtt = Math.max(10, rtt);

        lossRate += (random.nextFloat() - 0.5f) * LOSS_VARIATION;
        lossRate = Math.max(0, Math.min(1, lossRate));

        float bwVariation = 1.0f + (random.nextFloat() - 0.5f) * BANDWIDTH_VARIATION;
        bandwidth = (long) (bandwidth * bwVariation);
        bandwidth = Math.max(1000, bandwidth);

        int fps = currentProfile.targetFps;
        if (isTransitioning) {
            fps = interpolateInt(currentProfile.targetFps, targetProfile.targetFps,
                    (float) (System.currentTimeMillis() - transitionStartTime) / transitionDuration);
        }

        EmulatedStats stats = new EmulatedStats(rtt, lossRate, bandwidth, fps);

        rttHistory.add(rtt);
        lossHistory.add(lossRate);
        bandwidthHistory.add(bandwidth);

        if (rttHistory.size() > 100) {
            rttHistory.remove(0);
            lossHistory.remove(0);
            bandwidthHistory.remove(0);
        }

        if (listener != null) {
            listener.onNetworkStats(stats);
        }

        return stats;
    }

    private long interpolate(long start, long end, float progress) {
        float eased = easeInOutQuad(progress);
        return Math.round(start + (end - start) * eased);
    }

    private float interpolateLoss(float start, float end, float progress) {
        float eased = easeInOutQuad(progress);
        return start + (end - start) * eased;
    }

    private long interpolateBandwidth(long start, long end, float progress) {
        float eased = easeInOutQuad(progress);
        return Math.round(start + (end - start) * eased);
    }

    private int interpolateInt(int start, int end, float progress) {
        float eased = easeInOutQuad(progress);
        return Math.round(start + (end - start) * eased);
    }

    private float easeInOutQuad(float t) {
        return t < 0.5f ? 2 * t * t : 1 - (float) Math.pow(-2 * t + 2, 2) / 2;
    }

    public NetworkProfile getCurrentProfile() {
        return currentProfile;
    }

    public boolean isTransitioning() {
        return isTransitioning;
    }

    public Map<String, Object> getStatistics() {
        Map<String, Object> stats = new HashMap<>();

        if (!rttHistory.isEmpty()) {
            long avgRtt = 0;
            long minRtt = Long.MAX_VALUE;
            long maxRtt = Long.MIN_VALUE;
            for (Long rtt : rttHistory) {
                avgRtt += rtt;
                minRtt = Math.min(minRtt, rtt);
                maxRtt = Math.max(maxRtt, rtt);
            }
            avgRtt /= rttHistory.size();

            float avgLoss = 0;
            for (Float f : lossHistory) avgLoss += f;
            avgLoss /= lossHistory.size();

            long avgBw = 0;
            for (Long b : bandwidthHistory) avgBw += b;
            avgBw /= bandwidthHistory.size();

            stats.put("avgRtt", avgRtt);
            stats.put("minRtt", minRtt);
            stats.put("maxRtt", maxRtt);
            stats.put("avgLoss", avgLoss);
            stats.put("avgBandwidth", avgBw);
            stats.put("sampleCount", rttHistory.size());
        }

        return stats;
    }

    public static void runAllProfiles() {
        NetworkEmulator emulator = new NetworkEmulator();
        emulator.setListener(stats -> {
            Log.d(TAG, String.format("RTT: %dms | Loss: %.1f%% | BW: %dkbps | FPS: %d",
                    stats.rtt, stats.lossRate * 100, stats.bandwidth / 1000, stats.fps));
        });

        Log.i(TAG, "========================================");
        Log.i(TAG, "     Network Emulator Profile Test");
        Log.i(TAG, "========================================");

        for (NetworkProfile profile : NetworkProfile.values()) {
            Log.i(TAG, "\n--- Testing: " + profile.name + " ---");

            emulator.startEmulation(profile);
            for (int i = 0; i < 5; i++) {
                emulator.generateStats();
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }

        Log.i(TAG, "\n--- Testing Transitions ---");

        emulator.startEmulation(NetworkProfile.WIFI_QUALITY);
        emulator.transitionTo(NetworkProfile.LTE_POOR, 10000);

        for (int i = 0; i < 12; i++) {
            emulator.generateStats();
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                break;
            }
        }

        Log.i(TAG, "\n========================================");
        Log.i(TAG, "     Network Emulator Test Complete");
        Log.i(TAG, "========================================");
    }
}