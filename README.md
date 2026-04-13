# HomeEdge Remote

**版本**: v2.0.0
**日期**: 2026-04-12

全球分布式 Android 设备远程控制系统

---

## 系统架构

### v2.0 架构图

```
┌─────────────────────────────────────────────────────────────────┐
│                      HomeEdge Remote v2.0                       │
├─────────────────────────────────────────────────────────────────┤
│                                                                 │
│  ┌──────────────┐    ┌──────────────┐    ┌──────────────┐    │
│  │   Web UI     │    │   WebSocket  │    │   Admin API  │    │
│  │  (Static)    │    │   Cluster     │    │  (REST API)   │    │
│  └──────────────┘    └──────────────┘    └──────────────┘    │
│         │                   │                    │            │
│         └───────────────────┼────────────────────┘            │
│                             │                                   │
│                    ┌────────▼────────┐                         │
│                    │   Load Balancer │                         │
│                    │    (Nginx)      │                         │
│                    └────────┬────────┘                         │
│                             │                                   │
│  ┌─────────────────────────┼─────────────────────────────┐     │
│  │                         │                             │     │
│  │  ┌──────────────────────▼────────────────────────┐  │     │
│  │  │              Application Server                │  │     │
│  │  │  ┌─────────────┐  ┌─────────────┐  ┌───────┐ │  │     │
│  │  │  │  Database   │  │    Cache    │  │ Message│ │  │     │
│  │  │  │  Manager    │  │   Manager   │  │ Queue │ │  │     │
│  │  │  │ (读写分离)   │  │  (Redis)   │  │       │ │  │     │
│  │  │  └─────────────┘  └─────────────┘  └───────┘ │  │     │
│  │  └──────────────────────────────────────────────┘  │     │
│  └──────────────────────────────────────────────────────┘     │
│                                                                 │
└─────────────────────────────────────────────────────────────────┘
```

### 核心模块

| 模块 | 文件 | 功能 |
|------|------|------|
| **DatabaseManager** | database.js | 连接池、读写分离、主从复制 |
| **ReadReplicaRouter** | database.js | SQL路由(SELECT→从库, INSERT/UPDATE/DELETE→主库) |
| **TurnCredentialGenerator** | turnCredentials.js | TURN凭证生成、时间限定 |
| **CacheManager** | cacheManager.js | Redis缓存管理 |
| **MessageQueue** | messageQueue.js | 消息队列 |
| **ShardingManager** | shardingManager.js | 数据分片 |
| **WebsocketCluster** | websocketCluster.js | WebSocket集群 |
| **Worker** | worker.js | 后台任务处理 |
| **Logger** | logger.js | 日志管理 |

---

## 技术栈

| 层级 | 技术 |
|------|------|
| **服务器** | Node.js + Express + WebSocket + Cluster Mode |
| **数据库** | PostgreSQL 15 (支持读写分离) |
| **缓存** | Redis 7 |
| **代理** | Nginx |
| **容器** | Docker + Docker Compose |
| **传输** | WebRTC (STUN/TURN) |
| **控制端** | HTML5 + WebRTC + Canvas |
| **设备端** | Android + AccessibilityService |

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
git clone <repository-url>
cd homeedge-remote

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

### 4. 访问 Web 控制台

```
http://YOUR_SERVER_IP:3001
```

---

## 核心功能

- **反向连接**: 设备主动连接服务器，绕过家庭防火墙
- **WebRTC 串流**: P2P 直连，延迟低
- **远程控制**: 支持触摸、滑动等操作
- **自动重连**: 网络波动时自动重连
- **开机自启**: 设备重启后自动启动代理服务
- **集群模式**: 支持水平扩展，高可用部署
- **读写分离**: 数据库性能优化
- **TURN凭证**: 动态生成WebRTC穿透凭证

---

## 项目结构

```
homeedge-remote/
├── cloud-server/           # 云服务器核心代码
│   ├── middleware/          # 中间件 (auth, rateLimit, security, validation)
│   ├── web-ui/              # Web管理界面
│   ├── database.js          # 数据库管理 (v2.0)
│   ├── config.js            # 配置管理
│   ├── turnCredentials.js   # TURN凭证生成
│   ├── cacheManager.js      # Redis缓存管理
│   └── *.js                 # 其他核心模块
├── android-agent/           # Android设备端代理
├── nginx/                   # Nginx配置
├── prometheus/              # 监控配置
├── turn/                    # TURN服务器配置
├── init-scripts/            # 数据库初始化脚本
├── docs/                    # 项目文档
│   ├── deployment/          # 部署文档
│   ├── security/            # 安全文档
│   ├── architecture/        # 架构文档
│   └── guides/              # 操作指南
└── docker-compose.yml       # Docker编排
```

---

## 文档目录

详细的文档位于 `docs/` 目录：

| 目录 | 内容 |
|------|------|
| [docs/deployment/](docs/deployment/) | 部署指南 (阿里云、生产环境、集群) |
| [docs/security/](docs/security/) | 安全审计报告、修复总结 |
| [docs/architecture/](docs/architecture/) | 系统架构文档 |
| [docs/guides/](docs/guides/) | 操作指南、运维手册 |

---

## 环境变量

关键配置项：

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
DB_REPLICA_HOST=postgres-replica  # 从库地址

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

---

## 许可证

MIT License
