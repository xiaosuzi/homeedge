# HomeEdge Remote - 配置文件详解

## 📋 目录

1. [环境变量配置](#环境变量配置)
2. [Android Agent 配置](#android-agent-配置)
3. [Nginx 配置](#nginx-配置)
4. [Docker Compose 配置](#docker-compose-配置)
5. [数据库配置](#数据库配置)

---

## 环境变量配置

配置文件位置: `cloud-server/.env`

### 基础配置

```env
# 运行环境
NODE_ENV=production              # production / development

# 服务器端口
PORT=3001                        # HTTP/WebSocket 端口
HTTPS_PORT=3002                  # HTTPS 端口 (可选)
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `NODE_ENV` | production | 运行环境，生产环境启用安全特性 |
| `PORT` | 3001 | HTTP 和 WebSocket 服务端口 |
| `HTTPS_PORT` | 3002 | HTTPS 服务端口 |

### 集群模式配置

```env
# 启用集群模式
ENABLE_CLUSTER_MODE=true

# 实例标识 (集群中唯一)
INSTANCE_ID=primary

# 是否为领导者节点 (仅leader可写)
IS_LEADER=true
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `ENABLE_CLUSTER_MODE` | false | 是否启用多实例集群 |
| `INSTANCE_ID` | - | 集群中当前实例的唯一标识 |
| `IS_LEADER` | false | 是否为Leader节点，Leader负责写操作 |

### HTTPS 配置

```env
# 启用 HTTPS
ENABLE_HTTPS=false

# SSL 证书路径
SSL_KEY_PATH=./ssl/private.pem
SSL_CERT_PATH=./ssl/certificate.pem
```

### 数据库配置 (PostgreSQL)

```env
# 数据库连接
DB_HOST=localhost
DB_PORT=5432
DB_NAME=homeedge
DB_USER=homeedge
DB_PASSWORD=your_secure_password

# 连接池设置
DB_POOL_SIZE=50
DB_POOL_MIN=10
DB_LOG_QUERIES=false

# 读写分离 - 从库配置
DB_REPLICA_HOST=
DB_REPLICA_PORT=5432
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `DB_HOST` | localhost | PostgreSQL 主机地址 |
| `DB_PORT` | 5432 | PostgreSQL 端口 |
| `DB_NAME` | homeedge | 数据库名称 |
| `DB_USER` | homeedge | 数据库用户名 |
| `DB_PASSWORD` | - | 数据库密码 (必须设置强密码) |
| `DB_POOL_SIZE` | 50 | 最大连接池大小 |
| `DB_POOL_MIN` | 10 | 最小连接池大小 |
| `DB_REPLICA_HOST` | - | 读库主机地址 (启用读写分离) |

### Redis 配置

```env
# Redis 连接
REDIS_HOST=localhost
REDIS_PORT=6379
REDIS_PASSWORD=your_redis_password
REDIS_DB=0
REDIS_CACHE_TTL=3600

# Redis 重连设置
REDIS_RETRY_DELAY_MS=100
REDIS_MAX_RETRIES=3

# 使用 Redis 进行限流
USE_REDIS_RATE_LIMIT=true
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `REDIS_HOST` | localhost | Redis 主机地址 |
| `REDIS_PORT` | 6379 | Redis 端口 |
| `REDIS_PASSWORD` | - | Redis 密码 |
| `REDIS_DB` | 0 | Redis 数据库编号 |
| `REDIS_CACHE_TTL` | 3600 | 缓存默认 TTL (秒) |
| `USE_REDIS_RATE_LIMIT` | false | 使用 Redis 存储限流计数器 |

### 安全配置

```env
# JWT 配置
JWT_SECRET=your_secure_jwt_secret_here_minimum_64_characters
JWT_EXPIRES_IN=7d

# API 密钥
API_KEY_HEADER=x-api-key

# 密码加密
BCRYPT_ROUNDS=12
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `JWT_SECRET` | - | JWT 签名密钥 (至少64字符) |
| `JWT_EXPIRES_IN` | 7d | Token 过期时间 |
| `API_KEY_HEADER` | x-api-key | API 密钥请求头名称 |
| `BCRYPT_ROUNDS` | 12 | 密码加密轮数 (值越高越安全但越慢) |

### CORS 配置

```env
# CORS 源站
CORS_ORIGIN=https://your-domain.com
CORS_CREDENTIALS=true
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `CORS_ORIGIN` | * | 允许的源站 (生产环境必须设置具体域名) |
| `CORS_CREDENTIALS` | true | 是否允许携带凭证 |

### 限流配置

```env
# 限流窗口 (毫秒)
RATE_LIMIT_WINDOW_MS=900000

# 限流最大请求数
RATE_LIMIT_MAX_REQUESTS=100
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `RATE_LIMIT_WINDOW_MS` | 900000 (15分钟) | 限流时间窗口 |
| `RATE_LIMIT_MAX_REQUESTS` | 100 | 每个窗口最大请求数 |

### 日志配置

```env
# 日志级别
LOG_LEVEL=info

# 日志文件路径
LOG_FILE_PATH=./logs/app.log
ERROR_LOG_FILE_PATH=./logs/error.log
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `LOG_LEVEL` | info | 日志级别: debug, info, warn, error |
| `LOG_FILE_PATH` | ./logs/app.log | 应用日志文件路径 |
| `ERROR_LOG_FILE_PATH` | ./logs/error.log | 错误日志文件路径 |

### 监控配置

```env
# 启用 Prometheus 指标
ENABLE_METRICS=true
METRICS_PORT=9090
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `ENABLE_METRICS` | false | 是否启用 Prometheus 指标收集 |
| `METRICS_PORT` | 9090 | Prometheus 指标端口 |

### 设备配置

```env
# 设备 Token 过期天数
DEVICE_TOKEN_EXPIRY_DAYS=7

# 每用户最大设备数
MAX_DEVICES_PER_USER=100

# 每用户最大分组数
MAX_GROUPS_PER_USER=50
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `DEVICE_TOKEN_EXPIRY_DAYS` | 7 | 设备认证 Token 过期天数 |
| `MAX_DEVICES_PER_USER` | 100 | 每个用户最大绑定设备数 |
| `MAX_GROUPS_PER_USER` | 50 | 每个用户最大设备分组数 |

### WebRTC 配置

```env
# STUN 服务器
STUN_SERVER=stun:stun.l.google.com:19302

# TURN 服务器 (可选)
TURN_SERVER=
TURN_USERNAME=
TURN_PASSWORD=
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `STUN_SERVER` | stun:stun.l.google.com:19302 | STUN 服务器地址 |
| `TURN_SERVER` | - | TURN 服务器地址 |
| `TURN_USERNAME` | - | TURN 认证用户名 |
| `TURN_PASSWORD` | - | TURN 认证密码 |

### 备份配置

```env
# 启用自动备份
ENABLE_BACKUP=true

# 备份间隔 (小时)
BACKUP_INTERVAL_HOURS=24

# 备份存储路径
BACKUP_PATH=./backups
```

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `ENABLE_BACKUP` | false | 是否启用自动备份 |
| `BACKUP_INTERVAL_HOURS` | 24 | 自动备份间隔 |
| `BACKUP_PATH` | ./backups | 备份文件存储路径 |

### 监控栈配置

```env
# Grafana 密码
GRAFANA_PASSWORD=your_grafana_password
```

---

## Android Agent 配置

配置文件位置: `android-agent/app/src/main/java/com/homeedge/remote/AgentService.java`

### 服务器配置

```java
// 服务器地址
private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3001";
```

### 视频编码配置

```java
// 视频分辨率
private static final int VIDEO_WIDTH = 720;
private static final int VIDEO_HEIGHT = 1280;

// 帧率
private static final int VIDEO_FPS = 25;

// 码率 (bps)
private static final int VIDEO_BITRATE = 1500000;
```

| 配置 | 默认值 | 说明 |
|------|--------|------|
| `VIDEO_WIDTH` | 720 | 视频宽度 |
| `VIDEO_HEIGHT` | 1280 | 视频高度 |
| `VIDEO_FPS` | 25 | 视频帧率 |
| `VIDEO_BITRATE` | 1500000 (1.5Mbps) | 视频码率 |

### 质量级别

```java
private BandwidthAdaptor.QualityLevel initialQuality =
    BandwidthAdaptor.QualityLevel.MEDIUM;

// QualityLevel 枚举值:
// - LOW: 480x854, 15fps, 500kbps
// - MEDIUM: 720x1280, 25fps, 1.5mbps
// - HIGH: 1080x1920, 30fps, 3mbps
// - AUTO: 根据网络自动调整
```

### 重连配置

```java
// AgentService.java 中的重连管理器
ReconnectionManager reconnectManager = new ReconnectionManager(this);
```

---

## Nginx 配置

主要配置文件: `nginx/nginx.conf`

### 反向代理配置

```nginx
upstream homeedge_backend {
    server 127.0.0.1:3001;
}

server {
    listen 80;
    server_name your-domain.com;

    # 重定向到 HTTPS
    return 301 https://$server_name$request_uri;
}

server {
    listen 443 ssl http2;
    server_name your-domain.com;

    # SSL 证书
    ssl_certificate /path/to/certificate.pem;
    ssl_certificate_key /path/to/private.pem;

    # WebSocket 升级
    location / {
        proxy_pass http://homeedge_backend;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }
}
```

---

## Docker Compose 配置

### 主要服务配置 (docker-compose.yml)

```yaml
version: '3.8'

services:
  app:
    build: ./cloud-server
    ports:
      - "3001:3001"
    environment:
      - NODE_ENV=production
      - DB_HOST=postgres
      - REDIS_HOST=redis
    depends_on:
      - postgres
      - redis

  postgres:
    image: postgres:15
    environment:
      - POSTGRES_DB=homeedge
      - POSTGRES_USER=homeedge
      - POSTGRES_PASSWORD=${DB_PASSWORD}

  redis:
    image: redis:7-alpine
    command: redis-server --requirepass ${REDIS_PASSWORD}
```

### 集群配置 (docker-compose.cluster.yml)

```yaml
version: '3.8'

services:
  app-primary:
    build: ./cloud-server
    environment:
      - ENABLE_CLUSTER_MODE=true
      - IS_LEADER=true
    deploy:
      replicas: 1

  app-replica:
    build: ./cloud-server
    environment:
      - ENABLE_CLUSTER_MODE=true
      - IS_LEADER=false
    deploy:
      replicas: 2

  nginx:
    image: nginx:alpine
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - ./nginx/nginx.conf:/etc/nginx/nginx.conf
```

---

## 数据库配置

### PostgreSQL 主库配置

位置: `init-scripts/init.sql`

```sql
-- 创建数据库
CREATE DATABASE homeedge;

-- 创建用户
CREATE USER homeedge WITH PASSWORD 'your_secure_password';

-- 授予权限
GRANT ALL PRIVILEGES ON DATABASE homeedge TO homeedge;

-- 启用读写分离 (从库配置)
-- 需要在 .env 中设置 DB_REPLICA_HOST
```

### Redis 配置

```bash
# Redis 密码认证
redis-server --requirepass your_redis_password

# 启用 AOF 持久化
redis-server --appendonly yes

# 内存限制
redis-server --maxmemory 512mb
```

---

## 环境配置检查清单

### 生产环境必填项

- [ ] `DB_PASSWORD` - 数据库强密码
- [ ] `JWT_SECRET` - 64位以上随机字符串
- [ ] `REDIS_PASSWORD` - Redis 密码
- [ ] `CORS_ORIGIN` - 你的域名
- [ ] `NODE_ENV=production`
- [ ] `SSL证书` - HTTPS 配置

### 推荐配置

- [ ] `ENABLE_CLUSTER_MODE=true` - 多实例部署
- [ ] `USE_REDIS_RATE_LIMIT=true` - 集群限流
- [ ] `ENABLE_METRICS=true` - 性能监控
- [ ] `ENABLE_BACKUP=true` - 自动备份

### 开发环境

- [ ] `NODE_ENV=development`
- [ ] 可选: `DB_REPLICA_HOST` - 读写分离
