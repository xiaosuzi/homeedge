# HomeEdge STUN/TURN 集成到现有系统 - 移植指南 v2.0

> 版本: v2.0
> 日期: 2026-04-13
> 更新: 支持IDC机房云手机 + 家庭云手机双场景

---

## 1. 系统架构分析

### 1.1 你的业务场景

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           双场景远程控制架构                              │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                          │
│  ┌─────────────────────────────────────────────────────────────────────┐ │
│  │                    场景1: IDC机房云手机                              │ │
│  │  ───────────────────────────────────────────────────────────────    │ │
│  │                                                                     │ │
│  │   用户手机 ────────────────────► 云手机集群                          │ │
│  │   (用户)     公网IP直连           │                                │ │
│  │            (现有方式)             │ IDC机房                        │ │
│  │                                  │ 有公网IP ✓                      │ │
│  │                                  │ 可直接访问 ✓                    │ │
│  │                                  └────────────────────────────────┘ │ │
│  └─────────────────────────────────────────────────────────────────────┘ │
│                                                                          │
│  ┌─────────────────────────────────────────────────────────────────────┐ │
│  │                    场景2: 家庭云手机                                  │ │
│  │  ───────────────────────────────────────────────────────────────    │ │
│  │                                                                     │ │
│  │   用户手机 ────── X ────────────► 家庭云手机                         │ │
│  │   (用户)     NAT限制无法直连     │                                 │ │
│  │                                  │ 家庭宽带                        │ │
│  │                                  │ 无公网IP ❌                     │ │
│  │                                  │ NAT后 ❌                        │ │
│  │                                  └────────────────────────────────┘ │ │
│  │                                        │                              │ │
│  │                                        │ 需要STUN/TURN ✓             │ │
│  │                                        ▼                              │ │
│  │                               ┌─────────────┐                         │ │
│  │                               │  TURN服务器 │                         │ │
│  │                               │  (IDC机房)  │                         │ │
│  │                               └─────────────┘                         │ │
│  └─────────────────────────────────────────────────────────────────────┘ │
│                                                                          │
└─────────────────────────────────────────────────────────────────────────┘
```

### 1.2 核心需求

| 场景 | 云手机位置 | 公网IP | 连接方式 | 复杂度 |
|------|------------|--------|----------|--------|
| **IDC机房云手机** | IDC机房 | ✅ 有 | 直连/现有协议 | ⭐ 简单 |
| **家庭云手机** | 用户家里 | ❌ 无 | STUN P2P / TURN中继 | ⭐⭐⭐ 复杂 |

### 1.3 架构设计目标

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           统一接入架构                                   │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                          │
│   用户手机                                                                    │
│   ┌─────────────────────────────────────────────────────────────────┐   │
│   │                                                                  │   │
│   │   ┌────────────┐  ┌────────────┐  ┌────────────┐               │   │
│   │   │ IDC云手机A │  │ IDC云手机B │  │ 家庭云手机C │               │   │
│   │   │ (公网IP)   │  │ (公网IP)   │  │ (NAT后)    │               │   │
│   │   └─────┬──────┘  └─────┬──────┘  └─────┬──────┘               │   │
│   │         │                │               │                      │   │
│   │         │  直接连接       │  直接连接      │                      │   │
│   │         │  (现有方式)     │  (现有方式)    │                      │   │
│   │         │                 │               │                      │   │
│   │         └────────────────┼───────────────┘                      │   │
│   │                           │                                      │   │
│   │                           │ 需要STUN/TURN                        │   │
│   │                           ▼                                      │   │
│   │                    ┌─────────────┐                               │   │
│   │                    │  TURN服务器 │                               │   │
│   │                    │  (IDC机房)  │                               │   │
│   │                    └─────────────┘                               │   │
│   │                                                                  │   │
│   └─────────────────────────────────────────────────────────────────┘   │
│                                                                          │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 2. 云手机类型检测

### 2.1 自动识别云手机类型

```java
// CloudPhoneType.java - 云手机类型

