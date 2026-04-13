# Phase 1: 稳定性保障 - 实现计划

## 📋 概述

Phase 1 目标：提升系统的安全性、连接稳定性和错误处理能力，为商用版本奠定基础。

---

## 1️⃣ 安全性增强

### 1.1 WSS (WebSocket Secure) 加密连接

#### 服务器端 (cloud-server)

**技术方案**：
- 使用 `ws` 库的 TLS 支持
- 生成自签名 SSL 证书（或使用 Let's Encrypt）
- 同时支持 HTTP/HTTPS 和 WS/WSS

**实现步骤**：
1. 安装 `https` 和 `fs` 模块
2. 生成 SSL 证书
3. 修改 server.js 支持 HTTPS/WSS
4. 配置端口（HTTP: 3001, HTTPS: 3002）

**文件**: `cloud-server/server.js`
```javascript
const https = require('https');
const fs = require('fs');
const WebSocket = require('ws');

// HTTPS 配置
const serverOptions = {
  key: fs.readFileSync('./ssl/private.pem'),
  cert: fs.readFileSync('./ssl/certificate.pem')
};

const httpsServer = https.createServer(serverOptions);
const wss = new WebSocketServer({ server: httpsServer });
```

#### 客户端 (Android)

**技术方案**：
- Android 的 OkHttp 原生支持 WSS
- 只需修改 URL 协议：`ws://` → `wss://`

**实现步骤**：
1. 修改 AgentService.java 中的 SERVER_URL
2. 确保服务器 SSL 证书有效

**文件**: `android-agent/.../AgentService.java`
```java
// 修改前
private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3000";

// 修改后
private static final String SERVER_URL = "wss://YOUR_SERVER_IP:3002";
```

---

### 1.2 设备 Token 认证机制

#### 服务器端

**技术方案**：
- 设备首次连接时分配唯一 Token
- Token 存储在数据库（内存 Map）
- 后续请求必须携带有效 Token

**实现步骤**：
1. 添加 Token 生成和验证逻辑
2. 修改设备注册流程
3. 添加 Token 中间件验证

**文件**: `cloud-server/server.js`

```javascript
// Token 管理
const deviceTokens = new Map();

function generateDeviceToken(deviceId) {
  const token = crypto.randomBytes(32).toString('hex');
  deviceTokens.set(token, {
    deviceId,
    createdAt: Date.now(),
    lastUsed: Date.now()
  });
  return token;
}

function validateToken(token) {
  const tokenData = deviceTokens.get(token);
  if (!tokenData) return null;
  
  // Token 有效期 7 天
  if (Date.now() - tokenData.createdAt > 7 * 24 * 60 * 60 * 1000) {
    deviceTokens.delete(token);
    return null;
  }
  
  tokenData.lastUsed = Date.now();
  return tokenData;
}

// 消息处理
function handleDeviceRegister(ws, message) {
  const token = message.token;
  if (token && validateToken(token)) {
    // Token 有效，允许连接
  } else {
    // 生成新 Token
    const newToken = generateDeviceToken(deviceId);
    ws.send(JSON.stringify({ type: 'token', token: newToken }));
  }
}
```

#### 客户端 (Android)

**实现步骤**：
1. 保存收到的 Token 到 SharedPreferences
2. 每次连接携带 Token
3. Token 过期时重新注册

**文件**: `android-agent/.../AgentService.java`

```java
private static final String PREFS_NAME = "HomeEdgePrefs";
private static final String KEY_DEVICE_TOKEN = "device_token";

private String getStoredToken() {
    SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    return prefs.getString(KEY_DEVICE_TOKEN, null);
}

private void saveToken(String token) {
    SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    prefs.edit().putString(KEY_DEVICE_TOKEN, token).apply();
}

// 连接时携带 Token
wsClient = new WebSocketClient(SERVER_URL, token, callback);
```

---

### 1.3 数据 Payload 加密

#### 服务器端

**技术方案**：
- 使用 AES-256-GCM 对称加密
- 加密所有传输的 JSON 数据
- 使用设备 Token 作为加密密钥的一部分

**实现步骤**：
1. 实现加密/解密工具函数
2. 在消息发送前加密
3. 在消息接收后解密

**文件**: `cloud-server/server.js`

