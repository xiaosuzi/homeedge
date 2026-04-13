# HomeEdge Remote

**版本**: v2.1.0
**日期**: 2026-04-12

全球分布式 Android 设备远程控制系统

---

## 系统架构

### v2.1 架构图

```
┌─────────────────────────────────────────────────────────────────────────┐
│                         HomeEdge Remote v2.1                          │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                         │
│  ┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐   │
│  │    Web UI        │    │  Admin Panel     │    │   Dashboard     │   │
│  │   (index.html)   │    │  (admin.html)    │    │(dashboard.html) │   │
│  └────────┬─────────┘    └────────┬─────────┘    └────────┬─────────┘   │
│           │                       │                       │              │
│           └───────────────────────┼───────────────────────┘              │
│                                   │                                      │
│                          ┌────────▼────────┐                           │
│                          │   Nginx/CDN     │                           │
│                          │   Load Balancer │                           │
│                          └────────┬────────┘                           │
│                                   │                                      │
│  ┌───────────────────────────────┼───────────────────────────────────┐  │
│  │                               │                                   │  │
│  │  ┌───────────────────────────▼───────────────────────────────┐  │  │
│  │  │                   Application Server                        │  │  │
│  │  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐      │  │  │
│  │  │  │   REST API   │  │  WebSocket  │  │   Metrics    │      │  │  │
│  │  │  │  (Express)   │  │  Signaling  │  │(Prometheus) │      │  │  │
│  │  │  └─────────────┘  └─────────────┘  └─────────────┘      │  │  │
│  │  │                                                          │  │  │
│  │  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐    │  │  │
│  │  │  │  Database   │  │    Cache    │  │   Message   │    │  │  │
│  │  │  │ (读写分离)   │  │   (Redis)   │  │    Queue    │    │  │  │
│  │  │  │ PostgreSQL  │  │             │  │             │    │  │  │
│  │  │  └─────────────┘  └─────────────┘  └─────────────┘    │  │  │
│  │  └──────────────────────────────────────────────────────────┘  │  │
│  └──────────────────────────────────────────────────────────────────┘  │
│                                                                         │
│  ┌───────────────────────────────────────────────────────────────────┐  │
│  │                    TURN/STUN Server (coturn)                       │  │
│  │                    WebRTC Media Relay                               │  │
│  └───────────────────────────────────────────────────────────────────┘  │
│                                                                         │
└─────────────────────────────────────────────────────────────────────────┘

                              │
                              │ WebRTC / WebSocket
                              ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                       Android Device (Agent)                            │
├─────────────────────────────────────────────────────────────────────────┤
│  ┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐          │
│  │  WebRTC Agent  │  │   Touch/Control │  │  Media Capture │          │
│  │  (Stream)      │  │   Service       │  │  (Screen)       │          │
│  └─────────────────┘  └─────────────────┘  └─────────────────┘          │
│                                                                         │
│  ┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐          │
│  │  ABR/Quality   │  │  Performance    │  │   Network       │          │
│  │  Adaptation    │  │  Monitor        │  │   Quality       │          │
│  └─────────────────┘  └─────────────────┘  └─────────────────┘          │
│                                                                         │
│  ┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐          │
│  │  Bandwidth      │  │   Reconnection  │  │   Battery      │          │
│  │  Adaptor        │  │   Manager       │  │   Optimizer    │          │
│  └─────────────────┘  └─────────────────┘  └─────────────────┘          │
│                                                                         │
│  ┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐          │
│  │  H.264/H.265   │  │   Opus Audio    │  │   Jitter        │          │
│  │  Encoder        │  │   Encoder       │  │   Buffer        │          │
│  └─────────────────┘  └─────────────────┘  └─────────────────┘          │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 核心模块

### Cloud Server 模块

| 模块 | 文件 | 功能 |
|------|------|------|
| **DatabaseManager** | database.js | 连接池、读写分离、主从复制 |
| **ReadReplicaRouter** | readWriteRouter.js | SQL路由(SELECT→从库, INSERT/UPDATE/DELETE→主库) |
| **TurnCredentialGenerator** | turnCredentials.js | TURN凭证生成、时间限定 |
| **CacheManager** | cacheManager.js | Redis缓存管理 |
| **CacheService** | cacheService.js | 缓存服务中间件 |
| **MessageQueue** | messageQueue.js | 消息队列 |
| **ShardingManager** | shardingManager.js | 数据分片 |
| **WebsocketCluster** | websocketCluster.js | WebSocket集群 |
| **DatabaseMonitor** | databaseMonitor.js | 数据库性能监控 |
| **BatchOperationManager** | batchOperationManager.js | 批量操作管理 |
| **PrometheusMetrics** | prometheusMetrics.js | Prometheus指标收集 |
| **PrometheusMetrics** | prometheusMetrics.js | Prometheus指标收集 |
| **Logger** | logger.js | 日志管理 |
| **GDPRCompliance** | gdpr-compliance.js | GDPR合规管理 |
| **PrivacyManager** | privacyManager.js | 隐私管理 |
| **APKeyManager** | apiKeyManager.js | API密钥管理 |
| **DeviceGroupManager** | deviceGroupManager.js | 设备分组管理 |
| **UsageStats** | usageStats.js | 使用统计 |

### Android Agent 模块

| 模块 | 文件 | 功能 |
|------|------|------|
| **AgentService** | AgentService.java | 核心服务，WebRTC连接管理 |
| **EnhancedH265FrameInjector** | EnhancedH265FrameInjector.java | H.265视频注入 |
| **H264FrameInjector** | H264FrameInjector.java | H.264视频注入 |
| **BandwidthAdaptor** | BandwidthAdaptor.java | 带宽自适应 |
| **NetworkQualityMonitor** | NetworkQualityMonitor.java | 网络质量监控 |
| **WebRtcStatsCollector** | WebRtcStatsCollector.java | WebRTC统计收集 |
| **PerformanceMonitor** | PerformanceMonitor.java | 性能监控 |
| **PerformanceDashboard** | PerformanceDashboard.java | 性能仪表盘 |
| **ReconnectionManager** | ReconnectionManager.java | 重连管理 |
| **RegionOptimizer** | RegionOptimizer.java | 区域优化 |
| **EnhancedVideoEncoderFactory** | EnhancedVideoEncoderFactory.java | 增强视频编码器 |
| **EnhancedOpusAudioEncoder** | EnhancedOpusAudioEncoder.java | Opus音频编码器 |
| **VideoPreprocessor** | VideoPreprocessor.java | 视频预处理 |
| **VideoGopController** | VideoGopController.java | GOP控制 |
| **JitterBuffer** | JitterBuffer.java | 抖动缓冲 |
| **PacketRetransmission** | PacketRetransmission.java | 数据包重传 |
| **TouchService** | TouchService.java | 远程触摸控制 |
| **NetworkChangeReceiver** | NetworkChangeReceiver.java | 网络变化接收 |
| **BatteryOptimizer** | BatteryOptimizer.java | 电池优化 |
| **CryptoUtils** | CryptoUtils.java | 加密工具 |
| **PreferencesManager** | PreferencesManager.java | 偏好设置 |
| **AppLogger** | AppLogger.java | 日志管理 |
| **ConsentManager** | ConsentManager.java | 同意管理 |
| **ChinaComplianceManager** | ChinaComplianceManager.java | 中国合规管理 |

### Web UI 模块

| 文件 | 功能 |
|------|------|
| **index.html** | 主控制界面，设备列表，远程控制 |
| **admin.html** | 管理面板，用户管理，系统配置 |
| **dashboard.html** | 监控仪表盘，性能统计 |
| **web-vitals.js** | Web性能指标收集 |

---

## 技术栈

| 层级 | 技术 |
|------|------|
| **服务器** | Node.js 18+ + Express + WebSocket + Cluster Mode |
| **数据库** | PostgreSQL 15 (支持读写分离) |
| **缓存** | Redis 7 |
| **代理** | Nginx |
| **容器** | Docker + Docker Compose |
| **监控** | Prometheus + Grafana |
| **传输** | WebRTC (H.264/H.265 + Opus) |
| **控制端** | HTML5 + WebRTC + Canvas |
| **设备端** | Android (minSdk 26, targetSdk 34) |
| **编码** | H.264/H.265, Opus, VP8/VP9 |
| **性能监控** | Firebase Performance, Web Vitals |

---

## 核心功能

### 设备端 (Android Agent)

- **反向连接**: 设备主动连接服务器，绕过家庭防火墙
- **屏幕捕获**: MediaProjection API 高性能屏幕采集
- **H.264/H.265编码**: 硬件加速视频编码
- **带宽自适应 (ABR)**: 自动调整视频质量
- **网络质量监控**: 实时监控RTT、带宽、丢包
- **自动重连**: 网络波动时自动重连
- **电池优化**: 智能省电策略
- **开机自启**: 设备重启后自动启动代理服务
- **远程控制**: 触摸、滑动等操作
- **性能监控**: 实时性能仪表盘
- **区域优化**: 基于地理位置的服务器优化

### 云服务器端

- **WebSocket Signaling**: WebRTC 信令交换
- **TURN/STUN**: WebRTC 穿透支持
- **集群模式**: 水平扩展，高可用部署
- **读写分离**: 数据库性能优化
- **缓存管理**: Redis 缓存加速
- **Prometheus监控**: 指标收集与展示
- **GDPR合规**: 数据隐私合规
- **API密钥管理**: 安全的API访问
- **设备分组**: 批量设备管理
- **批量操作**: 高效批量管理

### Web 控制端

- **设备列表**: 查看所有已连接设备
- **实时串流**: WebRTC 实时屏幕共享
- **远程控制**: 触摸、滑动操作
- **性能监控**: 实时性能指标
- **截图功能**: 屏幕截图
- **管理面板**: 用户、设备、系统管理

---

## 快速开始

### 1. 环境要求

- Node.js 18+
- Docker + Docker Compose
- PostgreSQL 15 (或使用 Docker)
- Redis 7 (或使用 Docker)

### 2. 安装部署

```bash
# 克隆项目
git clone https://github.com/xiaosuzi/homeedge.git
cd homeedge