public enum CloudPhoneType {
    /**
     * IDC机房云手机 - 有公网IP，可以直接连接
     */
    IDC_CLOUD_PHONE("IDC机房云手机", true),   // hasPublicIP = true

    /**
     * 家庭云手机 - 无公网IP，需要STUN/TURN
     */
    HOME_CLOUD_PHONE("家庭云手机", false);    // hasPublicIP = false

    private final String description;
    private final boolean hasPublicIP;

    CloudPhoneType(String description, boolean hasPublicIP) {
        this.description = description;
        this.hasPublicIP = hasPublicIP;
    }
}
```

### 2.2 类型检测逻辑

```java
// CloudPhoneDetector.java

public class CloudPhoneDetector {

    public CloudPhoneType detectType() {
        // 方法1: 通过配置检测
        if (config.hasPublicIP != null) {
            return config.hasPublicIP ?
                CloudPhoneType.IDC_CLOUD_PHONE :
                CloudPhoneType.HOME_CLOUD_PHONE;
        }

        // 方法2: 自动检测公网IP
        String publicIP = detectPublicIP();
        if (publicIP != null) {
            return CloudPhoneType.IDC_CLOUD_PHONE;
        }

        // 方法3: 尝试STUN检测
        if (tryStunDetection()) {
            return CloudPhoneType.IDC_CLOUD_PHONE;
        }

        // 默认家庭云手机
        return CloudPhoneType.HOME_CLOUD_PHONE;
    }

    private String detectPublicIP() {
        try {
            // 通过STUN服务器检测
            DatagramSocket socket = new DatagramSocket();
            socket.setSoTimeout(3000);

            InetAddress stunServer = InetAddress.getByName("stun.google.com");
            // 发送STUNBindingRequest
            // ...

            socket.close();
            return publicIP; // 如果返回了公网IP，说明有公网IP
        } catch (Exception e) {
            return null;
        }
    }
}
```

### 2.3 连接策略选择

```java
// ConnectionStrategy.java

public class ConnectionStrategy {

    public enum Strategy {
        /**
         * 直连策略 - 适用于IDC机房云手机
         * 使用现有协议，直接通过公网IP连接
         */
        DIRECT("直连"),

        /**
         * STUN穿透 - 适用于家庭云手机 (理想情况)
         * 尝试P2P连接，失败后回退到TURN
         */
        STUN_P2P("STUN穿透"),

        /**
         * TURN中继 - 适用于家庭云手机 (最后手段)
         * 所有流量通过TURN服务器中转
         */
        TURN_RELAY("TURN中继")
    }

    public Strategy selectStrategy(CloudPhoneType type, NetworkStatus network) {
        switch (type) {
            case IDC_CLOUD_PHONE:
                // IDC机房云手机：优先直连
                return Strategy.DIRECT;

            case HOME_CLOUD_PHONE:
                // 家庭云手机：先尝试STUN，失败后TURN
                if (network.isP2PPossible()) {
                    return Strategy.STUN_P2P;
                } else {
                    return Strategy.TURN_RELAY;
                }

            default:
                return Strategy.TURN_RELAY;
        }
    }
}
```

---

## 3. 详细连接流程

### 3.1 统一连接流程图

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           统一连接流程                                    │
└─────────────────────────────────────────────────────────────────────────┘

用户手机                                    云手机
   │                                          │
   │  1. 获取云手机列表                        │
   │ ─────────────────────────────────────────►
   │                                           │
   │  2. 返回列表 (含云手机类型)               │
   │ ◄─────────────────────────────────────────
   │        [
   │          { id: "A", type: "IDC", ip: "1.2.3.4" },
   │          { id: "B", type: "HOME", needTurn: true }
   │        ]
   │                                           │
   │  3. 选择云手机发起连接                      │
   │ ─────────────────────────────────────────►
   │                                           │
   │  ┌─────────────────────────────────────┐  │
   │  │         云手机类型判断               │  │
   │  └─────────────────────────────────────┘  │
   │                                           │
   ├─────────────────────────────────────────────┤
   │                                           │
   │  CASE A: IDC机房云手机                     │
   │  ────────────────────────────             │
   │                                           │
   │  4a. 直接连接公网IP                       │
   │  ◄══════════════════════════════════════►│
   │           (现有协议)                        │
   │                                           │
   ├─────────────────────────────────────────────┤
   │                                           │
   │  CASE B: 家庭云手机                        │
   │  ────────────────────────────             │
   │                                           │
   │  4b1. 尝试STUN P2P                        │
   │  ◄────────────── X                        │
   │        (NAT限制)                           │
   │                                           │
   │  4b2. 请求TURN凭证                        │
   │  ─────────────────────────────────────────►
   │        │
   │        │    ┌────────────────┐            │
   │        │    │ TURN服务器     │            │
   │        │    │ 分配凭证       │            │
   │        │    └────────────────┘            │
   │        ▼                                  │
   │  4b3. 建立TURN连接                        │
   │  ◄══════════════════════════════════════►
   │           (中继传输)                        │
   │                                           │
   └─────────────────────────────────────────────┘
```

