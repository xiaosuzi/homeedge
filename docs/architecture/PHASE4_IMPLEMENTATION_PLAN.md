# Phase 4: 企业特性 - 实现计划

## 📋 概述

Phase 4 目标：为企业级应用提供完整的设备管理、配置推送、统计报表、隐私合规、监控仪表板等功能支持。

---

## 1️⃣ 设备分组管理

### 1.1 服务器端设备分组

```javascript
// cloud-server/deviceGroupManager.js

class DeviceGroupManager {
  constructor() {
    this.groups = new Map(); // groupId -> { name, description, deviceIds: Set, createdAt, updatedAt }
  }

  createGroup(name, description) {
    const groupId = crypto.randomUUID();
    this.groups.set(groupId, {
      id: groupId,
      name,
      description,
      deviceIds: new Set(),
      createdAt: new Date(),
      updatedAt: new Date()
    });
    
    AppLogger.info('DeviceGroupManager', `Group created: ${name} (${groupId})`);
    return groupId;
  }

  addDeviceToGroup(groupId, deviceId) {
    const group = this.groups.get(groupId);
    if (group) {
      group.deviceIds.add(deviceId);
      group.updatedAt = new Date();
      AppLogger.info('DeviceGroupManager', `Device ${deviceId} added to group ${group.name}`);
    }
  }

  removeDeviceFromGroup(groupId, deviceId) {
    const group = this.groups.get(groupId);
    if (group) {
      group.deviceIds.delete(deviceId);
      group.updatedAt = new Date();
      AppLogger.info('DeviceGroupManager', `Device ${deviceId} removed from group ${group.name}`);
    }
  }

  getDevicesInGroup(groupId) {
    return Array.from(this.groups.get(groupId)?.deviceIds || []);
  }

  getAllGroups() {
    return Array.from(this.groups.values()).map(g => ({
      id: g.id,
      name: g.name,
      description: g.description,
      deviceCount: g.deviceIds.size,
      createdAt: g.createdAt,
      updatedAt: g.updatedAt
    }));
  }
}
```

### 1.2 REST API 端点

```javascript
// 创建设备分组
app.post('/api/device-groups', (req, res) => {
  const { name, description } = req.body;
  
  if (!name) {
    return res.status(400).json({ 
      success: false, 
      error: 'Group name is required' 
    });
  }
  
  const groupId = deviceGroupManager.createGroup(name, description || '');
  
  res.json({ 
    success: true, 
    groupId,
    message: 'Group created successfully' 
  });
});

// 获取所有分组
app.get('/api/device-groups', (req, res) => {
  const groups = deviceGroupManager.getAllGroups();
  res.json({ success: true, groups });
});

// 添加设备到分组
app.post('/api/device-groups/:groupId/devices', (req, res) => {
  const { groupId } = req.params;
  const { deviceId } = req.body;
  
  if (!deviceId) {
    return res.status(400).json({ 
      success: false, 
      error: 'Device ID is required' 
    });
  }
  
  deviceGroupManager.addDeviceToGroup(groupId, deviceId);
  res.json({ success: true, message: 'Device added to group' });
});

// 批量移动设备到分组
app.post('/api/device-groups/:groupId/devices/batch', (req, res) => {
  const { groupId } = req.params;
  const { deviceIds } = req.body;
  
  if (!Array.isArray(deviceIds)) {
    return res.status(400).json({ 
      success: false, 
      error: 'deviceIds array is required' 
    });
  }
  
  deviceIds.forEach(deviceId => {
    deviceGroupManager.addDeviceToGroup(groupId, deviceId);
  });
  
  res.json({ 
    success: true, 
    count: deviceIds.length,
    message: `${deviceIds.length} devices added to group` 
  });
});
```

---

## 2️⃣ 远程配置推送

### 2.1 配置推送服务器端

