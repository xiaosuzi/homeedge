package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.webrtc.PeerConnection;

public class WebRtcStatsCollector {
    private static final String TAG = "WebRtcStatsCollector";
    private static final long STATS_INTERVAL_MS = 1000;

    private PeerConnection peerConnection;
    private Handler handler;
    private boolean isCollecting = false;

    private long lastRtt = 0;
    private float lastLossRate = 0f;
    private long lastPacketsSent = 0;
    private long lastPacketsLost = 0;
    private long lastBytesSent = 0;
    private long lastTimestamp = 0;

    private StatsListener listener;

    public interface StatsListener {
        void onStatsUpdate(long rtt, float lossRate, long bandwidthBps, int packetsSent, int packetsLost);
    }

    public WebRtcStatsCollector(PeerConnection peerConnection) {
        this.peerConnection = peerConnection;
        this.handler = new Handler(Looper.getMainLooper());
    }

    public void setListener(StatsListener listener) {
        this.listener = listener;
    }

    public void start() {
        if (isCollecting || peerConnection == null) return;
        isCollecting = true;
        Log.i(TAG, "WebRTC stats collection started");
        collectStats();
    }

    public void stop() {
        isCollecting = false;
        handler.removeCallbacksAndMessages(null);
        Log.i(TAG, "WebRTC stats collection stopped");
    }

    private void collectStats() {
        if (!isCollecting || peerConnection == null) return;

        peerConnection.getStats(stats -> {
            long currentTime = System.currentTimeMillis();
            long rtt = 0;
            long packetsSent = 0;
            long packetsLost = 0;
            long bytesSent = 0;
            long availableBandwidth = 0;

            stats.forEach(report -> {
                String type = report.type != null ? report.type.toString() : "";

                if ("outbound-rtp".equals(type) || "track".equals(type)) {
                    Object sent = report.values.get("packetsSent");
                    Object lost = report.values.get("packetsLost");
                    Object bytes = report.values.get("bytesSent");

                    if (sent != null) packetsSent = ((Number) sent).longValue();
                    if (lost != null) packetsLost = ((Number) lost).longValue();
                    if (bytes != null) bytesSent = ((Number) bytes).longValue();
                }

                if ("candidate-pair".equals(type) || "googCandidatePair".equals(type)) {
                    Object rttValue = report.values.get("googRtt");
                    Object availableBw = report.values.get("googAvailableOutgoingBitrate");

                    if (rttValue != null) {
                        rtt = ((Number) rttValue).longValue();
                    }
                    if (availableBw != null) {
                        availableBandwidth = ((Number) availableBw).longValue();
                    }
                }

                if ("ssrc".equals(type) || "VideoBwe".equals(type)) {
                    Object targetBitrate = report.values.get("googTargetBitrate");
                    if (targetBitrate != null) {
                        availableBandwidth = ((Number) targetBitrate).longValue();
                    }
                }
            });

            float lossRate = 0f;
            long sentDiff = packetsSent - lastPacketsSent;
            long lostDiff = packetsLost - lastPacketsLost;

            if (sentDiff > 0) {
                lossRate = (float) lostDiff / sentDiff;
                lossRate = Math.max(0, Math.min(1, lossRate));
            }

            lastRtt = rtt;
            lastLossRate = lossRate;
            lastPacketsSent = packetsSent;
            lastPacketsLost = packetsLost;
            lastBytesSent = bytesSent;
            lastTimestamp = currentTime;

            if (listener != null) {
                listener.onStatsUpdate(rtt, lossRate, availableBandwidth, (int) sentDiff, (int) lostDiff);
            }

            handler.postDelayed(() -> collectStats(), STATS_INTERVAL_MS);
        }, null);
    }

    public long getLastRtt() {
        return lastRtt;
    }

    public float getLastLossRate() {
        return lastLossRate;
    }
}