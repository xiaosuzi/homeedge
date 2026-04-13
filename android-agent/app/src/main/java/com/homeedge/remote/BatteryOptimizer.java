package com.homeedge.remote;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

public class BatteryOptimizer {
    private static final String TAG = "BatteryOptimizer";

    public static final int FPS_HIGH = 30;
    public static final int FPS_MEDIUM = 20;
    public static final int FPS_LOW = 10;
    public static final int FPS_MINIMAL = 5;

    private Context context;
    private boolean isScreenOn = true;
    private boolean isPowerSavingMode = false;
    private boolean isOptimizing = false;
    private int currentFps = FPS_HIGH;

    private BroadcastReceiver screenReceiver;
    private BroadcastReceiver batteryReceiver;
    private Handler handler;

    private int batteryLevel = 100;
    private boolean isCharging = false;

    private BatteryChangeCallback callback;

    public interface BatteryChangeCallback {
        void onBatteryLevelChanged(int level, boolean isCharging);
        void onScreenStateChanged(boolean isOn);
        void onPowerSavingModeChanged(boolean enabled);
        void onFrameRateChanged(int fps);
    }

    public BatteryOptimizer(Context context) {
        this.context = context;
        this.handler = new Handler(Looper.getMainLooper());
        registerReceivers();
    }

    public void setCallback(BatteryChangeCallback callback) {
        this.callback = callback;
    }

    private void registerReceivers() {
        screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    onScreenOff();
                } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                    onScreenOn();
                }
            }
        };

        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                    int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                    int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

                    batteryLevel = (int) ((level / (float) scale) * 100);
                    isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                                status == BatteryManager.BATTERY_STATUS_FULL;

                    onBatteryChanged();
                }
            }
        };

        IntentFilter screenFilter = new IntentFilter();
        screenFilter.addAction(Intent.ACTION_SCREEN_OFF);
        screenFilter.addAction(Intent.ACTION_SCREEN_ON);
        context.registerReceiver(screenReceiver, screenFilter);

        IntentFilter batteryFilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        context.registerReceiver(batteryReceiver, batteryFilter);
    }

    public void onScreenOn() {
        isScreenOn = true;
        AppLogger.i(TAG, "Screen turned on");

        if (!isPowerSavingMode) {
            setFrameRate(FPS_HIGH);
        }

        if (callback != null) {
            callback.onScreenStateChanged(true);
        }
    }

    public void onScreenOff() {
        isScreenOn = false;
        AppLogger.i(TAG, "Screen turned off");

        if (!isPowerSavingMode) {
            setFrameRate(FPS_LOW);
        }

        if (callback != null) {
            callback.onScreenStateChanged(false);
        }
    }

    private void onBatteryChanged() {
        AppLogger.d(TAG, String.format("Battery: %d%%, Charging: %s",
                batteryLevel, isCharging ? "Yes" : "No"));

        if (callback != null) {
            callback.onBatteryLevelChanged(batteryLevel, isCharging);
        }

        if (batteryLevel < 20 && !isCharging && !isPowerSavingMode) {
            AppLogger.w(TAG, "Low battery, enabling power saving mode");
            enableBatterySaving();
        } else if (batteryLevel > 50 && isCharging && isPowerSavingMode) {
            AppLogger.i(TAG, "Battery sufficient, disabling power saving mode");
            disableBatterySaving();
        }
    }

    public void enableBatterySaving() {
        if (!isOptimizing) {
            isOptimizing = true;
            isPowerSavingMode = true;
            setFrameRate(FPS_MINIMAL);
            AppLogger.i(TAG, "Power saving mode enabled");
            if (callback != null) {
                callback.onPowerSavingModeChanged(true);
            }
        }
    }

    public void disableBatterySaving() {
        if (isOptimizing) {
            isOptimizing = false;
            isPowerSavingMode = false;
            setFrameRate(isScreenOn ? FPS_HIGH : FPS_LOW);
            AppLogger.i(TAG, "Power saving mode disabled");
            if (callback != null) {
                callback.onPowerSavingModeChanged(false);
            }
        }
    }

    public void setFrameRate(int fps) {
        if (currentFps != fps) {
            int oldFps = currentFps;
            currentFps = fps;

            AppLogger.i(TAG, String.format("Frame rate changed: %d -> %d fps",
                    oldFps, currentFps));

            if (callback != null) {
                callback.onFrameRateChanged(currentFps);
            }
        }
    }

    public void setQualityBasedOnNetwork(boolean isWifi) {
        if (isWifi) {
            if (!isPowerSavingMode) {
                setFrameRate(FPS_HIGH);
            }
        } else {
            if (!isPowerSavingMode && isScreenOn) {
                setFrameRate(FPS_MEDIUM);
            }
        }
    }

    public int getCurrentFps() {
        return currentFps;
    }

    public int getBatteryLevel() {
        return batteryLevel;
    }

    public boolean isCharging() {
        return isCharging;
    }

    public boolean isScreenOn() {
        return isScreenOn;
    }

    public boolean isPowerSavingMode() {
        return isPowerSavingMode;
    }

    public String getBatteryStatusDescription() {
        StringBuilder sb = new StringBuilder();
        sb.append("Battery: ").append(batteryLevel).append("%");
        if (isCharging) {
            sb.append(" (Charging)");
        }
        if (isPowerSavingMode) {
            sb.append(" [Power Saving]");
        }
        sb.append(", FPS: ").append(currentFps);
        return sb.toString();
    }

    public void cleanup() {
        try {
            if (screenReceiver != null) {
                context.unregisterReceiver(screenReceiver);
            }
            if (batteryReceiver != null) {
                context.unregisterReceiver(batteryReceiver);
            }
            handler.removeCallbacksAndMessages(null);
            AppLogger.i(TAG, "Battery optimizer cleaned up");
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to cleanup battery optimizer", e);
        }
    }
}