```javascript
// cloud-server/configPush.js

class ConfigPushServer {
  constructor() {
    this.configs = new Map(); // deviceId -> { config, version, timestamp }
  }

  broadcastConfig(config) {
    // 推送到所有设备或指定设备
    const { targetDeviceIds } = config;
    
    if (targetDeviceIds === 'all') {
      // 广播到所有在线设备
      deviceConnections.forEach((ws, deviceId) => {
        this.pushConfig(ws, config);
      });
    } else if (Array.isArray(targetDeviceIds)) {
      // 推送到指定设备
      targetDeviceIds.forEach(deviceId => {
        const ws = deviceConnections.get(deviceId);
        if (ws) {
          this.pushConfig(ws, config);
        }
      });
    }
  }

  pushConfig(ws, config) {
    const configMessage = {
      type: 'config_update',
      config: {
        ...config,
        timestamp: Date.now()
      }
    };
    
    ws.send(JSON.stringify(configMessage));
    AppLogger.info('ConfigPush', `Config pushed to device`);
  }

  scheduleConfigUpdate(groupId, config, schedule) {
    // 定时推送配置
    setTimeout(() => {
      this.broadcastConfig(config);
    }, schedule.delay || 0);
  }
}
```

### 2.2 Android 端配置接收

```java
// AgentService.java

private ConfigReceiver configReceiver;

private void initializeConfigReceiver() {
    configReceiver = new ConfigReceiver(new ConfigReceiver.ConfigListener() {
        @Override
        public void onConfigReceived(Config config) {
            AppLogger.i(TAG, "Received remote config: " + config);
            applyConfig(config);
        }

        @Override
        public void onConfigError(String error) {
            AppLogger.e(TAG, "Config error: " + error);
        }
    });
}

private void applyConfig(Config config) {
    // 应用新配置
    if (config.videoQuality != null) {
        bandwidthAdaptor.setQualityLevel(
            BandwidthAdaptor.QualityLevel.values()[config.videoQuality]
        );
    }
    
    if (config.fpsLimit != null) {
        batteryOptimizer.setFrameRate(config.fpsLimit);
    }
    
    if (config.serverUrl != null) {
        // 重新连接新服务器
        wsClient.updateServerUrl(config.serverUrl);
    }
    
    // 保存配置到本地
    preferencesManager.applyRemoteConfig(config);
}
```

---

## 3️⃣ 使用统计报表

### 3.1 服务器端统计收集

```javascript
// cloud-server/usageStats.js

class UsageStats {
  constructor() {
    this.stats = {
      totalConnections: 0,
      totalMessages: 0,
      totalDataTransferred: 0,
      deviceStats: new Map(), // deviceId -> stats
      sessionStats: [], // session logs
    };
  }

  recordConnection(deviceId) {
    this.stats.totalConnections++;
    if (!this.stats.deviceStats.has(deviceId)) {
      this.stats.deviceStats.set(deviceId, {
        deviceId,
        connections: 0,
        messages: 0,
        bytesTransferred: 0,
        uptime: 0,
        lastSeen: Date.now()
      });
    }
    const device = this.stats.deviceStats.get(deviceId);
    device.connections++;
    device.lastSeen = Date.now();
  }

  recordMessage(deviceId, bytes) {
    this.stats.totalMessages++;
    this.stats.totalDataTransferred += bytes;
    const device = this.stats.deviceStats.get(deviceId);
    if (device) {
      device.messages++;
      device.bytesTransferred += bytes;
    }
  }

  getReport() {
    return {
      summary: {
        totalConnections: this.stats.totalConnections,
        totalMessages: this.stats.totalMessages,
        totalDataTransferred: this.stats.totalDataTransferred,
        activeDevices: deviceConnections.size,
        timestamp: new Date()
      },
      devices: Array.from(this.stats.deviceStats.values()),
      sessions: this.stats.sessionStats.slice(-100) // 最近100条会话
    };
  }

  getDeviceReport(deviceId) {
    return this.stats.deviceStats.get(deviceId);
  }
}

// REST API
app.get('/api/stats', (req, res) => {
  res.json(usageStats.getReport());
});

app.get('/api/stats/device/:deviceId', (req, res) => {
  const report = usageStats.getDeviceReport(req.params.deviceId);
  if (report) {
    res.json({ success: true, ...report });
  } else {
    res.status(404).json({ success: false, error: 'Device not found' });
  }
});
```

