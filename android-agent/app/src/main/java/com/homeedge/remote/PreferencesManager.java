package com.homeedge.remote;

import android.content.Context;
import android.content.SharedPreferences;

public class PreferencesManager {
    private static final String TAG = "PreferencesManager";
    private static final String PREFS_NAME = "HomeEdgeSettings";

    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_AUTO_RECONNECT = "auto_reconnect";
    private static final String KEY_QUALITY_MODE = "quality_mode";
    private static final String KEY_FPS_LIMIT = "fps_limit";
    private static final String KEY_DARK_MODE = "dark_mode";
    private static final String KEY_FIRST_LAUNCH = "first_launch";
    private static final String KEY_DEVICE_NAME = "device_name";
    private static final String KEY_NOTIFICATIONS_ENABLED = "notifications_enabled";
    private static final String KEY_SOUND_ENABLED = "sound_enabled";
    private static final String KEY_VIBRATION_ENABLED = "vibration_enabled";

    private final SharedPreferences prefs;

    public PreferencesManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public String getServerUrl() {
        return prefs.getString(KEY_SERVER_URL, "ws://YOUR_SERVER_IP:3001");
    }

    public void setServerUrl(String url) {
        prefs.edit().putString(KEY_SERVER_URL, url).apply();
        AppLogger.i(TAG, "Server URL updated: " + url);
    }

    public boolean isAutoReconnect() {
        return prefs.getBoolean(KEY_AUTO_RECONNECT, true);
    }

    public void setAutoReconnect(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_RECONNECT, enabled).apply();
        AppLogger.i(TAG, "Auto reconnect: " + enabled);
    }

    public int getQualityMode() {
        return prefs.getInt(KEY_QUALITY_MODE, -1);
    }

    public void setQualityMode(int mode) {
        prefs.edit().putInt(KEY_QUALITY_MODE, mode).apply();
        AppLogger.i(TAG, "Quality mode updated: " + mode);
    }

    public String getQualityModeString() {
        int mode = getQualityMode();
        switch (mode) {
            case 0:
                return "流畅";
            case 1:
                return "标清";
            case 2:
                return "高清";
            default:
                return "自动";
        }
    }

    public int getFpsLimit() {
        return prefs.getInt(KEY_FPS_LIMIT, 30);
    }

    public void setFpsLimit(int fps) {
        prefs.edit().putInt(KEY_FPS_LIMIT, fps).apply();
        AppLogger.i(TAG, "FPS limit updated: " + fps);
    }

    public ThemeManager.ThemeMode getDarkMode() {
        int ordinal = prefs.getInt(KEY_DARK_MODE, ThemeManager.ThemeMode.SYSTEM.value);
        return ThemeManager.ThemeMode.fromValue(ordinal);
    }

    public void setDarkMode(ThemeManager.ThemeMode mode) {
        prefs.edit().putInt(KEY_DARK_MODE, mode.value).apply();
        ThemeManager.applyTheme(prefs.getContext(), mode);
        AppLogger.i(TAG, "Dark mode updated: " + mode.description);
    }

    public boolean isFirstLaunch() {
        return prefs.getBoolean(KEY_FIRST_LAUNCH, true);
    }

    public void setFirstLaunchComplete() {
        prefs.edit().putBoolean(KEY_FIRST_LAUNCH, false).apply();
        AppLogger.i(TAG, "First launch marked as complete");
    }

    public String getDeviceName() {
        return prefs.getString(KEY_DEVICE_NAME, android.os.Build.MODEL);
    }

    public void setDeviceName(String name) {
        prefs.edit().putString(KEY_DEVICE_NAME, name).apply();
        AppLogger.i(TAG, "Device name updated: " + name);
    }

    public boolean isNotificationsEnabled() {
        return prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true);
    }

    public void setNotificationsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled).apply();
        AppLogger.i(TAG, "Notifications enabled: " + enabled);
    }

    public boolean isSoundEnabled() {
        return prefs.getBoolean(KEY_SOUND_ENABLED, true);
    }

    public void setSoundEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply();
        AppLogger.i(TAG, "Sound enabled: " + enabled);
    }

    public boolean isVibrationEnabled() {
        return prefs.getBoolean(KEY_VIBRATION_ENABLED, true);
    }

    public void setVibrationEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_VIBRATION_ENABLED, enabled).apply();
        AppLogger.i(TAG, "Vibration enabled: " + enabled);
    }

    public void reset() {
        prefs.edit().clear().apply();
        AppLogger.i(TAG, "All preferences reset");
    }

    public void logAllSettings() {
        AppLogger.i(TAG, "Current Settings:");
        AppLogger.i(TAG, "  Server URL: " + getServerUrl());
        AppLogger.i(TAG, "  Auto Reconnect: " + isAutoReconnect());
        AppLogger.i(TAG, "  Quality Mode: " + getQualityModeString());
        AppLogger.i(TAG, "  FPS Limit: " + getFpsLimit());
        AppLogger.i(TAG, "  Dark Mode: " + getDarkMode().description);
        AppLogger.i(TAG, "  Device Name: " + getDeviceName());
        AppLogger.i(TAG, "  Notifications: " + isNotificationsEnabled());
        AppLogger.i(TAG, "  Sound: " + isSoundEnabled());
        AppLogger.i(TAG, "  Vibration: " + isVibrationEnabled());
    }
}