### 3.2 IDC机房云手机流程 (简化)

```
┌─────────────────────────────────────────────────────────────────────────┐
│                    IDC机房云手机连接流程 (现有协议)                        │
└─────────────────────────────────────────────────────────────────────────┘

用户手机                                    IDC云手机                        现有Server
   │                                          │                               │
   │  1. 连接请求 (deviceId)                  │                               │
   │ ───────────────────────────────────────►│                               │
   │                                          │                               │
   │  2. 验证设备                            │                               │
   │ ───────────────────────────────────────►│                               │
   │                                          │                               │
   │  3. 建立现有协议连接                     │                               │
   │ ◄══════════════════════════════════════►│                               │
   │           (保持现有方式不变)              │                               │
   │                                          │                               │
   │  4. 开始传输屏幕/控制数据                  │                               │
   │ ◄══════════════════════════════════════►│                               │
   │                                          │                               │
   ▼                                          ▼                               ▼
```

### 3.3 家庭云手机流程 (新增STUN/TURN)

```
┌─────────────────────────────────────────────────────────────────────────┐
│                    家庭云手机连接流程 (STUN/TURN)                        │
└─────────────────────────────────────────────────────────────────────────┘

用户手机            TURN服务器              家庭云手机                        Server
   │                  │                        │                               │
   │  1. 连接请求     │                        │                               │
   │ ───────────────►│                        │                               │
   │                  │                        │                               │
   │  2. 需要TURN     │                        │                               │
   │ ────────────────────────────────────────►│                               │
   │                  │                        │                               │
   │                  │  3. 请求TURN凭证      │                               │
   │                  │◄──────────────────────│                               │
   │                  │                        │                               │
   │                  │  4. 返回凭证           │                               │
   │                  │───────────────────────►│                               │
   │                  │                        │                               │
   │  5. STUN绑定请求 │                        │                               │
   │ ─────────────────────────────────────────│                               │
   │                  │                        │                               │
   │  6. STUN响应    │                        │                               │
   │ ◄────────────────────────────────────────│                               │
   │     (获取公网IP映射)                      │                               │
   │                  │                        │                               │
   │  7. 尝试P2P连接 │                        │                               │
   │ ─────────────────────────────────────────│                               │
   │                  │                        │                               │
   │  8. P2P失败     │                        │                               │
   │ ◄────────────────────────────────────────│                               │
   │     (NAT限制)                            │                               │
   │                  │                        │                               │
   │  9. 通过TURN中继 │                        │                               │
   │ ◄══════════════════════════════════════►│                               │
   │                  │◄══════════════════════╪═══════════════════════►│
   │                  │     (所有数据通过TURN中继)                          │
   │                  │                        │                               │
   │  10. 连接建立成功                         │                               │
   │ ◄═══════════════════════════════════════════════════════════════════►│
   │           (用户无感知是P2P还是TURN)                                 │
   │                  │                        │                               │
   ▼                  ▼                        ▼                               ▼
```

