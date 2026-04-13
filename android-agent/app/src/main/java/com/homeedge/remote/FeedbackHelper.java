package com.homeedge.remote;

import android.app.Activity;
import android.content.Context;
import android.view.View;

import com.google.android.material.snackbar.Snackbar;

public class FeedbackHelper {
    private static final String TAG = "FeedbackHelper";

    public static void showConnectionSuccess(Context context) {
        showSnackbar(context, "已成功连接到服务器", null, true);
    }

    public static void showConnectionError(Context context, String message) {
        showSnackbar(context, "连接失败: " + message, "重试", false);
    }

    public static void showReconnecting(Context context) {
        showSnackbar(context, "正在重新连接...", null, true);
    }

    public static void showDisconnected(Context context) {
        showSnackbar(context, "已断开连接", null, true);
    }

    public static void showQualityChanged(Context context, String quality) {
        showSnackbar(context, "画质已调整为: " + quality, null, true);
    }

    public static void showNetworkChanged(Context context, String networkType) {
        showSnackbar(context, "网络已切换到: " + networkType, null, true);
    }

    public static void showServerUnreachable(Context context) {
        showSnackbar(context, "无法连接到服务器，请检查网络连接", "设置", false);
    }

    public static void showPermissionDenied(Context context, String permission) {
        showSnackbar(context, "缺少权限: " + permission, "设置", false);
    }

    public static void showScreenCaptureStarted(Context context) {
        showSnackbar(context, "屏幕捕获已启动", null, true);
    }

    public static void showScreenCaptureError(Context context) {
        showSnackbar(context, "屏幕捕获失败", "重试", false);
    }

    public static void showServiceStarted(Context context) {
        showSnackbar(context, "服务已启动", null, true);
    }

    public static void showServiceStopped(Context context) {
        showSnackbar(context, "服务已停止", null, true);
    }

    public static void showSettingsSaved(Context context) {
        showSnackbar(context, "设置已保存", null, true);
    }

    public static void showError(Context context, String message) {
        showSnackbar(context, "错误: " + message, null, false);
    }

    public static void showInfo(Context context, String message) {
        showSnackbar(context, message, null, true);
    }

    private static void showSnackbar(Context context, String message, String actionText, boolean isSuccess) {
        View view = null;
        if (context instanceof Activity) {
            view = ((Activity) context).findViewById(android.R.id.content);
        }

        if (view == null) {
            AppLogger.w(TAG, "Cannot find content view for Snackbar");
            return;
        }

        int backgroundColor;
        if (isSuccess) {
            backgroundColor = context.getColor(R.color.success);
        } else {
            backgroundColor = context.getColor(R.color.md_theme_light_error);
        }

        Snackbar snackbar = Snackbar.make(view, message, Snackbar.LENGTH_LONG);

        if (actionText != null) {
            snackbar.setAction(actionText, v -> {
                AppLogger.d(TAG, "Snackbar action clicked: " + actionText);
            });
            snackbar.setActionTextColor(context.getColor(android.R.color.white));
        }

        snackbar.setBackgroundTint(backgroundColor);
        snackbar.setTextColor(context.getColor(android.R.color.white));

        snackbar.show();

        AppLogger.d(TAG, "Snackbar shown: " + message);
    }

    public static void dismissSnackbar(View view) {
        if (view != null) {
            Snackbar snackbar = Snackbar.make(view, "", Snackbar.LENGTH_SHORT);
            snackbar.dismiss();
        }
    }
}
