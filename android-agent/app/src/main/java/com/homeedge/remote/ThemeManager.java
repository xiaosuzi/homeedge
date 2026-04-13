package com.homeedge.remote;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.View;
import android.view.Window;

import androidx.appcompat.app.AppCompatDelegate;

public class ThemeManager {
    private static final String TAG = "ThemeManager";
    private static final String PREFS_NAME = "ThemePrefs";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_FIRST_LAUNCH = "first_launch";

    public enum ThemeMode {
        SYSTEM(0, "跟随系统"),
        LIGHT(1, "浅色"),
        DARK(2, "深色");

        public final int value;
        public final String description;

        ThemeMode(int value, String description) {
            this.value = value;
            this.description = description;
        }

        public static ThemeMode fromValue(int value) {
            for (ThemeMode mode : values()) {
                if (mode.value == value) {
                    return mode;
                }
            }
            return SYSTEM;
        }
    }

    public static void initialize(Context context) {
        ThemeMode savedMode = getSavedThemeMode(context);
        applyTheme(context, savedMode);
        AppLogger.i(TAG, "Theme initialized: " + savedMode.description);
    }

    public static void applyTheme(Context context, ThemeMode mode) {
        int nightMode = getNightMode(mode);
        AppCompatDelegate.setDefaultNightMode(nightMode);

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_THEME_MODE, mode.value).apply();

        AppLogger.i(TAG, "Theme applied: " + mode.description);
    }

    public static ThemeMode getSavedThemeMode(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int value = prefs.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.value);
        return ThemeMode.fromValue(value);
    }

    private static int getNightMode(ThemeMode mode) {
        switch (mode) {
            case LIGHT:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case DARK:
                return AppCompatDelegate.MODE_NIGHT_YES;
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    public static boolean isFirstLaunch(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_FIRST_LAUNCH, true);
    }

    public static void setFirstLaunchComplete(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_FIRST_LAUNCH, false).apply();
    }

    public static void setStatusBarColor(Activity activity, ThemeMode mode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Window window = activity.getWindow();
            View decorView = window.getDecorView();

            int flags = decorView.getSystemUiVisibility();

            if (mode == ThemeMode.DARK) {
                flags |= View.SYSTEM_UI_FLAG_LAYOUT_DARK_STABLE;
                flags &= ~View.SYSTEM_UI_FLAG_LAYOUT_LIGHT_STABLE;
            } else if (mode == ThemeMode.LIGHT) {
                flags |= View.SYSTEM_UI_FLAG_LAYOUT_LIGHT_STABLE;
                flags &= ~View.SYSTEM_UI_FLAG_LAYOUT_DARK_STABLE;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            }

            decorView.setSystemUiVisibility(flags);
        }
    }

    public static boolean isDarkMode(Context context) {
        ThemeMode mode = getSavedThemeMode(context);
        if (mode == ThemeMode.SYSTEM) {
            return (context.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        }
        return mode == ThemeMode.DARK;
    }
}
