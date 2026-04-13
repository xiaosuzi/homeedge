# HomeEdge Remote 阿里云生产部署指南

**版本**: v2.0
**日期**: 2026-04-12
**适用场景**: 阿里云 ECS + Docker Compose 部署

---

## 一、系统架构

### 1.1 新架构组件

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

### 1.2 核心模块说明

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

## 二、阿里云服务器配置

### 2.1 推荐配置

#### 最低配置 (开发/测试)
| 配置项 | 推荐值 | 说明 |
|--------|--------|------|
| **实例规格** | ecs.c6.large | 2核2G |
| **操作系统** | Ubuntu 22.04 LTS | 推荐64位 |
| **系统盘** | 40GB SSD | 高效云盘 |
| **数据盘** | 100GB SSD | 用于Docker数据 |
| **网络带宽** | 5Mbps 按量计费 | 起步带宽 |
| **预估月费用** | ¥150-300 | 取决于使用时长 |

#### 生产配置 (100用户)
| 配置项 | 推荐值 | 说明 |
|--------|--------|------|
| **实例规格** | ecs.c6.2xlarge | 8核16G |
| **操作系统** | Ubuntu 22.04 LTS | 推荐64位 |
| **系统盘** | 80GB SSD | 高效云盘 |
| **数据盘** | 500GB SSD | Docker+数据库 |
| **网络带宽** | 100Mbps 固定带宽 | 按量可选 |
| **预估月费用** | ¥800-1500 | 含带宽费用 |

#### 高可用配置 (1000+用户)
| 配置项 | 推荐值 | 说明 |
|--------|--------|------|
| **实例规格** | ecs.g6.4xlarge × 2 | 16核64G × 2 |
| **操作系统** | Ubuntu 22.04 LTS | 推荐64位 |
| **系统盘** | 80GB SSD × 2 | 高效云盘 |
| **数据盘** | 1TB SSD × 2 | RAID备份 |
| **网络带宽** | 200Mbps 固定带宽 | 高并发 |
| **负载均衡** | SLB 必需 | 故障切换 |
| **预估月费用** | ¥5000-8000 | 高可用架构 |

### 2.2 阿里云安全组配置

**创建安全组规则**:

```
入方向规则:
┌─────────────────────────────────────────────────────────────┐
│ 优先级 │ 协议  │ 端口范围    │ 来源           │ 说明        │
├─────────────────────────────────────────────────────────────┤
│ 1      │ TCP   │ 22          │ 你的IP/32      │ SSH远程    │
│ 2      │ TCP   │ 80          │ 0.0.0.0/0      │ HTTP      │
│ 3      │ TCP   │ 443         │ 0.0.0.0/0      │ HTTPS     │
│ 4      │ TCP   │ 3001        │ 127.0.0.1/32   │ 本地内部   │
│ 5      │ ICMP  │ -1/-1       │ 你的IP/32      │ Ping      │
└─────────────────────────────────────────────────────────────┘
```

### 2.3 云盘配置 (数据盘)

```bash
# 查看未挂载的云盘
sudo fdisk -l

# 分区 (假设是 /dev/vdb)
sudo fdisk /dev/vdb
# 输入: n, p, 1, 回车, 回车, w

# 格式化
sudo mkfs.ext4 /dev/vdb1

# 挂载
sudo mkdir -p /data
sudo mount /dev/vdb1 /data

# 添加到 fstab 开机自动挂载
echo '/dev/vdb1 /data ext4 defaults 0 2' | sudo tee -a /etc/fstab

# 验证
df -h
```

---

## 三、网络配置

### 3.1 阿里云带宽配置

| 场景 | 带宽类型 | 推荐值 | 计费方式 |
|------|----------|--------|----------|
| 开发测试 | 按量付费 | 5Mbps | 按流量 ¥0.8/GB |
| 小规模生产 | 固定带宽 | 20Mbps | 包月 ¥150/月 |
| 中等规模 | 固定带宽 | 100Mbps | 包月 ¥600/月 |
| 大规模高并发 | 固定带宽 | 200Mbps | 包月 ¥1200/月 |

### 3.2 域名配置

**步骤1: 购买域名**
- 登录阿里云万网
- 选择域名后缀 (.com/.cn)
- 完成实名认证

**步骤2: DNS 解析**
```
登录阿里云 DNS 控制台 → 添加解析:

A记录: @       → 服务器公网IP
A记录: www     → 服务器公网IP
A记录: api     → 服务器公网IP
A记录: *       → 服务器公网IP (泛解析)
```

### 3.3 SSL 证书配置 (免费)

