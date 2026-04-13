package com.homeedge.remote;

import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.perf.FirebasePerformance;
import com.google.firebase.perf.metrics.Trace;

public class FirebasePerformanceManager {
    private static final String TAG = "FirebasePerf";
    private static FirebasePerformanceManager instance;

    private boolean isEnabled = true;
    private Trace currentTrace;

    public static synchronized FirebasePerformanceManager getInstance() {
        if (instance == null) {
            instance = new FirebasePerformanceManager();
        }
        return instance;
    }

    public void initialize() {
        if (!isEnabled) {
            Log.w(TAG, "Firebase Performance is disabled");
            return;
        }

        try {
            FirebasePerformance.getInstance().setPerformanceCollectionEnabled(true);
            Log.i(TAG, "Firebase Performance initialized successfully");
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize Firebase Performance", e);
            isEnabled = false;
        }
    }

    public Trace startTrace(String traceName) {
        if (!isEnabled) {
            return null;
        }

        try {
            Trace trace = FirebasePerformance.getInstance().newTrace(traceName);
            trace.start();
            Log.d(TAG, "Started trace: " + traceName);
            return trace;
        } catch (Exception e) {
            Log.e(TAG, "Failed to start trace: " + traceName, e);
            return null;
        }
    }

    public void stopTrace(Trace trace) {
        if (trace == null || !isEnabled) {
            return;
        }

        try {
            trace.stop();
            Log.d(TAG, "Stopped trace: " + trace.getName());
        } catch (Exception e) {
            Log.e(TAG, "Failed to stop trace: " + trace.getName(), e);
        }
    }

    public void setAttribute(Trace trace, String attribute, String value) {
        if (trace == null || !isEnabled) {
            return;
        }

        try {
            trace.putAttribute(attribute, value);
        } catch (Exception e) {
            Log.e(TAG, "Failed to set attribute", e);
        }
    }

    public void incrementCounter(Trace trace, String counter, long value) {
        if (trace == null || !isEnabled) {
            return;
        }

        try {
            trace.incrementMetric(counter, value);
        } catch (Exception e) {
            Log.e(TAG, "Failed to increment counter", e);
        }
    }

    public void recordScreenLoad(String screenName, long durationMs) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("screen_" + screenName + "_load");
            if (trace != null) {
                trace.putAttribute("screen_name", screenName);
                incrementCounter(trace, "load_duration_ms", durationMs);
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record screen load", e);
        }
    }

    public void recordApiCall(String endpoint, int statusCode, long durationMs) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("api_" + endpoint);
            if (trace != null) {
                trace.putAttribute("endpoint", endpoint);
                trace.putAttribute("status_code", String.valueOf(statusCode));
                incrementCounter(trace, "duration_ms", durationMs);
                incrementCounter(trace, "count", 1);
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record API call", e);
        }
    }

    public void recordWebSocketConnection(String state, long durationMs) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("websocket_" + state);
            if (trace != null) {
                incrementCounter(trace, "duration_ms", durationMs);
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record WebSocket connection", e);
        }
    }

    public void recordVideoQuality(int width, int height, int bitrate) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("video_quality");
            if (trace != null) {
                trace.putAttribute("resolution", width + "x" + height);
                incrementCounter(trace, "bitrate_kbps", bitrate);
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record video quality", e);
        }
    }

    public void recordError(String errorType, String errorMessage) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("error_" + errorType);
            if (trace != null) {
                trace.putAttribute("error_type", errorType);
                trace.putAttribute("error_message", errorMessage);
                incrementCounter(trace, "error_count", 1);
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record error", e);
        }
    }

    public void recordMemoryUsage(long usedMemoryMB, long maxMemoryMB) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("memory_usage");
            if (trace != null) {
                incrementCounter(trace, "used_memory_mb", usedMemoryMB);
                incrementCounter(trace, "max_memory_mb", maxMemoryMB);
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record memory usage", e);
        }
    }

    public void recordBatteryLevel(int batteryLevel) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("battery_level");
            if (trace != null) {
                trace.putAttribute("battery_level", String.valueOf(batteryLevel));
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record battery level", e);
        }
    }

    public void recordNetworkQuality(String networkType, int bandwidthKbps, float packetLoss) {
        if (!isEnabled) {
            return;
        }

        try {
            Trace trace = startTrace("network_quality");
            if (trace != null) {
                trace.putAttribute("network_type", networkType);
                incrementCounter(trace, "bandwidth_kbps", bandwidthKbps);
                incrementCounter(trace, "packet_loss_percent", (long) (packetLoss * 100));
                stopTrace(trace);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to record network quality", e);
        }
    }

    public void setEnabled(boolean enabled) {
        this.isEnabled = enabled;
        Log.i(TAG, "Firebase Performance " + (enabled ? "enabled" : "disabled"));
    }

    public boolean isEnabled() {
        return isEnabled;
    }
}
