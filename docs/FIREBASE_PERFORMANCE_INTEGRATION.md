# Firebase Performance Integration Guide

## Overview

This guide documents the Firebase Performance Monitoring integration for the HomeEdge Android application.

## Requirements

1. **Firebase Project**: Create a project at [Firebase Console](https://console.firebase.google.com)
2. **Android Studio**: Latest version with Gradle 8.x support
3. **google-services.json**: Download from Firebase Console

## Setup Steps

### 1. Add Firebase to Your Project

#### Project-level build.gradle
```groovy
buildscript {
    dependencies {
        classpath 'com.google.gms:google-services:4.4.0'
        classpath 'com.google.firebase:firebase-perf-plugin:1.4.2'
    }
}
```

#### App-level build.gradle
```groovy
plugins {
    id 'com.android.application'
    id 'com.google.gms.google-services'
    id 'com.google.firebase.perf'
}
```

### 2. Download Configuration File

1. Go to Firebase Console > Project Settings
2. Download `google-services.json`
3. Place in `android-agent/app/` directory

### 3. Integrate Performance Monitoring

The app now includes Firebase Performance SDK with automatic HTTP request tracking.

## Key Metrics Tracked

### Automatic Traces
- **App startup time**: Cold start, hot start, time to first screen
- **App lifecycle**: Foreground/background transition times
- **HTTP requests**: All OkHttp requests are automatically traced

### Custom Traces

```java
// Add to your Activity or Application class
import com.google.firebase.perf.FirebasePerformance;
import com.google.firebase.perf.trace.Trace;

public class MainActivity extends AppCompatActivity {
    private Trace trace;

    @Override
    protected void onStart() {
        super.onStart();
        trace = FirebasePerformance.startTrace("activity_load_time");
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (trace != null) {
            trace.stop();
        }
    }
}
```

### Custom HTTP Headers for Backend Correlation

```java
import com.google.firebase.perf.FirebasePerformance;
import com.google.firebase.perf.metrics.HttpMethod;
import com.google.firebase.perf.metrics.PerfMetric;
import com.google.firebase.perf.metrics.Trace;

public class ApiClient {
    private static final String BASE_URL = "https://your-api-server.com";

    public void makeTrackedRequest() {
        Trace trace = FirebasePerformance.startTrace("api_request");

        try {
            OkHttpClient client = new OkHttpClient();
            Request request = new Request.Builder()
                .url(BASE_URL + "/api/devices")
                .addHeader("X-Request-ID", UUID.randomUUID().toString())
                .build();

            try (Response response = client.newCall(request).execute()) {
                trace.incrementMetric("success_count", 1);
                trace.putAttribute("status_code", String.valueOf(response.code()));
            }
        } catch (Exception e) {
            trace.incrementMetric("error_count", 1);
            trace.putAttribute("error_type", e.getClass().getSimpleName());
        } finally {
            trace.stop();
        }
    }
}
```

## Metrics Dashboard

### Firebase Console
1. Go to Firebase Console > Release & Monitor > Performance
2. View dashboard with:
   - App startup time
   - HTTP request latencies
   - Custom trace durations

### Key Screens

#### 1. Dashboard Overview
- Network requests by latency
- Slow renders (> 16ms)
- Crash-free users

#### 2. Network Performance
- Requests by endpoint
- Response time distribution
- Error rates by endpoint

#### 3. Startup Time
- Cold start duration
- Hot start duration
- Time to interactive

## Performance Benchmarks

| Metric | Good | Needs Improvement | Poor |
|--------|------|-------------------|------|
| Cold Start | < 2s | 2-4s | > 4s |
| HTTP Request | < 500ms | 500ms-2s | > 2s |
| Frame Rate | 60 fps | 30-60 fps | < 30 fps |
| Crash Rate | < 1% | 1-5% | > 5% |

## Troubleshooting

### Not seeing data?
1. Check `google-services.json` is correct
2. Ensure internet permission in manifest
3. Wait 24 hours for initial data

### Build errors?
```bash
./gradlew clean
./gradlew assembleDebug
```

### ProGuard issues?
Add to proguard-rules.pro:
```proguard
-keepattributes *Annotation*
-keep class com.google.firebase.** { *; }
```

## Integration with Backend Monitoring

To correlate mobile performance with backend traces, include these headers:

```java
Request.Builder builder = new Request.Builder()
    .url(url)
    .addHeader("X-Request-ID", generateRequestId())
    .addHeader("X-Device-ID", getDeviceId())
    .addHeader("X-App-Version", getAppVersion());
```

The backend should log these headers for cross-referencing.