**申请阿里云免费证书**:
1. 登录 SSL证书控制台
2. 点击「免费证书」→ 「立即购买」
3. 选择「DV SSL」→ 「免费版」
4. 填写域名信息 → 「审核」
5. 下载证书 (Nginx格式)

**证书文件准备**:
```bash
# 在服务器上创建目录
sudo mkdir -p /opt/homeedge/nginx/ssl

# 上传证书文件 (使用 scp 或 SFTP)
# - certificate.pem (公钥证书)
# - private.pem (私钥)

# 设置权限
chmod 600 /opt/homeedge/nginx/ssl/private.pem
```

---

## 四、服务器环境初始化

### 4.1 系统更新

```bash
# 连接服务器
ssh root@你的服务器IP

# 更新系统
apt update && apt upgrade -y

# 安装基础工具
apt install -y curl wget git vim htop net-tools ufw fail2ban
```

### 4.2 Docker 安装

```bash
# 安装 Docker
curl -fsSL https://get.docker.com | sh

# 启动 Docker
systemctl start docker
systemctl enable docker

# 添加当前用户到 docker 组
usermod -aG docker $USER

# 安装 Docker Compose
curl -L "https://github.com/docker/compose/releases/download/v2.20.0/docker-compose-$(uname -s)-$(uname -m)" -o /usr/local/bin/docker-compose

chmod +x /usr/local/bin/docker-compose

# 验证安装
docker --version
docker-compose --version
```

### 4.3 防火墙配置

```bash
# 配置 UFW 防火墙
ufw default deny incoming
ufw default allow outgoing
ufw allow ssh
ufw allow http
ufw allow https

# 启用防火墙
ufw enable

# 查看状态
ufw status verbose
```

### 4.4 SSH 安全加固

```bash
# 编辑 SSH 配置
vim /etc/ssh/sshd_config

# 修改以下配置:
Port 22022                    # 改默认端口
PermitRootLogin no            # 禁止root登录
PasswordAuthentication no     # 禁用密码登录
PubkeyAuthentication yes      # 启用密钥登录

# 重启 SSH
systemctl restart sshd
```

---

## 五、项目部署

### 5.1 创建项目目录

```bash
# 创建项目目录
mkdir -p /opt/homeedge
cd /opt/homeedge

# 创建子目录
mkdir -p nginx/ssl data logs backups
```

### 5.2 上传项目文件

**方式1: Git 拉取**
```bash
cd /opt/homeedge
git clone https://github.com/你的用户名/homeedge-remote.git .
```

**方式2: SCP 上传**
```bash
# 在本地执行
scp -r ./homeedge-remote root@你的服务器IP:/opt/homeedge/
```

### 5.3 环境配置

```bash
cd /opt/homeedge/cloud-server

# 复制环境变量模板
cp .env.example .env

# 编辑配置
vim .env
```

**完整配置示例 (.env)**:
```bash
# ============================================
# HomeEdge Remote v2.0 生产环境配置
# ============================================

# ========== 基础配置 ==========
NODE_ENV=production
PORT=3001
HTTPS_PORT=3002
ENABLE_HTTPS=false

# ========== 数据库配置 (读写分离) ==========
DB_HOST=postgres
DB_PORT=5432
DB_NAME=homeedge
DB_USER=homeedge
DB_PASSWORD=你的强密码_至少32位

# 主从复制配置 (可选)
DB_REPLICA_HOST=postgres-replica  # 从库地址，Docker内部网络
DB_REPLICA_PORT=5432

# 连接池配置
DB_POOL_SIZE=50                  # 最大连接数
DB_POOL_MIN=10                   # 最小连接数
DB_LOG_QUERIES=false             # 生产环境建议关闭

# ========== Redis 缓存配置 ==========
REDIS_HOST=redis
REDIS_PORT=6379
REDIS_PASSWORD=你的Redis密码_至少32位
REDIS_DB=0
REDIS_CACHE_TTL=3600
REDIS_RETRY_DELAY_MS=100
REDIS_MAX_RETRIES=3

# ========== 安全配置 ==========
JWT_SECRET=你的JWT密钥_至少64位随机字符串
JWT_EXPIRES_IN=7d
BCRYPT_ROUNDS=12

# ========== CORS 配置 ==========
CORS_ORIGIN=https://your-domain.com
CORS_CREDENTIALS=true

# ========== 速率限制 ==========
RATE_LIMIT_WINDOW_MS=900000
RATE_LIMIT_MAX_REQUESTS=100

# ========== 日志配置 ==========
LOG_LEVEL=info
LOG_FILE_PATH=./logs/app.log
ERROR_LOG_FILE_PATH=./logs/error.log

# ========== TURN 服务器配置 (WebRTC) ==========
TURN_SERVER_HOST=your-turn-server.com
TURN_STATIC_AUTH_SECRET=你的TURN静态密钥

# ========== 集群配置 ==========
ENABLE_CLUSTER_MODE=false        # 单机部署，true=集群模式
INSTANCE_ID=instance-1           # 集群实例ID，唯一标识
IS_LEADER=true                   # 是否为主节点
CLUSTER_SESSION_TIMEOUT=30000   # 会话超时(ms)
CLUSTER_HEARTBEAT_INTERVAL=10000 # 心跳间隔(ms)

# ========== 备份配置 ==========
ENABLE_BACKUP=true
BACKUP_INTERVAL_HOURS=24
BACKUP_PATH=./backups

# ========== 监控配置 ==========
ENABLE_METRICS=true
METRICS_PORT=9090

# ========== 速率限制 (集群模式) ==========
USE_REDIS_RATE_LIMIT=true       # 集群模式下必须开启
```

