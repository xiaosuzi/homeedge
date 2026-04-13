package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;

public class ReconnectionManager {
    private static final String TAG = "ReconnectionManager";

    private static final long INITIAL_DELAY = 1000L;
    private static final long MAX_DELAY = 64000L;
    private static final long MULTIPLIER = 2L;
    private static final double JITTER = 0.2;

    private long currentDelay = INITIAL_DELAY;
    private int retryCount = 0;
    private boolean isReconnecting = false;
    private boolean shouldReconnect = true;
    private Runnable reconnectTask;
    private Handler handler;
    private ReconnectionListener listener;

    public interface ReconnectionListener {
        void onReconnecting(int attempt, long delayMs);
        void onReconnectSuccess();
        void onReconnectFailed(int attempt, Throwable error);
        void onMaxRetriesReached();
    }

    public ReconnectionManager() {
        handler = new Handler(Looper.getMainLooper());
    }

    public void setListener(ReconnectionListener listener) {
        this.listener = listener;
    }

    public void scheduleReconnect(Runnable task) {
        this.reconnectTask = task;
        isReconnecting = true;
        shouldReconnect = true;
        retryCount++;

        long delay = calculateDelay();

        AppLogger.i(TAG, String.format("Scheduling reconnect attempt #%d in %d ms (max: %d ms)",
                retryCount, delay, MAX_DELAY));

        if (listener != null) {
            listener.onReconnecting(retryCount, delay);
        }

        handler.postDelayed(() -> {
            if (shouldReconnect && reconnectTask != null) {
                try {
                    reconnectTask.run();
                } catch (Exception e) {
                    AppLogger.e(TAG, "Reconnect task failed", e);
                    if (listener != null) {
                        listener.onReconnectFailed(retryCount, e);
                    }

                    if (currentDelay >= MAX_DELAY) {
                        if (listener != null) {
                            listener.onMaxRetriesReached();
                        }
                        AppLogger.w(TAG, "Max retries reached, stopping reconnection attempts");
                    } else {
                        scheduleReconnect(reconnectTask);
                    }
                }
            }
        }, delay);
    }

    private long calculateDelay() {
        long delay = (long) (currentDelay * (1 + Math.random() * JITTER));

        currentDelay = Math.min(currentDelay * MULTIPLIER, MAX_DELAY);

        return delay;
    }

    public void onConnectionSuccess() {
        AppLogger.i(TAG, "Connection successful, resetting reconnection manager");
        reset();
        if (listener != null) {
            listener.onReconnectSuccess();
        }
    }

    public void reset() {
        currentDelay = INITIAL_DELAY;
        retryCount = 0;
        isReconnecting = false;
        shouldReconnect = false;
        handler.removeCallbacksAndMessages(null);
        AppLogger.i(TAG, "Reconnection manager reset");
    }

    public void stopReconnecting() {
        shouldReconnect = false;
        handler.removeCallbacksAndMessages(null);
        AppLogger.i(TAG, "Reconnecting stopped by user");
    }

    public boolean isReconnecting() {
        return isReconnecting;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public long getCurrentDelay() {
        return currentDelay;
    }

    public void setMaxDelay(long maxDelayMs) {
        if (maxDelayMs > 0) {
            currentDelay = Math.min(currentDelay, maxDelayMs);
        }
    }
}
