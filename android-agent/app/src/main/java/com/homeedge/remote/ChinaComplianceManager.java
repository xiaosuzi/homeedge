package com.homeedge.remote;

import android.content.Context;
import android.content.pm.PackageManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.util.HashMap;
import java.util.Map;

public class ChinaComplianceManager {
    private static final String TAG = "ChinaComplianceManager";

    private static final String CHINA_TURN_ENDPOINT = "cn-turn.homeedge.cn";
    private static final String CHINA_SIGNALING_ENDPOINT = "cn-signal.homeedge.cn";
    private static final String CHINA_API_ENDPOINT = "cn-api.homeedge.cn";

    private static final String[] CHINA_MCC = {"460"};

    private static ChinaComplianceManager instance;
    private Context context;
    private boolean isChinaRegion = false;
    private boolean complianceModeEnabled = true;

    public enum ComplianceRegion {
        CHINA_MAINLAND("中国大陆", "CN"),
        HONG_KONG("香港", "HK"),
        TAIWAN("台湾", "TW"),
        MACAU("澳门", "MO"),
        EU("欧盟", "EU"),
        INDIA("印度", "IN"),
        OTHER("其他", "XX");

        public final String name;
        public final String code;

        ComplianceRegion(String name, String code) {
            this.name = name;
            this.code = code;
        }
    }

    public enum DataResidency {
        LOCAL_ONLY("本地存储"),
        REGIONAL("区域存储"),
        GLOBAL("全球分布");

        public final String description;

        DataResidency(String description) {
            this.description = description;
        }
    }

    private ComplianceRegion currentRegion = ComplianceRegion.OTHER;
    private DataResidency currentDataResidency = DataResidency.GLOBAL;

    private ChinaComplianceManager(Context context) {
        this.context = context.getApplicationContext();
        detectRegion();
    }

    public static synchronized ChinaComplianceManager getInstance(Context context) {
        if (instance == null) {
            instance = new ChinaComplianceManager(context);
        }
        return instance;
    }

