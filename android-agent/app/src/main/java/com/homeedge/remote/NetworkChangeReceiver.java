package com.homeedge.remote;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;

public class NetworkChangeReceiver extends BroadcastReceiver {
    private static final String TAG = "NetworkChangeReceiver";

    private NetworkChangeListener listener;

    public interface NetworkChangeListener {
        void onNetworkChanged(NetworkInfo networkInfo);
        void onNetworkAvailable(NetworkInfo networkInfo);
        void onNetworkUnavailable();
    }

    public void setListener(NetworkChangeListener listener) {
        this.listener = listener;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ConnectivityManager.CONNECTIVITY_ACTION.equals(intent.getAction())) {
            ConnectivityManager cm = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);

            if (cm == null) {
                AppLogger.w(TAG, "ConnectivityManager is null");
                return;
            }

            NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
            String networkType = "Unknown";
            boolean isConnected = false;

            if (activeNetwork != null && activeNetwork.isConnected()) {
                isConnected = true;
                networkType = getNetworkTypeName(activeNetwork);

                AppLogger.i(TAG, String.format("Network changed: %s (%s), Connected: %s",
                        networkType,
                        activeNetwork.getSubtypeName(),
                        isConnected));

                if (listener != null) {
                    listener.onNetworkChanged(activeNetwork);
                    listener.onNetworkAvailable(activeNetwork);
                }
            } else {
                AppLogger.w(TAG, "Network unavailable");

                if (listener != null) {
                    listener.onNetworkUnavailable();
                }
            }

            if (listener != null) {
                notifyAgentService(context, isConnected, networkType);
            }
        }
    }

    private String getNetworkTypeName(NetworkInfo networkInfo) {
        if (networkInfo == null) return "None";

        int type = networkInfo.getType();
        String typeName = networkInfo.getTypeName();

        switch (type) {
            case ConnectivityManager.TYPE_WIFI:
                return "WiFi";
            case ConnectivityManager.TYPE_MOBILE:
                return "Mobile (" + networkInfo.getSubtypeName() + ")";
            case ConnectivityManager.TYPE_ETHERNET:
                return "Ethernet";
            case ConnectivityManager.TYPE_BLUETOOTH:
                return "Bluetooth";
            default:
                return typeName;
        }
    }

    private void notifyAgentService(Context context, boolean isConnected, String networkType) {
        try {
            Intent serviceIntent = new Intent(context, AgentService.class);
            serviceIntent.setAction("NETWORK_CHANGED");
            serviceIntent.putExtra("isConnected", isConnected);
            serviceIntent.putExtra("networkType", networkType);
            context.startService(serviceIntent);
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to notify AgentService", e);
        }
    }

    public static boolean isNetworkAvailable(Context context) {
        ConnectivityManager cm = (ConnectivityManager)
                context.getSystemService(Context.CONNECTIVITY_SERVICE);

        if (cm == null) return false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = cm.getActiveNetwork();
            if (network == null) return false;

            NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
            return capabilities != null && (
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            );
        } else {
            NetworkInfo networkInfo = cm.getActiveNetworkInfo();
            return networkInfo != null && networkInfo.isConnected();
        }
    }

    public static boolean isWifiConnected(Context context) {
        ConnectivityManager cm = (ConnectivityManager)
                context.getSystemService(Context.CONNECTIVITY_SERVICE);

        if (cm == null) return false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = cm.getActiveNetwork();
            if (network == null) return false;

            NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
            return capabilities != null &&
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } else {
            NetworkInfo networkInfo = cm.getActiveNetworkInfo();
            return networkInfo != null &&
                    networkInfo.getType() == ConnectivityManager.TYPE_WIFI &&
                    networkInfo.isConnected();
        }
    }
}
