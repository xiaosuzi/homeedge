package com.homeedge.remote;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.Toast;

public class ErrorHandler {
    private static final String TAG = "ErrorHandler";

    public static final int ERROR_NETWORK_UNAVAILABLE = 1001;
    public static final int ERROR_SERVER_UNREACHABLE = 1002;
    public static final int ERROR_TIMEOUT = 1003;
    public static final int ERROR_AUTH_FAILED = 1004;
    public static final int ERROR_PERMISSION_DENIED = 1005;
    public static final int ERROR_ENCRYPTION_FAILED = 1006;
    public static final int ERROR_WEBRTC_FAILED = 1007;
    public static final int ERROR_UNKNOWN = 9999;

    public static void showError(Context context, String title, String message) {
        if (context == null) return;

        try {
            new AlertDialog.Builder(context)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                        }
                    })
                    .setIcon(android.R.drawable.ic_dialog_alert)
                    .show();
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to show error dialog", e);
            Toast.makeText(context, title + ": " + message, Toast.LENGTH_LONG).show();
        }
    }

    public static void showError(Context context, int errorType) {
        String title = getErrorTitle(errorType);
        String message = getErrorMessage(errorType);
        showError(context, title, message);
    }

    public static void showError(Context context, int errorType, Throwable throwable) {
        String title = getErrorTitle(errorType);
        String message = getErrorMessage(errorType) + "\n\n错误详情: " + throwable.getMessage();
        showError(context, title, message);
        AppLogger.e(TAG, "Error occurred", throwable);
    }

    public static String getErrorTitle(int errorType) {
        switch (errorType) {
            case ERROR_NETWORK_UNAVAILABLE:
                return "网络不可用";
            case ERROR_SERVER_UNREACHABLE:
                return "无法连接服务器";
            case ERROR_TIMEOUT:
                return "连接超时";
            case ERROR_AUTH_FAILED:
                return "认证失败";
            case ERROR_PERMISSION_DENIED:
                return "权限不足";
            case ERROR_ENCRYPTION_FAILED:
                return "加密错误";
            case ERROR_WEBRTC_FAILED:
                return "视频通话错误";
            default:
                return "发生错误";
        }
    }

    public static String getErrorMessage(int errorType) {
        switch (errorType) {
            case ERROR_NETWORK_UNAVAILABLE:
                return "请检查您的网络连接，确保设备已连接到 WiFi 或移动数据网络。";

            case ERROR_SERVER_UNREACHABLE:
                return "服务器暂时不可用，请稍后重试。\n\n如果问题持续存在，请联系技术支持。";

            case ERROR_TIMEOUT:
                return "连接服务器超时，请检查网络状况后重试。";

            case ERROR_AUTH_FAILED:
                return "设备认证失败，请重新启动应用或联系管理员。";

            case ERROR_PERMISSION_DENIED:
                return "缺少必要的权限。\n\n请在设置中授予应用所需的权限后重试。";

            case ERROR_ENCRYPTION_FAILED:
                return "数据传输加密失败。\n\n请重新启动应用。";

            case ERROR_WEBRTC_FAILED:
                return "视频通话建立失败。\n\n请检查网络连接后重试。";

            default:
                return "发生未知错误，请重启应用尝试解决。\n\n如果问题持续存在，请联系技术支持。";
        }
    }

    public static void showReconnectingDialog(Context context) {
        if (context == null) return;

        try {
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setTitle("正在重新连接...")
                    .setMessage("与服务器的连接已断开，正在尝试重新连接。请稍候...")
                    .setCancelable(false)
                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                            AppLogger.i(TAG, "User cancelled reconnection");
                        }
                    })
                    .create();

            dialog.show();
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to show reconnecting dialog", e);
            Toast.makeText(context, "正在重新连接...", Toast.LENGTH_SHORT).show();
        }
    }

    public static void showNetworkChangedDialog(Context context, String networkType) {
        if (context == null) return;

        try {
            new AlertDialog.Builder(context)
                    .setTitle("网络已切换")
                    .setMessage("网络连接已从 " + networkType + " 切换，应用将自动重连。")
                    .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                        }
                    })
                    .setIcon(android.R.drawable.ic_dialog_info)
                    .show();
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to show network changed dialog", e);
        }
    }

    public static void showPermissionRequestDialog(Context context, String permission) {
        if (context == null) return;

        String message;
        if ("overlay".equals(permission)) {
            message = "需要悬浮窗权限来显示控制界面。\n\n请在设置中启用悬浮窗权限。";
        } else if ("mediaProjection".equals(permission)) {
            message = "需要屏幕录制权限来捕获设备屏幕。\n\n请允许屏幕录制以启用远程控制功能。";
        } else {
            message = "需要 " + permission + " 权限来运行应用。";
        }

        try {
            new AlertDialog.Builder(context)
                    .setTitle("需要权限")
                    .setMessage(message)
                    .setPositiveButton("去设置", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                        }
                    })
                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                        }
                    })
                    .setIcon(android.R.drawable.ic_dialog_alert)
                    .show();
        } catch (Exception e) {
            AppLogger.e(TAG, "Failed to show permission dialog", e);
            Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        }
    }

    public static void showSuccessToast(Context context, String message) {
        if (context == null) return;
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    public static void showInfoToast(Context context, String message) {
        if (context == null) return;
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }

    public static void logError(int errorType, String details) {
        AppLogger.e(TAG, String.format("Error Type: %d, Details: %s", errorType, details));
    }

    public static void logError(int errorType, String details, Throwable throwable) {
        AppLogger.e(TAG, String.format("Error Type: %d, Details: %s", errorType, details), throwable);
    }
}