---

## 4. 服务器端改造

### 4.1 云手机注册接口

```java
// 云手机注册时声明类型

public class CloudPhoneRegistration {

    // 注册请求
    public class RegisterRequest {
        public String deviceId;        // 设备ID
        public String deviceName;      // 设备名称

        // 新增: 云手机类型
        public CloudPhoneType type;

        // IDC云手机专用
        public String publicIP;        // 公网IP
        public int publicPort;         // 公网端口

        // 家庭云手机专用
        public Boolean needsTurn;      // 是否需要TURN

        // STUN/TURN配置
        public TurnConfig turnConfig;
    }

    public class TurnConfig {
        public String turnServerURL;   // TURN服务器地址
        public String username;         // TURN用户名
        public String credential;       // TURN密码
        public long expiresAt;          // 凭证过期时间
    }
}
```

### 4.2 信令服务器路由

```javascript
// server.js - 混合路由

const ROUTES = {
    // 现有协议路由 (IDC云手机)
    'device:connect': handleDeviceConnect,

    // STUN/TURN相关路由 (家庭云手机)
    'turn:request': handleTurnRequest,
    'turn:release': handleTurnRelease,
    'ice:candidate': handleIceCandidate,

    // 通用路由
    'device:list': handleDeviceList,
    'device:status': handleDeviceStatus
};

// 云手机列表接口
async function handleDeviceList(ws, data) {
    const { userId } = data;

    // 从数据库获取用户绑定的云手机
    const devices = await db.getDevicesByUser(userId);

    // 返回列表，包含类型信息
    const response = devices.map(device => ({
        id: device.id,
        name: device.name,
        type: device.type,                    // "IDC" 或 "HOME"
        status: device.status,
        publicIP: device.publicIP,            // IDC云手机
        publicPort: device.publicPort,
        needsTurn: device.type === 'HOME',    // 家庭云手机需要TURN
        turnConfig: device.turnConfig         // 家庭云手机TURN配置
    }));

    ws.send(JSON.stringify({
        type: 'device:list',
        devices: response
    }));
}

// TURN凭证请求 (家庭云手机)
async function handleTurnRequest(ws, data) {
    const { deviceId } = data;

    // 验证云手机类型
    const device = await db.getDevice(deviceId);
    if (device.type !== 'HOME') {
        ws.send(JSON.stringify({
            type: 'error',
            message: 'TURN not needed for IDC devices'
        }));
        return;
    }

    // 生成TURN凭证 (通常1-24小时有效)
    const credentials = generateTurnCredentials(deviceId);

    // 保存凭证
    await cache.set(`turn:${deviceId}`, credentials, 24 * 3600);

    ws.send(JSON.stringify({
        type: 'turn:credentials',
        ...credentials
    }));
}

// ICE候选者转发 (家庭云手机)
async function handleIceCandidate(ws, data) {
    const { targetDeviceId, candidate, sdpMid, sdpMLineIndex } = data;

    // 转发给目标
    const targetConnection = connections.get(targetDeviceId);
    if (targetConnection) {
        targetConnection.send(JSON.stringify({
            type: 'ice:candidate',
            candidate: candidate,
            sdpMid: sdpMid,
            sdpMLineIndex: sdpMLineIndex
        }));
    }
}
```

---

## 5. 云手机端改造

### 5.1 统一入口