```javascript
const crypto = require('crypto');

const ALGORITHM = 'aes-256-gcm';
const IV_LENGTH = 16;
const AUTH_TAG_LENGTH = 16;

function encryptPayload(data, key) {
  const iv = crypto.randomBytes(IV_LENGTH);
  const cipher = crypto.createCipheriv(ALGORITHM, Buffer.from(key, 'hex'), iv);
  
  let encrypted = cipher.update(JSON.stringify(data), 'utf8', 'hex');
  encrypted += cipher.final('hex');
  
  const authTag = cipher.getAuthTag();
  
  return {
    iv: iv.toString('hex'),
    data: encrypted,
    tag: authTag.toString('hex')
  };
}

function decryptPayload(payload, key) {
  const decipher = crypto.createDecipheriv(
    ALGORITHM, 
    Buffer.from(key, 'hex'), 
    Buffer.from(payload.iv, 'hex')
  );
  
  decipher.setAuthTag(Buffer.from(payload.tag, 'hex'));
  
  let decrypted = decipher.update(payload.data, 'hex', 'utf8');
  decrypted += decipher.final('utf8');
  
  return JSON.parse(decrypted);
}

// 使用
ws.on('message', (data) => {
  const payload = decryptPayload(JSON.parse(data), deviceKey);
  handleMessage(ws, payload);
});

function sendEncrypted(ws, data, key) {
  const encrypted = encryptPayload(data, key);
  ws.send(JSON.stringify({ type: 'encrypted', ...encrypted }));
}
```

#### 客户端 (Android)

**实现步骤**：
1. 添加 AES 加密依赖（或使用 Android Keystore）
2. 实现加密/解密方法
3. 应用到所有消息传输

**文件**: `android-agent/.../CryptoUtils.java`

```java
public class CryptoUtils {
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 16;
    private static final int TAG_LENGTH = 16;

    public static String encrypt(String data, String key) throws Exception {
        byte[] iv = new byte[IV_LENGTH];
        SecureRandom random = new SecureRandom();
        random.nextBytes(iv);

        SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(), "AES");
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        GCMParameterSpec parameterSpec = new GCMParameterSpec(TAG_LENGTH * 8, iv);
        
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, parameterSpec);
        byte[] encrypted = cipher.doFinal(data.getBytes());
        
        // 返回 IV + encrypted + tag
        byte[] combined = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
        
        return Base64.encodeToString(combined, Base64.DEFAULT);
    }

    public static String decrypt(String encryptedData, String key) throws Exception {
        byte[] combined = Base64.decode(encryptedData, Base64.DEFAULT);
        
        byte[] iv = new byte[IV_LENGTH];
        byte[] cipherText = new byte[combined.length - IV_LENGTH - TAG_LENGTH];
        byte[] tag = new byte[TAG_LENGTH];
        
        System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
        System.arraycopy(combined, IV_LENGTH, cipherText, 0, cipherText.length);
        System.arraycopy(combined, IV_LENGTH + cipherText.length, tag, 0, TAG_LENGTH);
        
        SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(), "AES");
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        GCMParameterSpec parameterSpec = new GCMParameterSpec(TAG_LENGTH * 8, iv);
        
        cipher.init(Cipher.DECRYPT_MODE, secretKey, parameterSpec);
        byte[] decrypted = cipher.doFinal(cipherText);
        
        return new String(decrypted);
    }
}
```

---

## 2️⃣ 连接稳定性

### 2.1 心跳检测和断线告警

#### 服务器端

**技术方案**：
- 定期发送 ping 消息
- 检测客户端响应时间
- 超过阈值标记为离线

**实现步骤**：
1. 增强现有心跳机制
2. 添加连接超时检测
3. 发送断线事件通知

**文件**: `cloud-server/server.js`

```javascript
const PING_INTERVAL = 30000;  // 30秒
const PING_TIMEOUT = 10000;   // 10秒无响应则断开

// 增强心跳检测
wss.on('connection', (ws) => {
  let lastPingTime = Date.now();
  let pingTimeout = null;

  // 定期发送 ping
  const pingInterval = setInterval(() => {
    if (ws.readyState === WebSocket.OPEN) {
      ws.ping();
      lastPingTime = Date.now();
      
      // 设置超时检测
      pingTimeout = setTimeout(() => {
        console.log('Ping timeout, closing connection');
        ws.terminate();
      }, PING_TIMEOUT);
    }
  }, PING_INTERVAL);

  ws.on('pong', () => {
    if (pingTimeout) clearTimeout(pingTimeout);
    console.log('Pong received, connection alive');
  });

  ws.on('close', () => {
    clearInterval(pingInterval);
    if (pingTimeout) clearTimeout(pingTimeout);
    broadcastDisconnect(clientId);
  });
});
```