### 5.4 重要安全配置说明

#### 5.4.1 数据库读写分离
```javascript
// database.js v2.0 支持:
// - 主库: INSERT/UPDATE/DELETE
// - 从库: SELECT (可选)
// - 自动路由
// - 连接池健康检查
```

#### 5.4.2 TURN 凭证生成
```javascript
// turnCredentials.js 功能:
// - 基于时间的一次性凭证 (TOTP)
// - HMAC-SHA1 密码签名
// - 有效期默认 24 小时
// - 用于 WebRTC P2P 连接穿透

const credentials = credentialGenerator.generateCredentials();
// 返回: { username: "1234567890:randomStr", password: "base64签名", expiresIn: 86400 }

// 获取 ICE 服务器配置
const iceServers = credentialGenerator.getIceServers();
// 返回 STUN + TURN 服务器数组
```

#### 5.4.3 集群模式配置
```javascript
// config.js 集群配置:
// - ENABLE_CLUSTER_MODE: 启用多实例部署
// - INSTANCE_ID: 唯一实例标识
// - IS_LEADER: 主节点选举
// - CLUSTER_SESSION_TIMEOUT: 会话超时
// - CLUSTER_HEARTBEAT_INTERVAL: 心跳检测间隔

// 集群模式特点:
// - 需要 Redis 作为分布式缓存
// - 支持水平扩展
// - WebSocket 连接共享状态
// - 速率限制使用 Redis
```

#### 5.4.3 Cache Manager
```javascript
// cacheManager.js 功能:
// - Redis 缓存封装
// - TTL 自动过期
// - 重试机制
```

---

## 六、Nginx 配置

```bash
vim /opt/homeedge/nginx/nginx.conf
```

**生产环境 nginx.conf**:
```nginx
events {
    worker_connections 1024;
}

http {
    include       /etc/nginx/mime.types;
    default_type  application/octet-stream;

    log_format main '$remote_addr - $remote_user [$time_local] "$request" '
                    '$status $body_bytes_sent "$http_referer" '
                    '"$http_user_agent" "$http_x_forwarded_for"';

    access_log /var/log/nginx/access.log main;
    error_log /var/log/nginx/error.log warn;

    sendfile on;
    tcp_nopush on;
    tcp_nodelay on;
    keepalive_timeout 65;
    types_hash_max_size 2048;

    gzip on;
    gzip_vary on;
    gzip_proxied any;
    gzip_comp_level 6;
    gzip_types text/plain text/css text/xml application/json application/javascript application/rss+xml application/atom+xml image/svg+xml;

    add_header X-Frame-Options "SAMEORIGIN" always;
    add_header X-Content-Type-Options "nosniff" always;
    add_header X-XSS-Protection "1; mode=block" always;

    client_max_body_size 10M;
    client_body_timeout 60s;

    upstream backend {
        server server:3001;
        keepalive 32;
    }

    server {
        listen 80;
        server_name your-domain.com;
        return 301 https://$server_name$request_uri;
    }

    server {
        listen 443 ssl http2;
        server_name your-domain.com;

        ssl_certificate /etc/nginx/ssl/certificate.pem;
        ssl_certificate_key /etc/nginx/ssl/private.pem;
        ssl_protocols TLSv1.2 TLSv1.3;
        ssl_ciphers ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-RSA-AES128-GCM-SHA256;
        ssl_prefer_server_ciphers off;
        ssl_session_cache shared:SSL:10m;
        ssl_session_timeout 1d;

        root /usr/share/nginx/html;
        index index.html;

        location / {
            try_files $uri $uri/ /index.html;
        }

        location /api/ {
            proxy_pass http://backend;
            proxy_http_version 1.1;
            proxy_set_header Upgrade $http_upgrade;
            proxy_set_header Connection 'upgrade';
            proxy_set_header Host $host;
            proxy_set_header X-Real-IP $remote_addr;
            proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
            proxy_set_header X-Forwarded-Proto $scheme;
            proxy_cache_bypass $http_upgrade;
            proxy_connect_timeout 60s;
            proxy_send_timeout 60s;
            proxy_read_timeout 60s;
        }

        location /ws {
            proxy_pass http://backend;
            proxy_http_version 1.1;
            proxy_set_header Upgrade $http_upgrade;
            proxy_set_header Connection "upgrade";
            proxy_set_header Host $host;
            proxy_set_header X-Real-IP $remote_addr;
            proxy_read_timeout 86400;
        }

        location /health {
            proxy_pass http://backend;
            access_log off;
        }

        location ~* \.(js|css|png|jpg|jpeg|gif|ico|svg|woff|woff2)$ {
            expires 30d;
            add_header Cache-Control "public, immutable";
        }

        location ~ /\. {
            deny all;
        }
    }
}
```

