# Phase 2: 性能优化 - 实现计划

## 📋 概述

Phase 2 目标：优化系统性能，包括视频编码效率、自适应码率控制、内存管理和电量优化，为商用版本提供流畅的用户体验。

---

## 1️⃣ 硬件编码加速

### 1.1 视频编码硬件加速

#### 技术方案

WebRTC 默认使用硬件编码（在支持的设备上），但需要确保配置正确。

**关键配置**：
- 启用 `VP8`/`VP9`/`H264` 硬件编码
- 配置编码器优先级
- 设置编码质量预设

#### 实现

**文件**: `android-agent/.../AgentService.java`

```java
private void initializeWebRTC() {
    PeerConnectionFactory.initialize(
        PeerConnectionFactory.InitializationOptions.builder(this)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
    );

    // 启用硬件加速编码
    DefaultVideoEncoderFactory encoderFactory = new DefaultVideoEncoderFactory(
        null,  // 硬件编码器首选
        true,  // 启用 VP8
        true   // 启用 VP9
    );

    // 配置编码参数
    VideoCodecVP8 vp8 = new VideoCodecVP8();
    vp8.startBitrate = 500000;  // 初始码率 500kbps
    vp8.maxBitrate = 2000000;   // 最大码率 2Mbps
    vp8.minBitrate = 100000;    // 最小码率 100kbps
    vp8.targetBitrate = 1500000; // 目标码率 1.5Mbps

    DefaultVideoDecoderFactory decoderFactory = new DefaultVideoDecoderFactory(null);

    PeerConnectionFactory.Builder builder = PeerConnectionFactory.builder()
        .setVideoEncoderFactory(encoderFactory)
        .setVideoDecoderFactory(decoderFactory);

    // 启用硬件加速
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        builder.setEnableHardwareVp8Codec(true);
    }

    peerConnectionFactory = builder.createPeerConnectionFactory();
}
```

### 1.2 H.264 硬件编码支持

#### 技术方案

在支持的设备上启用 H.264 硬件编码，提高兼容性和效率。

#### 实现

```java
// 在 build.gradle 中添加 H.264 支持
dependencies {
    implementation 'org.webrtc:google-webrtc:1.0.32006'
}

// 在初始化时启用 H.264
VideoCodecH264 h264 = new VideoCodecH264();
h264.profileId = VideoCodecH264.H264Profile.BASELINE.ordinal();
h264.levelId = VideoCodecH264.H264Level.LEVEL3_1.ordinal();
```

---

## 2️⃣ 自适应码率控制 (ABR)

### 2.1 码率自适应算法

#### 技术方案

根据网络状况动态调整视频码率：

- **网络质量监测**：实时监测网络带宽
- **码率调整策略**：根据 RTT、丢包率调整码率
- **平滑过渡**：避免码率突变导致视频卡顿

#### 实现

**文件**: `android-agent/.../BandwidthAdaptor.java`

```java
public class BandwidthAdaptor {
    private static final String TAG = "BandwidthAdaptor";
    
    // 码率等级
    public enum QualityLevel {
        LOW(100000, 320, 480),      // 流畅: 100kbps, 320x480
        MEDIUM(500000, 480, 854),  // 标清: 500kbps, 480x854
        HIGH(1500000, 720, 1280),  // 高清: 1.5Mbps, 720x1280
        ULTRA(3000000, 1080, 1920); // 超清: 3Mbps, 1080x1920
        
        public final int bitrate;
        public final int width;
        public final int height;
        
        QualityLevel(int bitrate, int width, int height) {
            this.bitrate = bitrate;
            this.width = width;
            this.height = height;
        }
    }
    
    private QualityLevel currentLevel = QualityLevel.MEDIUM;
    private int currentBitrate = 500000;
    private long lastRtt = 0;
    private float lastLossRate = 0f;
    
    // 统计窗口（毫秒）
    private static final long STATS_WINDOW_MS = 2000;
    private long statsStartTime = 0;
    private int packetsSent = 0;
    private int packetsLost = 0;
    
    public void onRttUpdated(long rtt) {
        this.lastRtt = rtt;
        adjustQuality();
    }
    
    public void onPacketLoss(float lossRate) {
        this.lastLossRate = lossRate;
        adjustQuality();
    }
    
    private void adjustQuality() {
        QualityLevel targetLevel = calculateTargetLevel();
        
        if (targetLevel != currentLevel) {
            changeQuality(targetLevel);
        }
    }
    
    private QualityLevel calculateTargetLevel() {
        // 基于 RTT 和丢包率计算目标质量
        if (lastRtt > 500 || lastLossRate > 0.1f) {
            return QualityLevel.LOW;
        } else if (lastRtt > 200 || lastLossRate > 0.05f) {
            return QualityLevel.MEDIUM;
        } else if (lastRtt < 100 && lastLossRate < 0.02f) {
            return QualityLevel.HIGH;
        }
        return currentLevel;
    }
    
    private void changeQuality(QualityLevel newLevel) {
        AppLogger.i(TAG, String.format("Changing quality from %s to %s",
                currentLevel.name(), newLevel.name()));
        
        currentLevel = newLevel;
        currentBitrate = newLevel.bitrate;
        
        // 通知编码器更新码率
        notifyEncoder();
    }
    
    public int getCurrentBitrate() {
        return currentBitrate;
    }
    
    public QualityLevel getCurrentLevel() {
        return currentLevel;
    }
    
    public int getVideoWidth() {
        return currentLevel.width;
    }
    
    public int getVideoHeight() {
        return currentLevel.height;
    }
    
    private void notifyEncoder() {
        // 通过回调通知编码器
        if (encoderCallback != null) {
            encoderCallback.onBitrateChanged(currentBitrate);
            encoderCallback.onResolutionChanged(currentLevel.width, currentLevel.height);
        }
    }
}
```