# 安装依赖
cd cloud-server
npm install

# 配置环境变量
cp .env.example .env
# 编辑 .env 填写配置

# 启动服务 (开发模式)
npm start

# 或使用 Docker Compose (生产模式)
cd ..
docker-compose up -d
```

### 3. 配置 Android Agent

编辑 `android-agent/app/src/main/java/com/homeedge/remote/AgentService.java`：

```java
private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3001";
```

### 4. 构建 Android 应用

```bash
cd android-agent
./gradlew assembleDebug
# 安装到设备
adb install app/build/outputs/apk/debug/app-debug.apk
```

### 5. 访问 Web 控制台

```
http://YOUR_SERVER_IP:3001
```

---

## 项目结构

```
homeedge-remote/
├── cloud-server/              # 云服务器核心代码
│   ├── middleware/            # 中间件
│   │   ├── auth.js           # JWT认证
│   │   ├── rateLimit.js      # 限流
│   │   ├── security.js        # 安全头
│   │   └── validation.js      # 输入验证
│   ├── database.js           # 数据库管理 (v2.0)
│   ├── cacheManager.js        # Redis缓存管理
│   ├── turnCredentials.js     # TURN凭证生成
│   ├── prometheusMetrics.js   # Prometheus指标
│   └── server.js             # 主服务器
├── android-agent/             # Android设备端代理
│   └── app/src/main/java/com/homeedge/remote/
│       ├── AgentService.java  # 核心服务
│       ├── EnhancedH265FrameInjector.java  # H.265注入
│       ├── BandwidthAdaptor.java  # 带宽适配
│       └── TouchService.java  # 远程控制
├── web-ui/                    # Web界面
│   ├── index.html            # 主控制界面
│   ├── admin.html            # 管理面板
│   └── dashboard.html        # 监控仪表盘
├── nginx/                     # Nginx配置
├── prometheus/                # 监控配置
│   └── grafana-dashboards/   # Grafana面板
├── turn/                      # TURN服务器配置
├── init-scripts/              # 数据库初始化脚本
├── docs/                      # 项目文档
│   ├── deployment/           # 部署指南
│   ├── security/             # 安全文档
│   └── architecture/         # 架构文档
└── docker-compose*.yml        # Docker编排
```

---

## 配置说明

### 环境变量 (.env)

```bash
# ========== 基础配置 ==========
NODE_ENV=production
PORT=3001