---

## 4️⃣ GDPR 合规

### 4.1 隐私控制服务器端

```javascript
// cloud-server/privacyManager.js

class PrivacyManager {
  constructor() {
    this.consentRecords = new Map(); // deviceId -> { consentGiven, timestamp, version }
    this.dataRetention = {
      connectionLogs: 30 * 24 * 60 * 60 * 1000, // 30 days
      messageLogs: 7 * 24 * 60 * 60 * 1000,  // 7 days
      analyticsData: 90 * 24 * 60 * 60 * 1000  // 90 days
    };
  }

  recordConsent(deviceId, consent) {
    this.consentRecords.set(deviceId, {
      consentGiven: consent.analytics,
      timestamp: Date.now(),
      version: '1.0'
    });
  }

  shouldCollectData(deviceId) {
    const record = this.consentRecords.get(deviceId);
    return record?.consentGiven === true;
  }

  anonymizeData(data) {
    // GDPR: 删除可识别个人信息
    return {
      ...data,
      ipAddress: '[REDACTED]',
      deviceId: this.hashDeviceId(data.deviceId)
    };
  }

  hashDeviceId(deviceId) {
    return crypto.createHash('sha256').update(deviceId).digest('hex').substring(0, 16);
  }

  getDataDeletionRequest(deviceId) {
    return {
      type: 'gdpr_delete_request',
      deviceId: this.hashDeviceId(deviceId),
      timestamp: Date.now()
    };
  }
}
```

### 4.2 Android 端同意管理

```java
// ConsentManager.java

public class ConsentManager {
    private static final String PREFS_NAME = "PrivacyPrefs";
    private static final String KEY_ANALYTICS_CONSENT = "analytics_consent";
    private static final String KEY_CRASH_REPORTING_CONSENT = "crash_reporting_consent";
    
    private SharedPreferences prefs;
    
    public ConsentManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }
    
    public boolean hasAnalyticsConsent() {
        return prefs.getBoolean(KEY_ANALYTICS_CONSENT, false);
    }
    
    public void setAnalyticsConsent(boolean consent) {
        prefs.edit().putBoolean(KEY_ANALYTICS_CONSENT, consent).apply();
    }
    
    public void deleteAllData() {
        // GDPR: 删除所有本地数据
        prefs.edit().clear().apply();
        deleteFiles(getFilesDir());
        deleteDatabase("homeedge.db");
        AppLogger.i(TAG, "All local data deleted for GDPR compliance");
    }
    
    public void exportData() {
        // GDPR: 导出用户数据
        File exportFile = new File(getFilesDir(), "gdpr_export.json");
        // 实现数据导出逻辑
    }
}
```

---

## 5️⃣ 设备监控 Dashboard

### 5.1 Web Dashboard

```html
<!-- web-ui/dashboard.html -->

<div class="dashboard">
  <h2>设备监控 Dashboard</h2>
  
  <div class="stats-grid">
    <div class="stat-card">
      <h3>在线设备</h3>
      <div class="stat-value" id="onlineDevices">0</div>
    </div>
    
    <div class="stat-card">
      <h3>总消息数</h3>
      <div class="stat-value" id="totalMessages">0</div>
    </div>
    
    <div class="stat-card">
      <h3>总流量</h3>
      <div class="stat-value" id="totalData">0 MB</div>
    </div>
    
    <div class="stat-card">
      <h3>平均延迟</h3>
      <div class="stat-value" id="avgLatency">0 ms</div>
    </div>
  </div>
  
  <div class="device-list">
    <h3>设备列表</h3>
    <table>
      <thead>
        <tr>
          <th>设备ID</th>
          <th>状态</th>
          <th>最后活跃</th>
          <th>消息数</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody id="deviceTableBody">
      </tbody>
    </table>
  </div>
</div>

<script>
function updateDashboard() {
  fetch('/api/stats')
    .then(r => r.json())
    .then(data => {
      document.getElementById('onlineDevices').textContent = data.summary.activeDevices;
      document.getElementById('totalMessages').textContent = data.summary.totalMessages;
      document.getElementById('totalData').textContent = 
        (data.summary.totalDataTransferred / 1024 / 1024).toFixed(2) + ' MB';
    });
}

setInterval(updateDashboard, 5000);
</script>
```