### 2.2 网络质量监测

#### 实现

**文件**: `android-agent/.../NetworkQualityMonitor.java`

```java
public class NetworkQualityMonitor {
    private static final String TAG = "NetworkQualityMonitor";
    
    private long totalRtt = 0;
    private int rttCount = 0;
    private long minRtt = Long.MAX_VALUE;
    private long maxRtt = 0;
    
    public void onRttReport(long rtt) {
        totalRtt += rtt;
        rttCount++;
        minRtt = Math.min(minRtt, rtt);
        maxRtt = Math.max(maxRtt, rtt);
    }
    
    public long getAverageRtt() {
        return rttCount > 0 ? totalRtt / rttCount : 0;
    }
    
    public String getNetworkQuality() {
        long avgRtt = getAverageRtt();
        
        if (avgRtt < 50) return "Excellent";
        if (avgRtt < 100) return "Good";
        if (avgRtt < 200) return "Fair";
        if (avgRtt < 500) return "Poor";
        return "Very Poor";
    }
    
    public void reset() {
        totalRtt = 0;
        rttCount = 0;
        minRtt = Long.MAX_VALUE;
        maxRtt = 0;
    }
}
```

---

## 3️⃣ 视频分辨率动态调整

### 3.1 分辨率自适应

#### 实现

```java
public class ResolutionManager {
    private static final String TAG = "ResolutionManager";
    
    private int currentWidth = 720;
    private int currentHeight = 1280;
    private boolean isAdjusting = false;
    
    public void updateResolution(int width, int height) {
        if (isAdjusting) return;
        
        if (width != currentWidth || height != currentHeight) {
            isAdjusting = true;
            AppLogger.i(TAG, String.format("Updating resolution: %dx%d -> %dx%d",
                    currentWidth, currentHeight, width, height));
            
            currentWidth = width;
            currentHeight = height;
            
            // 延迟重置标志，等待编码器完成切换
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                isAdjusting = false;
            }, 1000);
        }
    }
    
    public int[] getCurrentResolution() {
        return new int[] { currentWidth, currentHeight };
    }
}
```

### 3.2 设备性能监测

```java
public class PerformanceMonitor {
    private static final String TAG = "PerformanceMonitor";
    
    private int droppedFrames = 0;
    private int totalFrames = 0;
    private long lastFrameTime = 0;
    
    public void onFrameCaptured() {
        totalFrames++;
        lastFrameTime = System.currentTimeMillis();
    }
    
    public void onFrameDropped() {
        droppedFrames++;
        AppLogger.w(TAG, "Frame dropped");
    }
    
    public float getDropRate() {
        return totalFrames > 0 ? (float) droppedFrames / totalFrames : 0;
    }
    
    public boolean shouldReduceQuality() {
        return getDropRate() > 0.1f; // 丢帧率超过 10%
    }
}
```

---

## 4️⃣ 内存泄漏检测和修复

### 4.1 内存泄漏检测工具

#### 实现

**文件**: `android-agent/.../LeakDetector.java`

