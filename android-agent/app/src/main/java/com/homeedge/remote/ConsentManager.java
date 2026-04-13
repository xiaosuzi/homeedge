package com.homeedge.remote;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;

public class ConsentManager {
    private static final String TAG = "ConsentManager";
    private static final String PREFS_NAME = "PrivacyPrefs";
    private static final String KEY_ANALYTICS_CONSENT = "analytics_consent";
    private static final String KEY_CRASH_REPORTING_CONSENT = "crash_reporting_consent";
    private static final String KEY_FIRST_LAUNCH = "first_launch";
    private static final String KEY_PRIVACY_ACCEPTED = "privacy_accepted";
    
    private final SharedPreferences prefs;
    private final Context context;
    
    public ConsentManager(Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
    
    public boolean hasAnalyticsConsent() {
        return prefs.getBoolean(KEY_ANALYTICS_CONSENT, false);
    }
    
    public void setAnalyticsConsent(boolean consent) {
        prefs.edit().putBoolean(KEY_ANALYTICS_CONSENT, consent).apply();
        AppLogger.i(TAG, "Analytics consent: " + consent);
    }
    
    public boolean hasCrashReportingConsent() {
        return prefs.getBoolean(KEY_CRASH_REPORTING_CONSENT, false);
    }
    
    public void setCrashReportingConsent(boolean consent) {
        prefs.edit().putBoolean(KEY_CRASH_REPORTING_CONSENT, consent).apply();
        AppLogger.i(TAG, "Crash reporting consent: " + consent);
    }
    
    public boolean isPrivacyAccepted() {
        return prefs.getBoolean(KEY_PRIVACY_ACCEPTED, false);
    }
    
    public void acceptPrivacy() {
        prefs.edit().putBoolean(KEY_PRIVACY_ACCEPTED, true).apply();
        prefs.edit().putBoolean(KEY_ANALYTICS_CONSENT, true).apply();
        prefs.edit().putBoolean(KEY_CRASH_REPORTING_CONSENT, true).apply();
        AppLogger.i(TAG, "Privacy accepted");
    }
    
    public void deleteAllData() {
        prefs.edit().clear().apply();
        
        deleteFiles(context.getFilesDir());
        deleteFiles(context.getCacheDir());
        
        AppLogger.i(TAG, "All local data deleted for GDPR compliance");
    }
    
    private void deleteFiles(File dir) {
        if (dir == null || !dir.exists()) return;
        
        if (dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    deleteFiles(file);
                }
            }
        }
        dir.delete();
    }
    
    public String exportData() {
        JSONObject data = new JSONObject();
        
        try {
            data.put("device_id", getHashedDeviceId());
            data.put("exported_at", System.currentTimeMillis());
            data.put("analytics_consent", hasAnalyticsConsent());
            data.put("crash_reporting_consent", hasCrashReportingConsent());
            data.put("preferences", new JSONObject(prefs.getAll()));
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to export data", e);
        }
        
        return data.toString();
    }
    
    private String getHashedDeviceId() {
        try {
            android.security.keystore.KeyGenParameterSpec spec = new android.security.keystore.KeyGenParameterSpec.Builder(
                android.security.keystore.KeyProperties.PURPOSE_SIGN,
                android.security.keystore.KeyProperties.BLOCKING_SECTION_NONE)
                .build();
            
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            String androidId = android.provider.Settings.Secure.getString(
                context.getContentResolver(),
                android.provider.Settings.Secure.ANDROID_ID
            );
            digest.update(androidId.getBytes());
            byte[] hash = digest.digest();
            
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString().substring(0, 16);
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to hash device ID", e);
            return "unknown";
        }
    }
}