    private void detectRegion() {
        try {
            TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                String networkOperator = tm.getNetworkOperator();
                if (networkOperator != null && networkOperator.length() >= 3) {
                    String mcc = networkOperator.substring(0, 3);
                    String mnc = networkOperator.substring(3);

                    if ("460".equals(mcc)) {
                        currentRegion = ComplianceRegion.CHINA_MAINLAND;
                        isChinaRegion = true;
                        currentDataResidency = DataResidency.LOCAL_ONLY;
                        Log.i(TAG, "Detected China mainland region, MCC: " + mcc + ", MNC: " + mnc);
                    } else if ("454".equals(mcc)) {
                        currentRegion = ComplianceRegion.HONG_KONG;
                    } else if ("466".equals(mcc)) {
                        currentRegion = ComplianceRegion.TAIWAN;
                    } else if ("455".equals(mcc)) {
                        currentRegion = ComplianceRegion.MACAU;
                    } else {
                        detectEUIndiaRegion();
                    }
                } else {
                    detectEUIndiaRegion();
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot access telephony manager, using default region");
        }

        if (!isChinaRegion) {
            detectEUIndiaRegion();
        }
    }

    private void detectEUIndiaRegion() {
        try {
            PackageManager pm = context.getPackageManager();
            String packageName = context.getPackageName();
            if (pm != null) {
                String country = context.getResources().getConfiguration().getLocales().get(0).getCountry();
                if ("DE".equals(country) || "FR".equals(country) || "GB".equals(country) ||
                    "IT".equals(country) || "ES".equals(country) || "NL".equals(country)) {
                    currentRegion = ComplianceRegion.EU;
                    currentDataResidency = DataResidency.REGIONAL;
                } else if ("IN".equals(country)) {
                    currentRegion = ComplianceRegion.INDIA;
                    currentDataResidency = DataResidency.LOCAL_ONLY;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error detecting region", e);
        }
    }

    public boolean isInChina() {
        return isChinaRegion;
    }

    public boolean isInEU() {
        return currentRegion == ComplianceRegion.EU;
    }

    public boolean isInIndia() {
        return currentRegion == ComplianceRegion.INDIA;
    }

    public ComplianceRegion getCurrentRegion() {
        return currentRegion;
    }

    public DataResidency getDataResidency() {
        return currentDataResidency;
    }

    public String getCompliantTurnEndpoint() {
        switch (currentRegion) {
            case CHINA_MAINLAND:
                return CHINA_TURN_ENDPOINT;
            default:
                return "global-turn.homeedge.com";
        }
    }

    public String getCompliantSignalingEndpoint() {
        switch (currentRegion) {
            case CHINA_MAINLAND:
                return CHINA_SIGNALING_ENDPOINT;
            default:
                return "global-signal.homeedge.com";
        }
    }

    public String getCompliantApiEndpoint() {
        switch (currentRegion) {
            case CHINA_MAINLAND:
                return CHINA_API_ENDPOINT;
            default:
                return "api.homeedge.com";
        }
    }

    public String[] getCompliantStunServers() {
        switch (currentRegion) {
            case CHINA_MAINLAND:
                return new String[]{
                        "stun:stun.189.cn:3478",
                        "stun:stun.jsinfo.net:3478",
                        "stun:stun.cnooc.com:3478"
                };
            default:
                return new String[]{
                        "stun:stun.l.google.com:19302",
                        "stun:stun1.l.google.com:19302"
                };
        }
    }

    public String[] getCompliantTurnServers() {
        switch (currentRegion) {
            case CHINA_MAINLAND:
                return new String[]{
                        "turn:cn-turn.homeedge.cn:3478?transport=udp",
                        "turn:cn-turn.homeedge.cn:3478?transport=tcp",
                        "turn:cn-turn-2.homeedge.cn:3478?transport=udp"
                };
            default:
                return new String[]{
                        "turn:global-turn-1.homeedge.com:3478?transport=udp",
                        "turn:global-turn-2.homeedge.com:3478?transport=tcp"
                };
        }
    }

    public Map<String, String> getComplianceHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Compliance-Region", currentRegion.code);
        headers.put("X-Data-Residency", currentDataResidency.name());
        headers.put("X-Compliance-Version", "1.0");
        return headers;
    }

    public boolean requiresDataLocalProcessing() {
        return currentRegion == ComplianceRegion.CHINA_MAINLAND ||
               currentRegion == ComplianceRegion.INDIA;
    }

    public boolean requiresEUDataHandling() {
        return currentRegion == ComplianceRegion.EU;
    }

    public boolean isCompliantForCurrentRegion() {
        if (!complianceModeEnabled) {
            return true;
        }

        switch (currentRegion) {
            case CHINA_MAINLAND:
                return requiresDataLocalProcessing() &&
                       currentDataResidency == DataResidency.LOCAL_ONLY;
            case EU:
                return requiresEUDataHandling() &&
                       currentDataResidency != DataResidency.LOCAL_ONLY;
            default:
                return true;
        }
    }

    public void setComplianceMode(boolean enabled) {
        this.complianceModeEnabled = enabled;
        Log.i(TAG, "Compliance mode " + (enabled ? "enabled" : "disabled"));
    }

    public String getComplianceReport() {
        return String.format(
                "Compliance Report:\n" +
                "  Region: %s (%s)\n" +
                "  Data Residency: %s\n" +
                "  China Region: %s\n" +
                "  EU Region: %s\n" +
                "  India Region: %s\n" +
                "  Requires Local Processing: %s\n" +
                "  Requires EU Data Handling: %s\n" +
                "  Compliant: %s\n" +
                "  TURN Endpoint: %s\n" +
                "  Signaling Endpoint: %s",
                currentRegion.name, currentRegion.code,
                currentDataResidency.description,
                isChinaRegion ? "Yes" : "No",
                isInEU() ? "Yes" : "No",
                isInIndia() ? "Yes" : "No",
                requiresDataLocalProcessing() ? "Yes" : "No",
                requiresEUDataHandling() ? "Yes" : "No",
                isCompliantForCurrentRegion() ? "Yes" : "No",
                getCompliantTurnEndpoint(),
                getCompliantSignalingEndpoint()
        );
    }

    public static String getRegionDisplayName(ComplianceRegion region) {
        return region.name;
    }

    public static String getDataResidencyDisplayName(DataResidency residency) {
        return residency.description;
    }
}