# ========== 数据库配置 (读写分离) ==========
DB_HOST=postgres
DB_PORT=5432
DB_NAME=homeedge
DB_USER=homeedge
DB_PASSWORD=你的强密码

# 主从复制配置
DB_REPLICA_HOST=postgres-replica

# ========== Redis 缓存配置 ==========
REDIS_HOST=redis
REDIS_PASSWORD=你的Redis密码
REDIS_CACHE_TTL=3600

# ========== 集群配置 ==========
ENABLE_CLUSTER_MODE=false
INSTANCE_ID=instance-1
IS_LEADER=true

# ========== 安全配置 ==========
JWT_SECRET=你的JWT密钥_至少64位
JWT_EXPIRES_IN=7d
BCRYPT_ROUNDS=12

# ========== CORS 配置 ==========
CORS_ORIGIN=https://your-domain.com

# ========== TURN 服务器配置 (WebRTC) ==========
TURN_SERVER_HOST=your-turn-server.com
TURN_STATIC_AUTH_SECRET=你的TURN静态密钥
```

### Android Agent 配置

在 `AgentService.java` 中配置服务器地址：

```java
private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3001";
private static final int VIDEO_WIDTH = 720;
private static final int VIDEO_HEIGHT = 1280;
private static final int VIDEO_FPS = 25;
private static final int VIDEO_BITRATE = 1500000;
```

---

## 部署方式

### 开发模式

```bash
cd cloud-server
npm install
npm start
```

### Docker Compose 单机部署

```bash
docker-compose up -d
```

### Docker Compose 集群部署

```bash
docker-compose -f docker-compose.cluster.yml up -d
```

### 阿里云部署

详细步骤请参考 [docs/deployment/DEPLOYMENT_GUIDE_ALIYUN.md](docs/deployment/DEPLOYMENT_GUIDE_ALIYUN.md)

---

## 文档目录

| 目录 | 内容 |
|------|------|
| [docs/deployment/](docs/deployment/) | 部署指南 (阿里云、生产环境、集群) |
| [docs/security/](docs/security/) | 安全审计报告、修复总结 |
| [docs/architecture/](docs/architecture/) | 系统架构文档 |
| [docs/guides/](docs/guides/) | 操作指南、运维手册 |

---

## 安全特性

- ✅ JWT 认证
- ✅ Rate Limiting (100 req/15min, 5 login/15min)
- ✅ 输入验证 & 消毒
- ✅ SQL 注入防护
- ✅ XSS 防护
- ✅ CORS 配置
- ✅ 安全 Headers
- ✅ 密码强度验证
- ✅ 用户/管理员角色分离
- ✅ 数据所有权验证
- ✅ GDPR 合规

---

## 许可证

MIT License