#### 客户端 (Android)

**实现步骤**：
1. 响应服务器 ping
2. 检测连接状态变化
3. 发送告警通知

**文件**: `android-agent/.../ConnectionMonitor.java`

```java
public class ConnectionMonitor {
    private static final String TAG = "ConnectionMonitor";
    private long lastPingTime = 0;
    private static final long PING_TIMEOUT = 10000; // 10秒

    public void onPingReceived() {
        lastPingTime = System.currentTimeMillis();
        Log.d(TAG, "Ping received from server");
    }

    public void startMonitoring() {
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable checkRunnable = new Runnable() {
            @Override
            public void run() {
                if (lastPingTime > 0) {
                    long elapsed = System.currentTimeMillis() - lastPingTime;
                    if (elapsed > PING_TIMEOUT) {
                        Log.w(TAG, "Connection timeout detected!");
                        onConnectionTimeout();
                    }
                }
                handler.postDelayed(this, 5000);
            }
        };
        handler.post(checkRunnable);
    }

    private void onConnectionTimeout() {
        // 发送告警通知
        sendAlertNotification("连接超时", "与服务器的连接已断开，正在尝试重新连接...");
    }
}
```

---

### 2.2 智能重连策略（指数退避）

#### 客户端 (Android)

**技术方案**：
- 首次重连：1秒
- 指数增长：1s → 2s → 4s → 8s → 16s → 32s
- 最大间隔：64秒
- 达到最大后稳定重连

**文件**: `android-agent/.../ReconnectionManager.java`

```java
public class ReconnectionManager {
    private static final String TAG = "ReconnectionManager";
    
    private static final long INITIAL_DELAY = 1000;        // 1秒
    private static final long MAX_DELAY = 64000;           // 64秒
    private static final long MULTIPLIER = 2;
    private static final double JITTER = 0.2;             // 20% 随机抖动
    
    private long currentDelay = INITIAL_DELAY;
    private int retryCount = 0;
    private boolean isReconnecting = false;
    private Runnable reconnectTask;

    public void scheduleReconnect(Runnable task) {
        this.reconnectTask = task;
        isReconnecting = true;
        retryCount++;
        
        long delay = calculateDelay();
        Log.i(TAG, String.format("Scheduling reconnect attempt #%d in %d ms", 
                                  retryCount, delay));
        
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (reconnectTask != null && isReconnecting) {
                reconnectTask.run();
            }
        }, delay);
    }

    private long calculateDelay() {
        long delay = (long) (currentDelay * (1 + Math.random() * JITTER));
        
        // 重置计数器前，恢复初始延迟
        if (retryCount > 12) { // 约1小时后重置
            reset();
        } else {
            currentDelay = Math.min(currentDelay * MULTIPLIER, MAX_DELAY);
        }
        
        return delay;
    }

    public void reset() {
        currentDelay = INITIAL_DELAY;
        retryCount = 0;
        isReconnecting = false;
        Log.i(TAG, "Reconnection manager reset");
    }

    public int getRetryCount() {
        return retryCount;
    }
}
```

---

### 2.3 网络切换处理（WiFi/4G）

#### 客户端 (Android)

**技术方案**：
- 监听网络变化广播
- 检测 WiFi ↔ 移动数据切换
- 自动重连

**文件**: `android-agent/.../NetworkChangeReceiver.java`

```java
public class NetworkChangeReceiver extends BroadcastReceiver {
    private static final String TAG = "NetworkChangeReceiver";
    
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent.getAction().equals(ConnectivityManager.CONNECTIVITY_ACTION)) {
            ConnectivityManager cm = (ConnectivityManager) 
                context.getSystemService(Context.CONNECTIVITY_SERVICE);
            
            NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
            
            if (activeNetwork != null && activeNetwork.isConnected()) {
                String type = activeNetwork.getTypeName();
                String subType = activeNetwork.getSubtypeName();
                
                Log.i(TAG, String.format("Network changed: %s/%s", type, subType));
                
                // 触发重连
                AgentService agentService = AgentService.getInstance();
                if (agentService != null) {
                    agentService.onNetworkChanged(activeNetwork);
                }
            }
        }
    }
}
```

