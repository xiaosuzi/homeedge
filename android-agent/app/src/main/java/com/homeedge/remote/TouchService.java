package com.homeedge.remote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.Log;
import android.view.WindowManager;

public class TouchService extends AccessibilityService {
    private static final String TAG = "TouchService";

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "TouchService created");
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Log.d(TAG, "TouchService connected");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            return START_NOT_STICKY;
        }

        String action = intent.getAction();
        if (action == null) {
            return START_NOT_STICKY;
        }

        switch (action) {
            case "touchstart":
                int x = intent.getIntExtra("x", 0);
                int y = intent.getIntExtra("y", 0);
                performTap(x, y);
                break;

            case "touchmove":
                int moveX = intent.getIntExtra("x", 0);
                int moveY = intent.getIntExtra("y", 0);
                performDrag(moveX, moveY);
                break;

            case "touchend":
                break;

            case "scroll":
                int deltaX = intent.getIntExtra("deltaX", 0);
                int deltaY = intent.getIntExtra("deltaY", 0);
                performScroll(deltaX, deltaY);
                break;
        }

        return START_NOT_STICKY;
    }

    private void performTap(int x, int y) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            GestureDescription.Builder builder = new GestureDescription.Builder();
            Path path = new Path();
            path.moveTo(x, y);

            GestureDescription gesture = builder
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 100))
                    .build();

            dispatchGesture(gesture, new GestureResultCallback() {
                @Override
                public void onCompleted(GestureDescription gestureDescription) {
                    Log.d(TAG, "Tap completed at (" + x + ", " + y + ")");
                    super.onCompleted(gestureDescription);
                }

                @Override
                public void onCancelled(GestureDescription gestureDescription) {
                    Log.d(TAG, "Tap cancelled");
                    super.onCancelled(gestureDescription);
                }
            }, null);
        }
    }

    private void performDrag(int toX, int toY) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            GestureDescription.Builder builder = new GestureDescription.Builder();
            Path path = new Path();
            path.moveTo(toX - 10, toY - 10);
            path.lineTo(toX, toY);

            GestureDescription gesture = builder
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 200))
                    .build();

            dispatchGesture(gesture, null, null);
        }
    }

    private void performScroll(int deltaX, int deltaY) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            GestureDescription.Builder builder = new GestureDescription.Builder();
            Path path = new Path();

            int startX = 540;
            int startY = 1000;
            int endX = startX - deltaX;
            int endY = startY - deltaY;

            path.moveTo(startX, startY);
            path.lineTo(endX, endY);

            GestureDescription gesture = builder
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 300))
                    .build();

            dispatchGesture(gesture, null, null);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