```java
// CloudPhoneManager.java - 云手机统一管理器

public class CloudPhoneManager {

    private CloudPhoneType currentType;
    private DirectConnectionHandler directHandler;  // 现有协议
    private WebRTCHandler webrtcHandler;           // STUN/TURN

    public void initialize(CloudPhoneConfig config) {
        // 检测云手机类型
        this.currentType = detectType(config);

        if (currentType == CloudPhoneType.IDC_CLOUD_PHONE) {
            // IDC云手机：初始化现有协议
            this.directHandler = new DirectConnectionHandler();
            this.directHandler.initialize(config);
        } else {
            // 家庭云手机：初始化WebRTC
            this.webrtcHandler = new WebRTCHandler();
            this.webrtcHandler.initialize(config);
        }
    }

    public void onConnectionRequest(String userId, ConnectionCallback callback) {
        switch (currentType) {
            case IDC_CLOUD_PHONE:
                directHandler.handleRequest(userId, callback);
                break;

            case HOME_CLOUD_PHONE:
                webrtcHandler.handleRequest(userId, callback);
                break;
        }
    }

    private CloudPhoneType detectType(CloudPhoneConfig config) {
        // 配置优先
        if (config.forceType != null) {
            return config.forceType;
        }

        // 公网IP检测
        if (hasPublicIP()) {
            return CloudPhoneType.IDC_CLOUD_PHONE;
        }

        // 家庭云手机
        return CloudPhoneType.HOME_CLOUD_PHONE;
    }

    private boolean hasPublicIP() {
        try {
            // 尝试连接STUN服务器，如果能获取公网IP映射，说明有公网IP
            String stunServer = "stun:stun.l.google.com:19302";
            // ... STUN检测逻辑
            return false; // 默认家庭
        } catch (Exception e) {
            return false;
        }
    }
}
```

### 5.2 家庭云手机WebRTC初始化

```java
// HomeCloudPhoneWebRTC.java

public class HomeCloudPhoneWebRTC {

    private static final String TURN_SERVER = "turn:<你的IDC公网IP>:3478";

    public void initialize() {
        // 1. 创建PeerConnectionFactory
        PeerConnectionFactory factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(...))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(...))
                .createPeerConnectionFactory();

        // 2. 配置ICE服务器
        List<IceServer> iceServers = new ArrayList<>();

        // STUN
        iceServers.add(IceServer.builder("stun:stun.l.google.com:19302").createIceServer());

        // TURN (IDC机房部署)
        iceServers.add(IceServer.builder(TURN_SERVER)
                .setUsername("homeuser")
                .setPassword("password123")
                .createIceServer());

        // 3. 创建PeerConnection
        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(iceServers);
        config.iceTransportPolicy = IceTransportPolicy.ALL; // P2P优先，失败后TURN

        PeerConnection connection = factory.createPeerConnection(config, this);

        // 4. 创建视频轨
        VideoSource videoSource = factory.createVideoSource(isScreencast);
        VideoTrack videoTrack = factory.createVideoTrack("video", videoSource);
        videoTrack.addSink(videoEncoder);

        // 5. 创建音频轨
        AudioSource audioSource = factory.createAudioSource(new MediaConstraints());
        AudioTrack audioTrack = factory.createAudioTrack("audio", audioSource);

        // 6. 添加轨到连接
        connection.addTrack(videoTrack, "video");
        connection.addTrack(audioTrack, "audio");
    }

    // ICE候选者收集回调
    @Override
    public void onIceCandidate(IceCandidate candidate) {
        // 发送给对等端
        sendToPeer(new JSONMessage() {{
            put("type", "ice_candidate");
            put("candidate", candidate.sdp);
            put("sdpMid", candidate.sdpMid);
            put("sdpMLineIndex", candidate.sdpMLineIndex);
        }});
    }
}
```

---

## 6. 用户端改造

### 6.1 统一客户端

```java
// UnifiedRemoteClient.java

public class UnifiedRemoteClient {

    // 云手机列表 (含类型)
    private List<CloudPhoneInfo> devices;

    public void onDeviceListReceived(List<CloudPhoneInfo> devices) {
        this.devices = devices;

        for (CloudPhoneInfo device : devices) {
            if (device.type == CloudPhoneType.IDC_CLOUD_PHONE) {
                // IDC云手机：使用现有协议
                connectViaExistingProtocol(device);
            } else {
                // 家庭云手机：使用WebRTC
                connectViaWebRTC(device);
            }
        }
    }

    private void connectViaExistingProtocol(CloudPhoneInfo device) {
        // 现有协议连接逻辑 (保持不变)
        ExistingProtocolClient client = new ExistingProtocolClient();
        client.connect(device.publicIP, device.publicPort);
    }

    private void connectViaWebRTC(CloudPhoneInfo device) {
        // WebRTC连接逻辑
        WebRTCClient client = new WebRTCClient();

        // 配置ICE服务器
        client.setIceServers(new IceServer[]{
            new IceServer("stun:stun.l.google.com:19302"),
            new IceServer("turn:<IDC公网IP>:3478", "homeuser", "password123")
        });

        // 建立连接
        client.connect(device.id);
    }
}
```

