package com.homeedge.remote;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppLogger {
    private static final String TAG = "HomeEdge";
    private static final String LOG_FILE = "app.log";
    private static final String ERROR_FILE = "error.log";
    private static final int MAX_LOG_SIZE = 5 * 1024 * 1024;

    private static boolean isDebug = true;
    private static Context appContext;
    private static ExecutorService logExecutor = Executors.newSingleThreadExecutor();

    public static void init(Context context) {
        appContext = context.getApplicationContext();
    }

    public static void d(String message) {
        if (isDebug) {
            Log.d(TAG, message);
            writeToFile("DEBUG", message);
        }
    }

    public static void d(String tag, String message) {
        if (isDebug) {
            Log.d(tag, message);
            writeToFile("DEBUG", "[" + tag + "] " + message);
        }
    }

    public static void i(String message) {
        Log.i(TAG, message);
        writeToFile("INFO", message);
    }

    public static void i(String tag, String message) {
        Log.i(tag, message);
        writeToFile("INFO", "[" + tag + "] " + message);
    }

    public static void w(String message) {
        Log.w(TAG, message);
        writeToFile("WARN", message);
    }

    public static void w(String tag, String message) {
        Log.w(tag, message);
        writeToFile("WARN", "[" + tag + "] " + message);
    }

    public static void e(String message) {
        Log.e(TAG, message);
        writeToFile("ERROR", message);
    }

    public static void e(String tag, String message) {
        Log.e(tag, message);
        writeToFile("ERROR", "[" + tag + "] " + message);
    }

    public static void e(String message, Throwable throwable) {
        Log.e(TAG, message, throwable);
        String stackTrace = Log.getStackTraceString(throwable);
        writeToFile("ERROR", message + "\n" + stackTrace);
    }

    public static void e(String tag, String message, Throwable throwable) {
        Log.e(tag, message, throwable);
        String stackTrace = Log.getStackTraceString(throwable);
        writeToFile("ERROR", "[" + tag + "] " + message + "\n" + stackTrace);
    }

    private static void writeToFile(String level, String message) {
        if (appContext == null) return;

        logExecutor.execute(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
                        .format(new Date());
                String log = String.format("[%s] [%s] [%s] %s%n",
                        timestamp, level, TAG, message);

                File logFile = new File(appContext.getFilesDir(), LOG_FILE);
                rotateLogIfNeeded(logFile);

                FileOutputStream fos = new FileOutputStream(logFile, true);
                fos.write(log.getBytes());
                fos.close();

                if ("ERROR".equals(level)) {
                    File errorFile = new File(appContext.getFilesDir(), ERROR_FILE);
                    FileOutputStream errorFos = new FileOutputStream(errorFile, true);
                    errorFos.write(log.getBytes());
                    errorFos.close();
                }
            } catch (IOException e) {
                Log.e(TAG, "Failed to write log", e);
            }
        });
    }

    private static void rotateLogIfNeeded(File logFile) {
        if (logFile.exists() && logFile.length() > MAX_LOG_SIZE) {
            try {
                File rotatedFile = new File(appContext.getFilesDir(), LOG_FILE + ".old");
                if (rotatedFile.exists()) {
                    rotatedFile.delete();
                }
                logFile.renameTo(rotatedFile);
            } catch (Exception e) {
                Log.e(TAG, "Failed to rotate log", e);
            }
        }
    }

    public static String getLogContent() {
        if (appContext == null) return "";

        try {
            File logFile = new File(appContext.getFilesDir(), LOG_FILE);
            if (logFile.exists()) {
                byte[] bytes = new byte[(int) logFile.length()];
                java.io.FileInputStream fis = new java.io.FileInputStream(logFile);
                fis.read(bytes);
                fis.close();
                return new String(bytes);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to read log", e);
        }

        return "";
    }

    public static void clearLogs() {
        if (appContext == null) return;

        try {
            File logFile = new File(appContext.getFilesDir(), LOG_FILE);
            File errorFile = new File(appContext.getFilesDir(), ERROR_FILE);

            if (logFile.exists()) logFile.delete();
            if (errorFile.exists()) errorFile.delete();

            Log.i(TAG, "Logs cleared");
        } catch (Exception e) {
            Log.e(TAG, "Failed to clear logs", e);
        }
    }
}
