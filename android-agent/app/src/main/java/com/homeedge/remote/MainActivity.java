package com.homeedge.remote;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.perf.FirebasePerformance;
import com.google.firebase.perf.metrics.Trace;

public class MainActivity extends Activity {
    private static final int REQUEST_MEDIA_PROJECTION = 100;
    private static final int REQUEST_OVERLAY_PERMISSION = 101;
    private static final int PERMISSION_REQUEST_CODE = 102;

    private TextView statusText;
    private Button startButton;
    private Button stopButton;
    private TextView deviceIdText;

    private AgentService agentService;
    private Handler mainHandler;

    private Trace activityLoadTrace;
    private long activityStartTime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        activityStartTime = System.currentTimeMillis();

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mainHandler = new Handler(Looper.getMainLooper());

        statusText = findViewById(R.id.statusText);
        startButton = findViewById(R.id.startButton);
        stopButton = findViewById(R.id.stopButton);
        deviceIdText = findViewById(R.id.deviceIdText);

        updateStatus("就绪");

        startButton.setOnClickListener(v -> startAgent());
        stopButton.setOnClickListener(v -> stopAgent());

        checkPermissions();

        initializeFirebasePerformance();
    }

    private void initializeFirebasePerformance() {
        try {
            FirebasePerformanceManager perfManager = FirebasePerformanceManager.getInstance();
            perfManager.initialize();

            activityLoadTrace = FirebasePerformance.getInstance().newTrace("main_activity_load");
            activityLoadTrace.start();

            FirebasePerformance.getInstance().setPerformanceCollectionEnabled(true);
        } catch (Exception e) {
            android.util.Log.e("MainActivity", "Failed to initialize Firebase Performance", e);
        }
    }

    private void checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                updateStatus("需要悬浮窗权限");
                requestOverlayPermission();
            } else {
                checkMediaProjection();
            }
        }
    }

    private void requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            intent.setData(android.net.Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
        }
    }

    private void checkMediaProjection() {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (mpm != null) {
            mpm.createScreenCaptureIntent();
        }
    }

    private void startAgent() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "需要悬浮窗权限", Toast.LENGTH_LONG).show();
            requestOverlayPermission();
            return;
        }

        updateStatus("启动中...");

        Intent serviceIntent = new Intent(this, AgentService.class);
        serviceIntent.setAction("START");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }

        startButton.setEnabled(false);
        stopButton.setEnabled(true);
        updateStatus("运行中");
    }

    private void stopAgent() {
        Intent serviceIntent = new Intent(this, AgentService.class);
        serviceIntent.setAction("STOP");
        startService(serviceIntent);

        startButton.setEnabled(true);
        stopButton.setEnabled(false);
        updateStatus("已停止");
    }

    private void updateStatus(String status) {
        mainHandler.post(() -> statusText.setText("状态: " + status));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_MEDIA_PROJECTION) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                startButton.setEnabled(true);
                updateStatus("就绪 - 点击开始运行");
            } else {
                updateStatus("屏幕捕获权限被拒绝");
            }
        } else if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
                checkMediaProjection();
            } else {
                updateStatus("需要悬浮窗权限才能运行");
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (activityLoadTrace != null) {
            try {
                long duration = System.currentTimeMillis() - activityStartTime;
                activityLoadTrace.incrementMetric("duration_ms", duration);
                activityLoadTrace.stop();
            } catch (Exception e) {
                android.util.Log.e("MainActivity", "Failed to stop activity trace", e);
            }
        }
        super.onDestroy();
    }
}