### 6.2 用户界面

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           用户界面                                        │
└─────────────────────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────────┐
│  我的云手机                                                    │
├─────────────────────────────────────────────────────────────┤
│                                                              │
│  ┌─────────────────┐  ┌─────────────────┐                   │
│  │ 📱 IDC云手机A  │  │ 📱 家庭云手机B  │                   │
│  │ IP: 1.2.3.4   │  │ 🔒 需要中继     │                   │
│  │ 状态: 在线     │  │ 状态: 在线      │                   │
│  │                │  │                 │                   │
│  │ [连接]        │  │ [连接]         │                   │
│  └─────────────────┘  └─────────────────┘                   │
│                                                              │
│  图例:                                                        │
│  📱 = IDC机房云手机 (直连)                                     │
│  🔒 = 家庭云手机 (STUN/TURN中继)                              │
│                                                              │
└─────────────────────────────────────────────────────────────┘
```

---

## 7. TURN服务器配置 (IDC机房)

### 7.1 coturn 配置

```bash
# /etc/turnserver.conf

# ==================== 基础配置 ====================
listening-port=3478
tls-listening-port=443
alt-listening-port=3479

# ==================== 网络配置 ====================
# IDC机房公网IP
external-ip=<你的IDC公网IP>
relay-ip=<内网IP>

# ==================== 认证配置 ====================
lt-cred-mech
user=homephone:homephone123
user=cloudphone:cloudphone123

# ==================== 容量配置 ====================
total-quota=500
bps-capacity=1000000000

# ==================== 日志配置 ====================
log-file=/var/log/turnserver.log
simple-log
```

### 7.2 用户权限分组

```bash
# 家庭云手机用户 (较低权限)
user=homephone:homephone123

# IDC云手机用户 (如果需要)
user=cloudphone:cloudphone123
```

---

## 8. 完整配置清单

### 8.1 Server端配置

```javascript
// config.js
module.exports = {
    // TURN服务器配置
    turn: {
        server: '<IDC公网IP>',
        port: 3478,
        realm: 'cloudphone-idc'
    },

    // 云手机类型配置
    cloudPhone: {
        // IDC云手机 (直接连接)
        idc: {
            defaultPort: 8080,
            protocol: 'existing'  // 保持现有协议
        },

        // 家庭云手机 (STUN/TURN)
        home: {
            iceServers: [
                'stun:stun.l.google.com:19302',
                'turn:<IDC公网IP>:3478'
            ],
            protocol: 'webrtc'
        }
    }
};
```

### 8.2 云手机端配置

```java
// cloudphone.properties

# 云手机类型: IDC_CLOUD_PHONE 或 HOME_CLOUD_PHONE
cloudphone.type=HOME_CLOUD_PHONE

# 如果是IDC云手机
# cloudphone.public.ip=1.2.3.4
# cloudphone.public.port=8080

# 家庭云手机TURN配置
cloudphone.turn.server=<IDC公网IP>
cloudphone.turn.port=3478
cloudphone.turn.username=homephone
cloudphone.turn.password=homephone123
```

### 8.3 用户端配置

```java
// client.properties