**在 AndroidManifest.xml 中注册**：
```xml
<receiver android:name=".NetworkChangeReceiver">
    <intent-filter>
        <action android:name="android.net.conn.CONNECTIVITY_CHANGE" />
    </intent-filter>
</receiver>
```

---

## 3️⃣ 错误处理

### 3.1 全局异常捕获

#### 服务器端

**文件**: `cloud-server/server.js`

```javascript
// 未捕获异常处理
process.on('uncaughtException', (error) => {
  console.error('Uncaught Exception:', error);
  console.error(error.stack);
  
  // 发送告警
  sendAlert('Server Exception', error.message);
  
  // 优雅关闭
  server.close(() => {
    console.log('Server closed due to uncaught exception');
    process.exit(1);
  });
});

// 未处理的 Promise 拒绝
process.on('unhandledRejection', (reason, promise) => {
  console.error('Unhandled Rejection at:', promise);
  console.error('Reason:', reason);
  
  sendAlert('Unhandled Promise Rejection', reason);
});

// WebSocket 错误处理
ws.on('error', (error) => {
  console.error('WebSocket Error:', error);
  logError('WebSocket', error);
});

function logError(context, error) {
  const logEntry = {
    timestamp: new Date().toISOString(),
    context,
    message: error.message,
    stack: error.stack
  };
  
  console.error(JSON.stringify(logEntry, null, 2));
  
  // 写入错误日志文件
  fs.appendFileSync('error.log', JSON.stringify(logEntry) + '\n');
}
```

#### 客户端 (Android)

**文件**: `android-agent/.../AgentService.java`

```java
public class AgentService extends Service {
    
    private Thread.UncaughtExceptionHandler defaultHandler;
    private UncaughtExceptionHandler customHandler;

    @Override
    public void onCreate() {
        super.onCreate();
        
        // 保存默认处理器
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        
        // 设置自定义处理器
        customHandler = new UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable ex) {
                handleUncaughtException(thread, ex);
            }
        };
        
        Thread.setDefaultUncaughtExceptionHandler(customHandler);
    }

    private void handleUncaughtException(Thread thread, Throwable ex) {
        // 记录错误
        Log.e(TAG, "Uncaught exception on thread " + thread.getName(), ex);
        
        // 保存到日志文件
        saveErrorLog(thread.getName(), ex);
        
        // 发送错误报告
        sendErrorReport(thread.getName(), ex);
        
        // 调用默认处理器
        if (defaultHandler != null) {
            defaultHandler.uncaughtException(thread, ex);
        }
    }

    private void saveErrorLog(String threadName, Throwable ex) {
        try {
            String log = String.format(
                "[%s] Thread: %s\nException: %s\nStackTrace: %s\n",
                new Date().toString(),
                threadName,
                ex.getMessage(),
                Log.getStackTraceString(ex)
            );
            
            File logFile = new File(getFilesDir(), "crash_log.txt");
            FileOutputStream fos = new FileOutputStream(logFile, true);
            fos.write(log.getBytes());
            fos.close();
        } catch (IOException e) {
            Log.e(TAG, "Failed to save error log", e);
        }
    }
}
```

---

### 3.2 详细的日志系统

#### 服务器端

**文件**: `cloud-server/logger.js`

```javascript
const fs = require('fs');
const path = require('path');

class Logger {
  constructor(module) {
    this.module = module;
    this.logFile = path.join(__dirname, '../logs/app.log');
    this.errorFile = path.join(__dirname, '../logs/error.log');
    
    // 确保日志目录存在
    const logsDir = path.dirname(this.logFile);
    if (!fs.existsSync(logsDir)) {
      fs.mkdirSync(logsDir, { recursive: true });
    }
  }

  formatMessage(level, message, meta = {}) {
    return JSON.stringify({
      timestamp: new Date().toISOString(),
      level,
      module: this.module,
      message,
      ...meta
    });
  }

  info(message, meta = {}) {
    const log = this.formatMessage('INFO', message, meta);
    console.log(`[INFO] [${this.module}] ${message}`);
    this.writeToFile(this.logFile, log);
  }

  warn(message, meta = {}) {
    const log = this.formatMessage('WARN', message, meta);
    console.warn(`[WARN] [${this.module}] ${message}`);
    this.writeToFile(this.logFile, log);
  }

  error(message, meta = {}) {
    const log = this.formatMessage('ERROR', message, meta);
    console.error(`[ERROR] [${this.module}] ${message}`);
    this.writeToFile(this.errorFile, log);
  }

  debug(message, meta = {}) {
    if (process.env.DEBUG) {
      const log = this.formatMessage('DEBUG', message, meta);
      console.log(`[DEBUG] [${this.module}] ${message}`);
    }
  }

  writeToFile(file, message) {
    fs.appendFileSync(file, message + '\n');
  }
}

module.exports = Logger;
```