```java
public class LeakDetector {
    private static final String TAG = "LeakDetector";
    private static final long CHECK_INTERVAL = 60000; // 1分钟检查一次
    
    private ActivityManager activityManager;
    private Context context;
    private long startMemory = 0;
    
    public LeakDetector(Context context) {
        this.context = context;
        this.activityManager = (ActivityManager) 
            context.getSystemService(Context.ACTIVITY_SERVICE);
    }
    
    public void startMonitoring() {
        Runtime runtime = Runtime.getRuntime();
        startMemory = runtime.totalMemory() - runtime.freeMemory();
        
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                checkMemory();
                if (isMonitoring) {
                    new Handler(Looper.getMainLooper())
                        .postDelayed(this, CHECK_INTERVAL);
                }
            }
        }, CHECK_INTERVAL);
    }
    
    private void checkMemory() {
        Runtime runtime = Runtime.getRuntime();
        long usedMemory = runtime.totalMemory() - runtime.freeMemory();
        long delta = usedMemory - startMemory;
        
        AppLogger.i(TAG, String.format(
            "Memory: Used=%dMB, Delta=%dMB, Max=%dMB",
            usedMemory / 1024 / 1024,
            delta / 1024 / 1024,
            runtime.maxMemory() / 1024 / 1024
        ));
        
        if (delta > 50 * 1024 * 1024) { // 内存增长超过 50MB
            AppLogger.w(TAG, "Potential memory leak detected!");
            triggerGC();
        }
        
        if (usedMemory > runtime.maxMemory() * 0.8) {
            AppLogger.e(TAG, "Memory usage critical!");
            triggerGC();
            clearCaches();
        }
    }
    
    private void triggerGC() {
        AppLogger.i(TAG, "Triggering garbage collection");
        System.gc();
    }
    
    private void clearCaches() {
        // 清理图片缓存
        Glide.get(context).clearMemory();
        
        // 清理 WebRTC 缓存
        if (peerConnectionFactory != null) {
            // 释放未使用的资源
        }
    }
}
```

### 4.2 资源生命周期管理

#### 实现

```java
public class ResourceManager {
    
    public void releaseVideoSource() {
        if (videoSource != null) {
            videoSource.dispose();
            videoSource = null;
            AppLogger.i(TAG, "VideoSource released");
        }
    }
    
    public void releaseVideoTrack() {
        if (videoTrack != null) {
            videoTrack.dispose();
            videoTrack = null;
            AppLogger.i(TAG, "VideoTrack released");
        }
    }
    
    public void releasePeerConnection() {
        if (peerConnection != null) {
            peerConnection.close();
            peerConnection = null;
            AppLogger.i(TAG, "PeerConnection released");
        }
    }
    
    public void releaseAll() {
        releasePeerConnection();
        releaseVideoTrack();
        releaseVideoSource();
        releaseDataChannel();
        releaseSurface();
        
        if (surfaceTextureHelper != null) {
            surfaceTextureHelper.dispose();
            surfaceTextureHelper = null;
        }
        
        if (mediaProjection != null) {
            mediaProjection.stop();
            mediaProjection = null;
        }
        
        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
        }
        
        AppLogger.i(TAG, "All resources released");
    }
}
```

---

## 5️⃣ 电量优化

### 5.1 动态帧率调整

#### 实现

**文件**: `android-agent/.../BatteryOptimizer.java`

```java
public class BatteryOptimizer {
    private static final String TAG = "BatteryOptimizer";
    
    private boolean isScreenOn = true;
    private int currentFps = 25;
    private boolean isOptimizing = false;
    
    // 帧率设置
    public static final int FPS_HIGH = 30;   // 屏幕亮起
    public static final int FPS_MEDIUM = 20;  // 屏幕常亮模式
    public static final int FPS_LOW = 10;    // 屏幕熄灭或省电模式
    public static final int FPS_MINIMAL = 5; // 超低功耗
    
    private BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                onScreenOff();
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                onScreenOn();
            }
        }
    };
    
    public void onScreenOff() {
        isScreenOn = false;
        setFrameRate(FPS_LOW);
        AppLogger.i(TAG, "Screen off - reducing frame rate to " + FPS_LOW);
    }
    
    public void onScreenOn() {
        isScreenOn = true;
        setFrameRate(FPS_HIGH);
        AppLogger.i(TAG, "Screen on - setting frame rate to " + FPS_HIGH);
    }
    
    public void setFrameRate(int fps) {
        if (currentFps != fps) {
            currentFps = fps;
            
            if (videoCapturer != null) {
                videoCapturer.changeCaptureFormat(width, height, fps);
                AppLogger.i(TAG, "Frame rate changed to " + fps);
            }
        }
    }
    
    public void enableBatterySaving() {
        if (!isOptimizing) {
            isOptimizing = true;
            setFrameRate(FPS_MINIMAL);
            AppLogger.i(TAG, "Battery saving mode enabled");
        }
    }
    
    public void disableBatterySaving() {
        if (isOptimizing) {
            isOptimizing = false;
            setFrameRate(isScreenOn ? FPS_HIGH : FPS_LOW);
            AppLogger.i(TAG, "Battery saving mode disabled");
        }
    }
}
```

### 5.2 WiFi vs 移动数据优化

