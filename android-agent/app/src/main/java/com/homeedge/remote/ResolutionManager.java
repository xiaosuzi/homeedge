package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;

public class ResolutionManager {
    private static final String TAG = "ResolutionManager";

    private int currentWidth = 720;
    private int currentHeight = 1280;
    private boolean isAdjusting = false;
    private long lastAdjustmentTime = 0;
    private static final long ADJUSTMENT_COOLDOWN = 2000;

    private ResolutionChangeCallback callback;

    public interface ResolutionChangeCallback {
        void onResolutionChanging(int width, int height);
        void onResolutionChanged(int width, int height);
    }

    public void setCallback(ResolutionChangeCallback callback) {
        this.callback = callback;
    }

    public void updateResolution(int width, int height) {
        if (isAdjusting) {
            AppLogger.d(TAG, "Resolution change in progress, skipping");
            return;
        }

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastAdjustmentTime < ADJUSTMENT_COOLDOWN) {
            AppLogger.d(TAG, "Resolution change on cooldown, skipping");
            return;
        }

        if (width == currentWidth && height == currentHeight) {
            return;
        }

        isAdjusting = true;
        lastAdjustmentTime = currentTime;

        AppLogger.i(TAG, String.format("Updating resolution: %dx%d -> %dx%d",
                currentWidth, currentHeight, width, height));

        if (callback != null) {
            callback.onResolutionChanging(width, height);
        }

        // 延迟重置标志，等待编码器完成切换
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            isAdjusting = false;
            currentWidth = width;
            currentHeight = height;

            AppLogger.i(TAG, String.format("Resolution change completed: %dx%d",
                    currentWidth, currentHeight));

            if (callback != null) {
                callback.onResolutionChanged(currentWidth, currentHeight);
            }
        }, 1000);
    }

    public boolean isAdjusting() {
        return isAdjusting;
    }

    public int getCurrentWidth() {
        return currentWidth;
    }

    public int getCurrentHeight() {
        return currentHeight;
    }

    public int[] getCurrentResolution() {
        return new int[] { currentWidth, currentHeight };
    }

    public String getResolutionDescription() {
        if (currentWidth >= 1920) {
            return "1080P";
        } else if (currentWidth >= 1280) {
            return "720P";
        } else if (currentWidth >= 854) {
            return "480P";
        } else if (currentWidth >= 480) {
            return "360P";
        } else {
            return currentWidth + "x" + currentHeight;
        }
    }

    public void reset() {
        currentWidth = 720;
        currentHeight = 1280;
        isAdjusting = false;
        lastAdjustmentTime = 0;
        AppLogger.i(TAG, "Resolution manager reset");
    }
}
