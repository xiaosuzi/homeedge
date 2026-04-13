package com.homeedge.remote;

import android.util.Log;

public class VideoGopController {
    private static final String TAG = "VideoGopController";

    private int keyFrameIntervalMs = 1000;
    private int keyFrameIntervalBytes = 0;
    private int currentKeyFrameCount = 0;
    private int frameCount = 0;
    private long lastKeyFrameTimeMs = 0;
    private long sessionStartTimeMs = 0;

    private boolean forceNextFrameAsKeyFrame = false;
    private int forcedKeyFrameCount = 0;

    private int minKeyFrameIntervalMs = 500;
    private int maxKeyFrameIntervalMs = 5000;

    private GopListener listener;

    public interface GopListener {
        void onKeyFrameRequested(long timestampMs);
        void onKeyFrameGenerated(long timestampMs, int frameSize);
        void onStatsUpdated(GopStats stats);
    }

    public static class GopStats {
        public final int totalFrames;
        public final int keyFrames;
        public final float keyFrameRatio;
        public final long sessionDurationMs;
        public final int avgKeyFrameIntervalMs;
        public final long lastKeyFrameTimeMs;

        public GopStats(int totalFrames, int keyFrames, long sessionDurationMs,
                        int avgKeyFrameIntervalMs, long lastKeyFrameTimeMs) {
            this.totalFrames = totalFrames;
            this.keyFrames = keyFrames;
            this.keyFrameRatio = totalFrames > 0 ? (float) keyFrames / totalFrames : 0;
            this.sessionDurationMs = sessionDurationMs;
            this.avgKeyFrameIntervalMs = avgKeyFrameIntervalMs;
            this.lastKeyFrameTimeMs = lastKeyFrameTimeMs;
        }
    }

    public VideoGopController() {
        reset();
    }

    public void setListener(GopListener listener) {
        this.listener = listener;
    }

    public void setKeyFrameInterval(int intervalMs) {
        this.keyFrameIntervalMs = Math.max(minKeyFrameIntervalMs,
                Math.min(maxKeyFrameIntervalMs, intervalMs));
        Log.i(TAG, "Key frame interval set to: " + keyFrameIntervalMs + "ms");
    }

    public void setMinKeyFrameInterval(int intervalMs) {
        this.minKeyFrameIntervalMs = intervalMs;
    }

    public void setMaxKeyFrameInterval(int intervalMs) {
        this.maxKeyFrameIntervalMs = intervalMs;
    }

    public void startSession() {
        sessionStartTimeMs = System.currentTimeMillis();
        lastKeyFrameTimeMs = sessionStartTimeMs;
        frameCount = 0;
        currentKeyFrameCount = 0;
        Log.i(TAG, "GOP session started");
    }

    public void endSession() {
        Log.i(TAG, "GOP session ended");
        Log.i(TAG, String.format("Session stats - Frames: %d, KeyFrames: %d, Duration: %dms",
                frameCount, currentKeyFrameCount, System.currentTimeMillis() - sessionStartTimeMs));
    }

    public boolean shouldEncodeAsKeyFrame() {
        frameCount++;

        if (forceNextFrameAsKeyFrame) {
            forceNextFrameAsKeyFrame = false;
            Log.i(TAG, "Forced key frame #" + (currentKeyFrameCount + 1));
            return true;
        }

        long now = System.currentTimeMillis();

        if (now - lastKeyFrameTimeMs >= keyFrameIntervalMs) {
            lastKeyFrameTimeMs = now;
            currentKeyFrameCount++;
            Log.d(TAG, String.format("Scheduled key frame #%d at frame %d (interval: %dms)",
                    currentKeyFrameCount, frameCount, keyFrameIntervalMs));
            return true;
        }

        return false;
    }

    public void forceNextFrameAsKeyFrame() {
        forceNextFrameAsKeyFrame = true;
        forcedKeyFrameCount++;
        Log.i(TAG, "Next frame will be encoded as key frame (forced)");
    }

    public void notifyKeyFrameGenerated(int frameSize) {
        if (listener != null) {
            listener.onKeyFrameGenerated(System.currentTimeMillis(), frameSize);
        }
    }

    public void onFrameEncoded(boolean isKeyFrame, int frameSize) {
        if (isKeyFrame) {
            currentKeyFrameCount++;
            lastKeyFrameTimeMs = System.currentTimeMillis();

            if (listener != null) {
                listener.onKeyFrameGenerated(lastKeyFrameTimeMs, frameSize);
            }
        }

        if (frameCount % 30 == 0 && listener != null) {
            GopStats stats = getStats();
            listener.onStatsUpdated(stats);
        }
    }

    public GopStats getStats() {
        long duration = System.currentTimeMillis() - sessionStartTimeMs;
        int avgInterval = currentKeyFrameCount > 0 ?
                (int) (duration / currentKeyFrameCount) : 0;

        return new GopStats(
                frameCount,
                currentKeyFrameCount,
                duration,
                avgInterval,
                lastKeyFrameTimeMs
        );
    }

    public boolean shouldRequestKeyFrameFromEncoder() {
        long now = System.currentTimeMillis();
        return now - lastKeyFrameTimeMs >= keyFrameIntervalMs;
    }

    public void requestKeyFrame() {
        if (listener != null) {
            listener.onKeyFrameRequested(System.currentTimeMillis());
        }
    }

    public void adjustKeyFrameIntervalBasedOnNetwork(boolean isNetworkStable) {
        if (isNetworkStable) {
            setKeyFrameInterval(keyFrameIntervalMs + 500);
        } else {
            setKeyFrameInterval(Math.max(minKeyFrameIntervalMs, keyFrameIntervalMs - 500));
        }
    }

    public int getKeyFrameIntervalMs() {
        return keyFrameIntervalMs;
    }

    public int getTotalFrames() {
        return frameCount;
    }

    public int getKeyFrameCount() {
        return currentKeyFrameCount;
    }

    public void reset() {
        frameCount = 0;
        currentKeyFrameCount = 0;
        lastKeyFrameTimeMs = 0;
        sessionStartTimeMs = 0;
        forceNextFrameAsKeyFrame = false;
        forcedKeyFrameCount = 0;
        Log.i(TAG, "GOP controller reset");
    }
}