# ICE服务器配置
ice.stun.urls=stun:stun.l.google.com:19302
ice.turn.url=turn:<IDC公网IP>:3478
ice.turn.username=homephone
ice.turn.password=homephone123
```

---

## 9. 部署架构图

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           完整部署架构                                    │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                          │
│   ┌─────────────────────────────────────────────────────────────────┐   │
│   │                        IDC机房                                    │   │
│   │                                                                  │   │
│   │   ┌─────────────┐    ┌─────────────┐                           │   │
│   │   │  云手机A    │    │  云手机B    │    ← IDC云手机 (公网IP)   │   │
│   │   │ (公网IP:1.2)│    │ (公网IP:1.3)│                           │   │
│   │   └──────┬──────┘    └──────┬──────┘                           │   │
│   │          │                  │                                   │   │
│   │          │ 直接连接          │ 直接连接                           │   │
│   │          │ (现有协议)        │ (现有协议)                        │   │
│   │          │                  │                                   │   │
│   │          └──────────┬───────┘                                   │   │
│   │                     │                                           │   │
│   │              ┌──────┴──────┐                                    │   │
│   │              │  信令服务器  │                                    │   │
│   │              │  (现有)      │                                    │   │
│   │              └──────┬──────┘                                    │   │
│   │                     │                                           │   │
│   │              ┌──────┴──────┐                                    │   │
│   │              │  TURN服务器  │ ←──────────────────┐               │   │
│   │              │  (coturn)   │                     │               │   │
│   │              └─────────────┘                     │               │   │
│   │                                                   │               │   │
│   └───────────────────────────────────────────────────┼───────────────┘   │
│                                                       │                   │
│   ┌───────────────────────────────────────────────────┼───────────────┐   │
│   │                                                   │               │   │
│   │   ┌─────────────┐                                 │               │   │
│   │   │  家庭云手机  │◄──────────────────────────────┘               │   │
│   │   │  (NAT后)    │         TURN中继连接                          │   │
│   │   └─────────────┘                                                │   │
│   │                                                                    │   │
│   │   家庭网络                                                        │   │
│   │   (无公网IP)                                                      │   │
│   └────────────────────────────────────────────────────────────────┘   │
│                                                                          │
│   ┌────────────────────────────────────────────────────────────────┐   │
│   │                         用户手机                                   │   │
│   │   ┌─────────────────────────────────────────────────────────┐  │   │
│   │   │ 连接IDC云手机 → 直接连接 (现有协议)                        │  │   │
│   │   │ 连接家庭云手机 → STUN/TURN (WebRTC)                       │  │   │
│   │   └─────────────────────────────────────────────────────────┘  │   │
│   └────────────────────────────────────────────────────────────────┘   │
│                                                                          │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 10. 实施计划

### 10.1 开发任务

| 任务 | 描述 | 优先级 | 工作量 |
|------|------|--------|--------|
| TURN部署 | 在IDC部署coturn | P0 | 1天 |
| Server路由 | 添加家庭云手机路由 | P0 | 2天 |
| 云手机端 | 家庭云手机WebRTC支持 | P0 | 3天 |
| 用户端 | 统一客户端 | P0 | 2天 |
| IDC云手机 | 保持现有协议不变 | - | 0 |

### 10.2 部署顺序

```
Day 1: 部署TURN服务器
  └── 配置coturn，开放防火墙

Day 2: Server端改造
  └── 添加云手机类型路由

Day 3-4: 云手机端改造
  └── 家庭云手机WebRTC支持

Day 5: 用户端改造
  └── 统一客户端

Day 6: 测试验证
  └── IDC云手机 + 家庭云手机
```

---

## 11. 总结

### 11.1 双场景支持

| 场景 | 云手机类型 | 用户连接方式 | 实现方式 |
|------|------------|--------------|----------|
| **IDC机房** | 有公网IP | 直连 | 现有协议不变 |
| **家庭** | NAT后 | STUN/TURN | 新增WebRTC |

### 11.2 关键优势

- ✅ **平滑过渡**: IDC云手机保持现有协议
- ✅ **用户体验一致**: 用户无感知连接方式差异
- ✅ **统一管理**: 所有云手机统一在平台管理
- ✅ **按需中继**: 仅家庭云手机使用TURN，节省带宽