**使用示例**：
```javascript
const Logger = require('./logger');
const logger = new Logger('WebSocketServer');

logger.info('Server started', { port: 3001 });
logger.info('Device connected', { deviceId: 'xxx' });
logger.error('Connection failed', { error: 'Timeout' });
```

#### 客户端 (Android)

**文件**: `android-agent/.../AppLogger.java`

```java
public class AppLogger {
    private static final String TAG = "HomeEdge";
    private static final String LOG_FILE = "app.log";
    private static boolean isDebug = true;

    public static void init(Context context) {
        isDebug = BuildConfig.DEBUG;
    }

    public static void d(String message) {
        if (isDebug) {
            Log.d(TAG, message);
            writeToFile("DEBUG", message);
        }
    }

    public static void i(String message) {
        Log.i(TAG, message);
        writeToFile("INFO", message);
    }

    public static void w(String message) {
        Log.w(TAG, message);
        writeToFile("WARN", message);
    }

    public static void e(String message, Throwable throwable) {
        Log.e(TAG, message, throwable);
        writeToFile("ERROR", message + "\n" + Log.getStackTraceString(throwable));
    }

    private static void writeToFile(String level, String message) {
        try {
            String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                    .format(new Date());
            String log = String.format("[%s] [%s] [%s] %s\n", 
                    timestamp, level, TAG, message);
            
            File logFile = new File(App.getContext().getFilesDir(), LOG_FILE);
            FileOutputStream fos = new FileOutputStream(logFile, true);
            fos.write(log.getBytes());
            fos.close();
        } catch (IOException e) {
            Log.e(TAG, "Failed to write log", e);
        }
    }

    public static void uploadLogs() {
        // 上传到服务器
        Thread uploadThread = new Thread(() -> {
            try {
                File logFile = new File(App.getContext().getFilesDir(), LOG_FILE);
                if (logFile.exists()) {
                    // 发送到服务器
                    // ...
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to upload logs", e);
            }
        });
        uploadThread.start();
    }
}
```

---

### 3.3 用户友好的错误提示

#### 客户端 (Android)

**文件**: `android-agent/.../ErrorHandler.java`

```java
public class ErrorHandler {
    
    public static void showError(Context context, String title, String message) {
        new AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("确定", null)
            .show();
    }

    public static void showConnectionError(Context context, int errorType) {
        String title;
        String message;

        switch (errorType) {
            case ERROR_NETWORK_UNAVAILABLE:
                title = "网络不可用";
                message = "请检查您的网络连接，确保设备已连接到 WiFi 或移动数据网络。";
                break;
                
            case ERROR_SERVER_UNREACHABLE:
                title = "无法连接服务器";
                message = "服务器暂时不可用，请稍后重试。如果问题持续存在，请联系技术支持。";
                break;
                
            case ERROR_TIMEOUT:
                title = "连接超时";
                message = "连接服务器超时，请检查网络状况后重试。";
                break;
                
            case ERROR_AUTH_FAILED:
                title = "认证失败";
                message = "设备认证失败，请重新启动应用或联系管理员。";
                break;
                
            case ERROR_PERMISSION_DENIED:
                title = "权限不足";
                message = "缺少必要的权限，请在设置中授予应用所需的权限。";
                break;
                
            default:
                title = "连接错误";
                message = "发生未知错误，请重启应用尝试解决。";
        }

        showError(context, title, message);
    }

    public static void showReconnectingDialog(Context context) {
        new AlertDialog.Builder(context)
            .setTitle("正在重新连接...")
            .setMessage("与服务器的连接已断开，正在尝试重新连接。请稍候...")
            .setCancelable(false)
            .setNegativeButton("取消", (dialog, which) -> {
                // 停止重连
            })
            .show();
    }
}
```

---

## 4️⃣ 实现检查清单

### 安全性增强 ✅

