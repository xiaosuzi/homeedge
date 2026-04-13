package com.homeedge.remote;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;

import androidx.core.app.NotificationCompat;

public class ConnectionMonitor {
    private static final String TAG = "ConnectionMonitor";
    private static final long PING_TIMEOUT = 15000L;
    private static final long CHECK_INTERVAL = 5000L;

    private Context context;
    private long lastPingTime = 0;
    private boolean isMonitoring = false;
    private Handler handler;
    private ConnectionListener listener;
    private Runnable checkRunnable;

    private static final String CHANNEL_ID = "ConnectionMonitorChannel";
    private static final int NOTIFICATION_ID = 1002;

    public interface ConnectionListener {
        void onConnectionTimeout();
        void onConnectionRestored();
        void onPingReceived();
    }

    public ConnectionMonitor(Context context) {
        this.context = context;
        this.handler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
    }

    public void setListener(ConnectionListener listener) {
        this.listener = listener;
    }

    public void startMonitoring() {
        if (isMonitoring) {
            AppLogger.w(TAG, "Already monitoring");
            return;
        }

        isMonitoring = true;
        lastPingTime = System.currentTimeMillis();

        AppLogger.i(TAG, "Connection monitoring started");

        checkRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isMonitoring) return;

                if (lastPingTime > 0) {
                    long elapsed = System.currentTimeMillis() - lastPingTime;

                    if (elapsed > PING_TIMEOUT * 2) {
                        AppLogger.w(TAG, String.format("Connection timeout detected! Elapsed: %d ms", elapsed));
                        if (listener != null) {
                            listener.onConnectionTimeout();
                        }
                        showConnectionLostNotification();
                    } else if (elapsed > PING_TIMEOUT) {
                        AppLogger.w(TAG, String.format("Connection may be unstable. Elapsed: %d ms", elapsed));
                        showConnectionUnstableNotification();
                    }
                }

                handler.postDelayed(this, CHECK_INTERVAL);
            }
        };

        handler.postDelayed(checkRunnable, CHECK_INTERVAL);
    }

    public void stopMonitoring() {
        isMonitoring = false;
        if (checkRunnable != null) {
            handler.removeCallbacks(checkRunnable);
        }
        AppLogger.i(TAG, "Connection monitoring stopped");
    }

    public void onPingReceived() {
        lastPingTime = System.currentTimeMillis();
        AppLogger.d(TAG, "Ping received from server");

        if (listener != null) {
            listener.onPingReceived();
        }

        cancelNotifications();
    }

    public void onConnectionEstablished() {
        lastPingTime = System.currentTimeMillis();
        AppLogger.i(TAG, "Connection established");

        if (listener != null) {
            listener.onConnectionRestored();
        }

        cancelNotifications();
    }

    public void reset() {
        lastPingTime = 0;
        cancelNotifications();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "连接监控",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("监控与服务器的连接状态");

            NotificationManager notificationManager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    private void showConnectionLostNotification() {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("连接已断开")
                .setContentText("正在尝试重新连接...")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingIntent)
                .setAutoCancel(false);

        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, builder.build());
        }
    }

    private void showConnectionUnstableNotification() {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("连接不稳定")
                .setContentText("网络连接可能存在问题")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true);

        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID + 1, builder.build());
        }
    }

    private void cancelNotifications() {
        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFICATION_ID);
            notificationManager.cancel(NOTIFICATION_ID + 1);
        }
    }

    public boolean isMonitoring() {
        return isMonitoring;
    }

    public long getLastPingTime() {
        return lastPingTime;
    }
}