---

## 6️⃣ 批量操作支持

### 6.1 服务器端批处理

```javascript
// cloud-server/batchOperations.js

class BatchOperationManager {
  constructor() {
    this.operations = new Map(); // operationId -> { type, status, progress, results }
  }

  async executeBatchOperation(type, deviceIds, params) {
    const operationId = crypto.randomUUID();
    
    this.operations.set(operationId, {
      type,
      deviceIds,
      status: 'pending',
      progress: 0,
      results: [],
      startedAt: Date.now()
    });

    // 异步执行批量操作
    setImmediate(() => this.processBatchOperation(operationId, type, deviceIds, params));
    
    return operationId;
  }

  async processBatchOperation(operationId, type, deviceIds, params) {
    const operation = this.operations.get(operationId);
    const total = deviceIds.length;
    let completed = 0;
    const results = [];

    for (const deviceId of deviceIds) {
      const ws = deviceConnections.get(deviceId);
      if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify({
          type,
          ...params
        }));
        results.push({ deviceId, success: true });
      } else {
        results.push({ deviceId, success: false, error: 'Device offline' });
      }
      completed++;
      operation.progress = (completed / total) * 100;
      
      // 广播进度更新
      broadcastOperationProgress(operationId, operation.progress);
    }

    operation.status = 'completed';
    operation.completedAt = Date.now();
  }

  getOperationStatus(operationId) {
    return this.operations.get(operationId);
  }
}
```

---

## 7️⃣ 权限管理

### 7.1 权限定义

```java
// Permission.java

public class Permission {
    public static final String CAMERA = "android.permission.CAMERA";
    public static final String RECORD_AUDIO = "android.permission.RECORD_AUDIO";
    public static final String FOREGROUND_SERVICE = "android.permission.FOREGROUND_SERVICE";
    public static final String INTERNET = "android.permission.INTERNET";
    public static the3y54r@users$4android.app3servi2e 29a9-4e9c-9e62-b5e30c0c63b4 - foreground service
- 29a9-4e9c-9e62-b5e30c0c63b4
- 21a9-4e9c-9e62-b5e30c0c63b4
- 3e9c-9e62-b5e30c0c63b4
- 6e9c-9e62-b5e30c0c63b4
- 0c63b4-4e9c-9e62-b5e30c0c63b4
- 0c63b4
- 9e62-b5e30c0c63b4

### 7.2 权限请求管理器

```java
// PermissionManager.java

public class PermissionManager {
    private Activity activity;
    private PermissionCallback callback;
    
    public interface PermissionCallback {
        void onAllPermissionsGranted();
        void onPermissionDenied(String permission);
        void onPermissionsDenied(List<String> deniedPermissions);
    }
    
    private static final String[] REQUIRED_PERMISSIONS = {
        Manifest.permission.INTERNET,
        Manifest.permission.FOREGROUND_SERVICE,
        Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE,
        Manifest.permission.POST_NOTIFICATIONS,
        Manifest.permission.SYSTEM_ALERT_WINDOW,
        Manifest.permission.RECEIVE_BOOT_COMPLETED
    };
    