---

## 七、Docker Compose 部署

### 7.1 docker-compose.yml 核心配置说明

```yaml
# docker-compose.yml v2.0 核心配置

services:
  server:
    environment:
      # 集群模式环境变量
      - ENABLE_CLUSTER_MODE=${ENABLE_CLUSTER_MODE}
      - INSTANCE_ID=${INSTANCE_ID:-instance-1}
      - IS_LEADER=${IS_LEADER:-true}
      
      # 数据库读写分离
      - DB_HOST=${DB_HOST:-postgres}
      - DB_PORT=${DB_PORT:-5432}
      - DB_NAME=${DB_NAME:-homeedge}
      - DB_USER=${DB_USER:-homeedge}
      - DB_PASSWORD=${DB_PASSWORD}
      
      # Redis 缓存
      - REDIS_HOST=${REDIS_HOST:-redis}
      - REDIS_PORT=${REDIS_PORT:-6379}
      - REDIS_PASSWORD=${REDIS_PASSWORD}
      
      # TURN 服务器 (可选)
      - TURN_SERVER_HOST=${TURN_SERVER_HOST}
      - TURN_STATIC_AUTH_SECRET=${TURN_STATIC_AUTH_SECRET}
      
      # JWT 安全配置
      - JWT_SECRET=${JWT_SECRET}
      - JWT_EXPIRES_IN=${JWT_EXPIRES_IN:-7d}
      
      # CORS 配置
      - CORS_ORIGIN=${CORS_ORIGIN}

  postgres:
    # 从库配置 (通过环境变量或阿里云RDS)
    environment:
      - POSTGRES_DB=homeedge
      - POSTGRES_USER=homeedge
      - POSTGRES_PASSWORD=${DB_PASSWORD}

  redis:
    command: >
      redis-server 
      --requirepass ${REDIS_PASSWORD}
      --bind 0.0.0.0
      --protected-mode yes
```

### 7.2 启动服务

```bash
cd /opt/homeedge

# 拉取镜像并启动
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f server
```

### 7.2 初始化数据库

```bash
# 执行数据库初始化脚本
docker-compose exec postgres psql -U homeedge -d homeedge -f /docker-entrypoint-initdb.d/01-init.sql

# 验证数据库
docker-compose exec postgres psql -U homeedge -d homeedge -c "\dt"
```

### 7.3 验证服务

```bash
# 检查容器状态
docker-compose ps

# 检查健康状态
curl http://localhost/api/health

# 检查端口监听
netstat -tlnp | grep -E '80|443|3001'
```

---

## 八、服务验证

### 8.1 访问测试

```
前端访问: https://your-domain.com
API健康检查: https://your-domain.com/api/health
WebSocket测试: wss://your-domain.com/ws
```

### 8.2 Docker stats 监控

```bash
# 查看资源使用
docker stats

# 查看特定服务日志
docker-compose logs -f server
docker-compose logs -f nginx
```

---

## 九、运维管理

### 9.1 常用运维命令

```bash
# 重启服务
docker-compose restart server

# 更新代码后重建
docker-compose down
docker-compose pull
docker-compose up -d

# 备份数据库
docker-compose exec -T postgres pg_dump -U homeedge homeedge > backup_$(date +%Y%m%d).sql

# 恢复数据库
docker-compose exec -T postgres psql -U homeedge homeedge < backup_20260412.sql

# 进入容器调试
docker-compose exec server /bin/sh
docker-compose exec postgres psql -U homeedge
```