- [ ] WSS 加密连接
  - [ ] 服务器端 HTTPS/WSS 配置
  - [ ] SSL 证书生成
  - [ ] Android WSS URL 修改
- [ ] 设备 Token 认证
  - [ ] Token 生成和存储
  - [ ] Token 验证中间件
  - [ ] Token 续期机制
- [ ] 数据 Payload 加密
  - [ ] AES-256-GCM 实现
  - [ ] 加密工具函数
  - [ ] 端到端加密流程

### 连接稳定性 ✅

- [ ] 心跳检测
  - [ ] 服务器 ping 机制
  - [ ] 客户端 pong 响应
  - [ ] 超时检测
- [ ] 断线告警
  - [ ] 连接状态监控
  - [ ] 通知推送
- [ ] 智能重连
  - [ ] 指数退避算法
  - [ ] 重连计数器
  - [ ] 最大间隔限制
- [ ] 网络切换
  - [ ] NetworkChangeReceiver
  - [ ] WiFi/4G 切换检测
  - [ ] 自动重连触发

### 错误处理 ✅

- [ ] 全局异常捕获
  - [ ] 服务器 uncaughtException
  - [ ] Android UncaughtExceptionHandler
  - [ ] 错误日志保存
- [ ] 详细日志系统
  - [ ] 服务器 Logger 类
  - [ ] Android AppLogger 类
  - [ ] 日志文件轮转
- [ ] 用户友好的错误提示
  - [ ] ErrorHandler 类
  - [ ] 本地化错误消息
  - [ ] 错误报告上传

---

## 5️⃣ 测试计划

### 单元测试

1. **加密测试**
   - AES 加密/解密一致性
   - Token 生成唯一性
   - Token 验证逻辑

2. **重连策略测试**
   - 指数退避计算
   - 抖动因子
   - 最大间隔限制

3. **日志系统测试**
   - 日志写入
   - 日志轮转
   - 日志读取

### 集成测试

1. **WSS 连接测试**
   - HTTPS 服务器启动
   - WSS 客户端连接
   - 证书验证

2. **Token 认证测试**
   - 首次连接获取 Token
   - Token 续期
   - Token 过期处理

3. **重连机制测试**
   - 模拟断线
   - 验证重连次数
   - 验证重连延迟

4. **网络切换测试**
   - WiFi → 4G
   - 4G → WiFi
   - 验证自动重连

### 压力测试

1. **并发连接**
   - 100+ 设备同时连接
   - 验证系统稳定性

2. **长时间运行**
   - 24小时持续运行
   - 验证无内存泄漏

---

## 6️⃣ 时间估算

| 任务 | 预计时间 | 依赖 |
|------|---------|------|
| WSS 加密连接 | 4小时 | 无 |
| Token 认证 | 6小时 | WSS |
| Payload 加密 | 8小时 | Token |
| 心跳和告警 | 4小时 | 无 |
| 智能重连 | 6小时 | 心跳 |
| 网络切换 | 4小时 | 重连 |
| 全局异常捕获 | 3小时 | 无 |
| 日志系统 | 5小时 | 无 |
| 错误提示 | 3小时 | 无 |
| 测试 | 8小时 | 所有功能 |
| **总计** | **51小时** | |

---

## 7️⃣ 风险评估

| 风险 | 影响 | 概率 | 缓解措施 |
|------|------|------|---------|
| SSL 证书问题 | 高 | 中 | 使用自签名证书 + 客户端信任配置 |
| 加密性能影响 | 中 | 低 | 使用硬件加速（AES-NI） |
| Token 存储安全 | 高 | 低 | 使用 Android Keystore |
| 重连风暴 | 高 | 中 | 限制并发重连数量 |
| 日志文件过大 | 低 | 中 | 实施日志轮转策略 |

---

## 8️⃣ 部署指南

### 服务器部署

```bash
# 1. 生成 SSL 证书
mkdir -p ssl
openssl req -x509 -newkey rsa:2048 -keyout ssl/private.pem -out ssl/certificate.pem -days 365 -nodes

# 2. 安装依赖
npm install ws https crypto

# 3. 启动服务器
node server.js
```

### Android 客户端配置

1. 安装生成的 APK
2. 配置服务器地址（支持 WSS）
3. 首次启动会获取 Token
4. Token 自动存储和续期

---

**文档版本**: 1.0
**创建日期**: 2024年
**最后更新**: 2024年
**负责人**: AI Assistant