    public void requestAllPermissions(Activity activity, PermissionCallback callback) {
        this.activity = activity;
        this.callback = callback;
        
        List<String> missing = new ArrayList<>();
        
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ActivityCompat.checkSelfPermission(activity, permission) 
                != PackageManager.PERMISSION_GRANTED) {
                missing.add(permission);
            }
        }
        
        if (missing.isEmpty()) {
            callback.onAllPermissionsGranted();
        } else {
            ActivityCompat.requestPermissions(
                activity, 
                missing.toArray(new String[0]),
                REQUEST_CODE_PERMISSIONS
            );
        }
    }
    
    public void onRequestPermissionsResult(int[] grantResults) {
        List<String> denied = new ArrayList<>();
        
        for (int i = 0; i < grantResults.length; i++) {
            if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                denied.add(REQUIRED_PERMISSIONS[i]);
            }
        }
        
        if (denied.isEmpty()) {
            callback.onAllPermissionsGranted();
        } else {
            callback.onPermissionsDenied(denied);
        }
    }
}
```

---

## 8️⃣ API 密钥管理

### 8.1 服务器端 API 密钥

```javascript
// cloud-server/apiKeyManager.js

const crypto = require('crypto');

class ApiKeyManager {
  constructor() {
    this.apiKeys = new Map(); // keyId -> { key, name, permissions, createdAt, expiresAt }
    this.validKeys = new Map(); // key -> keyId
  }

  generateApiKey(name, permissions) {
    const keyId = crypto.randomUUID();
    const key = crypto.randomBytes(32).toString('hex');
    
    this.apiKeys.set(keyId, {
      key,
      name,
      permissions,
      createdAt: new Date(),
      expiresAt: new Date(Date.now() + 365 * 24 * 60 * 60 * 1000) // 1 year
    });
    
    this.validKeys.set(key, keyId);
    
    AppLogger.info('ApiKeyManager', `API key generated for ${name}`);
    
    return { keyId, key };
  }

  validateApiKey(key) {
    const keyId = this.validKeys.get(key);
    if (!keyId) return null;
    
    const keyData = this.apiKeys.get(keyId);
    if (!keyData) return null;
    
    if (new Date() > keyData.expiresAt) {
      this.apiKeys.delete(keyId);
      this.validKeys.delete(key);
      return null;
    }
    
    return keyData;
  }

  revokeApiKey(keyId) {
    const keyData = this.apiKeys.get(keyId);
    if (keyData) {
      this.validKeys.delete(keyData.key);
      this.apiKeys.delete(keyId);
      AppLogger.info('ApiKeyManager', `API key revoked: ${keyId}`);
    }
  }

  middleware(req, res, next) {
    const apiKey = req.headers['x-api-key'];
    
    if (!apiKey) {
      return res.status(401).json({ 
        error: 'API key required' 
      });
    }
    
    const keyData = this.validateApiKey(apiKey);
    if (!keyData) {
      return res.status(403).json({ 
        error: 'Invalid or expired API key' 
      });
    }
    
    req.apiKeyData = keyData;
    next();
  }
}

app.use('/api/admin/*', apiKeyManager.middleware);
```

---

## 9️⃣ 实现文件清单

### 服务器端 (cloud-server)

| 文件 | 说明 |
|------|------|
| `deviceGroupManager.js` | 设备分组管理 |
| `configPush.js` | 配置推送服务 |
| `usageStats.js` | 使用统计 |
| `privacyManager.js` | GDPR 合规管理 |
| `batchOperations.js` | 批量操作 |
| `apiKeyManager.js` | API 密钥管理 |

### Android 端 (android-agent)

| 文件 | 说明 |
|------|------|
| `ConsentManager.java` | 同意管理 |
| `PermissionManager.java` | 权限请求管理 |

---

## 📊 Phase 4 企业功能

| 功能 | 状态 | 说明 |
|------|------|------|
| 设备分组管理 | ✅ 计划 | REST API + WebSocket |
| 远程配置推送 | ✅ 计划 | 实时推送配置更新 |
| 使用统计报表 | ✅ 计划 | 设备使用数据收集 |
| GDPR 合规 | ✅ 计划 | 数据删除/导出 |
| 设备监控 Dashboard | ✅ 计划 | Web 监控界面 |
| 批量操作支持 | ✅ 计划 | 批量命令执行 |
| 权限管理 | ✅ 计划 | 运行时权限请求 |
| API 密钥管理 | ✅ 计划 | API 访问控制 |

---

**文档版本**: 1.0
**创建日期**: 2024年
**负责人**: AI Assistant
**状态**: Phase 4 计划完成