```java
public class DataModeOptimizer {
    
    public void adjustForWifi(boolean isWifi) {
        if (isWifi) {
            // WiFi: 提高码率和分辨率
            setHighQualityMode();
        } else {
            // 移动数据: 降低码率节省流量
            setDataSavingMode();
        }
    }
    
    private void setHighQualityMode() {
        bandwidthAdaptor.setTargetQuality(QualityLevel.HIGH);
        videoEncoder.setKeyFrameInterval(2); // 每2秒一个关键帧
    }
    
    private void setDataSavingMode() {
        bandwidthAdaptor.setTargetQuality(QualityLevel.MEDIUM);
        videoEncoder.setKeyFrameInterval(5); // 每5秒一个关键帧
    }
}
```

---

## 6️⃣ 性能监控 Dashboard

### 6.1 实时性能指标

```java
public class PerformanceDashboard {
    
    public static class Metrics {
        public long timestamp;
        public int fps;
        public int bitrate;
        public float dropRate;
        public long rtt;
        public long memoryUsed;
        public float cpuUsage;
        public float batteryLevel;
    }
    
    public Metrics collect() {
        Metrics m = new Metrics();
        m.timestamp = System.currentTimeMillis();
        m.fps = currentFps;
        m.bitrate = bandwidthAdaptor.getCurrentBitrate();
        m.dropRate = performanceMonitor.getDropRate();
        m.rtt = networkQualityMonitor.getAverageRtt();
        m.memoryUsed = getUsedMemory();
        m.cpuUsage = getCpuUsage();
        m.batteryLevel = getBatteryLevel();
        return m;
    }
    
    public void logMetrics() {
        Metrics m = collect();
        AppLogger.i(TAG, String.format(
            "Performance: FPS=%d, Bitrate=%dkbps, DropRate=%.1f%%, " +
            "RTT=%dms, Memory=%dMB, CPU=%.1f%%, Battery=%.0f%%",
            m.fps, m.bitrate / 1000, m.dropRate * 100,
            m.rtt, m.memoryUsed / 1024 / 1024, m.cpuUsage, m.batteryLevel
        ));
    }
}
```

---

## 📂 实现文件清单

| 文件 | 说明 |
|------|------|
| `BandwidthAdaptor.java` | 自适应码率控制 |
| `NetworkQualityMonitor.java` | 网络质量监测 |
| `ResolutionManager.java` | 分辨率动态调整 |
| `PerformanceMonitor.java` | 性能监测 |
| `LeakDetector.java` | 内存泄漏检测 |
| `ResourceManager.java` | 资源生命周期管理 |
| `BatteryOptimizer.java` | 电量优化 |
| `DataModeOptimizer.java` | 数据模式优化 |
| `PerformanceDashboard.java` | 性能监控面板 |

---

## 🧪 测试计划

### 性能基准测试

1. **编码性能测试**
   - CPU 占用率对比（软编码 vs 硬编码）
   - 编码延迟测试
   - 功耗对比

2. **码率自适应测试**
   - 模拟网络限速
   - 验证码率调整响应时间
   - 检查视频质量变化

3. **内存测试**
   - 长时间运行测试（2小时+）
   - 内存增长曲线
   - 内存峰值监控

4. **电量测试**
   - 屏幕常亮消耗
   - 屏幕熄灭消耗
   - 省电模式效果

### 压力测试

1. **高码率稳定性**
   - 30fps 1080p 编码
   - 长时间运行无崩溃

2. **网络切换测试**
   - WiFi ↔ 4G 切换
   - 码率平滑过渡

---

## 📊 性能目标

| 指标 | Phase 1 | Phase 2 目标 |
|------|---------|--------------|
| 编码延迟 | <100ms | <50ms |
| 帧率稳定性 | 90% | 95% |
| 内存占用 | <200MB | <150MB |
| CPU 占用 | <30% | <20% |
| 电池消耗 | 高 | 中等 |
| 码率自适应 | 无 | 平滑过渡 |

---

## ⏱️ 时间估算

| 任务 | 预计时间 | 依赖 |
|------|---------|------|
| 硬件编码加速 | 4小时 | Phase 1 |
| 自适应码率控制 | 6小时 | 无 |
| 分辨率动态调整 | 3小时 | 码率控制 |
| 内存泄漏修复 | 5小时 | Phase 1 |
| 电量优化 | 4小时 | 无 |
| 性能测试 | 8小时 | 所有功能 |
| **总计** | **30小时** | |

---

## 风险评估

| 风险 | 影响 | 概率 | 缓解措施 |
|------|------|------|---------|
| 硬件编码不稳定 | 高 | 中 | 降级到软编码方案 |
| 码率调整抖动 | 中 | 中 | 增加平滑过渡算法 |
| 内存泄漏未完全修复 | 高 | 低 | 持续监控和测试 |
| 电量优化影响视频质量 | 中 | 低 | 提供用户可调节选项 |

---

**文档版本**: 1.0  
**创建日期**: 2024年  
**负责人**: AI Assistant  
**状态**: Phase 2 计划完成