### 9.2 自动备份脚本

```bash
#!/bin/bash
# /opt/homeedge/backup.sh

BACKUP_DIR="/data/backups"
DATE=$(date +%Y%m%d_%H%M%S)

mkdir -p $BACKUP_DIR

# 备份数据库
docker-compose exec -T postgres pg_dump -U homeedge homeedge > $BACKUP_DIR/db_$DATE.sql

# 压缩备份
gzip $BACKUP_DIR/db_$DATE.sql

# 删除7天前的备份
find $BACKUP_DIR -name "*.sql.gz" -mtime +7 -delete

echo "Backup completed: $DATE"
```

**添加到 crontab**:
```bash
# 每天凌晨3点执行备份
0 3 * * * /opt/homeedge/backup.sh >> /var/log/backup.log 2>&1
```

---

## 十、安全加固

### 10.1 fail2ban 防暴力破解

```bash
cat > /etc/fail2ban/jail.local << 'EOF'
[sshd]
enabled = true
port = 22022
maxretry = 3
bantime = 3600
findtime = 600
EOF

systemctl restart fail2ban
```

### 10.2 SSL 证书自动续期

```bash
# 安装 Certbot
apt install -y certbot python3-certbot-nginx

# 申请证书
certbot certonly --nginx -d your-domain.com

# 设置自动续期
certbot renew --dry-run
```

---

## 十一、故障排查

### 11.1 常见问题

| 问题 | 原因 | 解决方案 |
|------|------|----------|
| 502 Bad Gateway | 后端服务未启动 | `docker-compose up -d server` |
| 连接数据库失败 | 网络或密码错误 | 检查 `.env` 配置 |
| SSL证书无效 | 证书过期 | 续期证书 |
| WebSocket连接失败 | Nginx未配置WebSocket | 检查nginx.conf |
| 前端加载慢 | 未启用Gzip | 检查Nginx gzip配置 |

### 11.2 日志分析

```bash
# Nginx 错误日志
docker-compose logs nginx | grep error

# 应用错误日志
docker-compose logs server | grep -i error

# 数据库连接日志
docker-compose logs postgres | grep -i error
```

---

## 十二、架构扩展

### 12.1 从单机到集群

**启用集群模式**:
```bash
# 修改 .env
ENABLE_CLUSTER_MODE=true
REDIS_HOST=你的Redis云数据库地址
DB_REPLICA_HOST=你的从库地址

# 使用阿里云 RDS
# - RDS 主库: 内网地址
# - RDS 只读副本: 单独的内网地址
```

### 12.2 阿里云产品推荐

| 服务 | 用途 | 规格 |
|------|------|------|
| ECS | 云服务器 | 按需求选择 |
| RDS PostgreSQL | 数据库主库 | 2核4G 起 |
| RDS PostgreSQL 只读 | 数据库从库 | 1核2G 起 |
| Redis 云数据库 | 缓存服务 | 1G 起 |
| SLB 负载均衡 | 流量分发 | 按量付费 |
| OSS 对象存储 | 文件存储 | 按量付费 |
| CDN | 内容分发 | 按流量付费 |
| WAF | Web应用防火墙 | 企业版 |

### 12.3 高可用架构图

```
                        ┌─────────────────┐
                        │   阿里云 CDN     │
                        │   (全球加速)     │
                        └────────┬────────┘
                                 │
                        ┌────────▼────────┐
                        │   阿里云 SLB    │
                        │  (负载均衡)     │
                        └────────┬────────┘
                                 │
              ┌─────────────────┼─────────────────┐
              │                 │                 │
     ┌────────▼────────┐ ┌─────▼─────┐ ┌────────▼────────┐
     │   ECS Server 1   │ │  ECS S2    │ │   ECS Server 3  │
     │  (Docker)        │ │  (Docker)  │ │  (Docker)      │
     └────────┬────────┘ └─────┬─────┘ └────────┬────────┘
              │                 │                 │
              └─────────────────┼─────────────────┘
                                 │
              ┌─────────────────┼─────────────────┐
              │                 │                 │
     ┌────────▼────────┐ ┌─────▼─────┐ ┌────────▼────────┐
     │  RDS PostgreSQL │ │  RDS 只读  │ │   Redis 云数据库│
     │   (主库)       │ │   副本     │ │     (高可用)    │
     └─────────────────┘ └───────────┘ └────────────────┘
```

---

**文档版本**: v2.0
**最后更新**: 2026-04-12
**维护者**: HomeEdge Team