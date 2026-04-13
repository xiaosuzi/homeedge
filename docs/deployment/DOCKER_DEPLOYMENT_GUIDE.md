# HomeEdge Remote - Docker 生产环境部署指南

## 📋 目录

1. [系统要求](#系统要求)
2. [快速开始](#快速开始)
3. [详细配置](#详细配置)
4. [Docker Compose 部署](#docker-compose-部署)
5. [SSL 证书配置](#ssl-证书配置)
6. [Nginx 反向代理](#nginx-反向代理)
7. [监控和日志](#监控和日志)
8. [备份和恢复](#备份和恢复)
9. [故障排查](#故障排查)
10. [安全加固](#安全加固)

---

## 🖥️ 系统要求

### 最低配置
| 组件 | 要求 |
|------|------|
| CPU | 2 核心 |
| 内存 | 4 GB |
| 磁盘 | 20 GB |
| Docker | 20.10+ |
| Docker Compose | 2.0+ |

### 推荐配置
| 组件 | 要求 |
|------|------|
| CPU | 4 核心 |
| 内存 | 8 GB |
| 磁盘 | 50 GB SSD |
| Docker | 最新稳定版 |

---

## 🚀 快速开始

### 1. 克隆项目
```bash
cd /opt
git clone https://github.com/your-repo/homeedge-remote.git
cd homeedge-remote
```

### 2. 配置环境变量
```bash
cp .env.production .env
nano .env  # 编辑配置文件
```

**必须修改的配置**:
```env
DB_PASSWORD=your_secure_database_password
REDIS_PASSWORD=your_secure_redis_password
JWT_SECRET=your_secure_jwt_secret_minimum_64_characters
CORS_ORIGIN=https://your-domain.com
```

### 3. 生成 SSL 证书
```bash
# 方法 1: 使用 Let's Encrypt (推荐)
certbot certonly --nginx -d your-domain.com

# 方法 2: 自签名证书 (测试用)
cd nginx
powershell -ExecutionPolicy Bypass -File generate-ssl.ps1 -Domain your-domain.com
```

### 4. 启动服务
```bash
# 构建并启动所有服务
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f server
```

### 5. 访问服务
| 服务 | 地址 |
|------|------|
| Web 控制台 | https://your-domain.com |
| 管理后台 | https://your-domain.com/admin.html |
| API 健康检查 | https://your-domain.com/health |

---

## 🔧 详细配置

### 环境变量说明

```env
# 数据库配置 (必需)
DB_PASSWORD=YourStrongPassword123!  # PostgreSQL 密码

# Redis 配置 (必需)
REDIS_PASSWORD=YourRedisPassword123!  # Redis 密码

# JWT 配置 (必需)
JWT_SECRET=YourSecureJWTSecret64CharactersMinimum!  # JWT 密钥

# CORS 配置 (必需 - 生产环境)
CORS_ORIGIN=https://your-domain.com  # 允许的域名

# Grafana 密码 (可选 - 如使用监控)
GRAFANA_PASSWORD=YourGrafanaPassword123!

# 服务器配置
NODE_ENV=production
PORT=3001
HTTPS_PORT=3002

# 备份配置
BACKUP_ENABLED=true
BACKUP_SCHEDULE="0 2 * * *"
```

### 数据库配置

PostgreSQL 已通过 docker-compose 自动配置:

```yaml
postgres:
  image: postgres:15-alpine
  environment:
    POSTGRES_DB: homeedge
    POSTGRES_USER: homeedge
    POSTGRES_PASSWORD: ${DB_PASSWORD}
```

**自动执行的初始化脚本**:
- `init-scripts/01-init.sql` - 自动创建所有表和索引

### Redis 配置

Redis 已通过 docker-compose 自动配置:

```yaml
redis:
  image: redis:7-alpine
  command: >
    redis-server 
    --requirepass ${REDIS_PASSWORD}
    --bind 0.0.0.0
    --protected-mode yes
```

---

## 🐳 Docker Compose 部署

### 完整架构

```
┌─────────────────────────────────────────────────────────┐
│                      Docker Network                      │
│                  (homeedge-network)                     │
├─────────────────────────────────────────────────────────┤
│                                                          │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐    │
│  │   Nginx     │  │   Server    │  │  PostgreSQL │    │
│  │  (Reverse   │──│  (Node.js)  │──│  (Database) │    │
│  │   Proxy)    │  │             │  │             │    │
│  └─────────────┘  └─────────────┘  └─────────────┘    │
│                          │                              │
│                          │                              │
│                   ┌─────────────┐                      │
│                   │    Redis    │                      │
│                   │   (Cache)   │                      │
│                   └─────────────┘                      │
│                                                          │
│  ┌─────────────┐  ┌─────────────┐                      │
│  │ Prometheus  │  │   Grafana   │                      │
│  │ (Optional)  │  │ (Optional)  │                      │
│  └─────────────┘  └─────────────┘                      │
└─────────────────────────────────────────────────────────┘
```

### 启动命令

```bash
# 1. 启动基础服务 (服务器 + 数据库 + Redis)
docker-compose up -d

# 2. 启动所有服务 (包括监控)
docker-compose --profile monitoring up -d

# 3. 查看所有服务状态
docker-compose ps -a

# 4. 查看服务日志
docker-compose logs -f [service_name]

# 5. 停止所有服务
docker-compose down

# 6. 完全清理 (包括数据卷)
docker-compose down -v
```

### 服务详情

#### Server (主服务器)
- **镜像**: 自定义 (Dockerfile)
- **端口**: 3001 (内部)
- **功能**: HTTP/WebSocket 服务器
- **依赖**: PostgreSQL, Redis

#### PostgreSQL (数据库)
- **镜像**: postgres:15-alpine
- **端口**: 5432 (内部)
- **功能**: 关系数据库
- **持久化**: postgres-data 卷

#### Redis (缓存)
- **镜像**: redis:7-alpine
- **端口**: 6379 (内部)
- **功能**: 缓存和会话存储
- **持久化**: redis-data 卷

#### Nginx (反向代理)
- **镜像**: nginx:alpine
- **端口**: 80, 443 (外部)
- **功能**: HTTPS 终结, 负载均衡
- **依赖**: Server

#### Prometheus (监控) - 可选
- **镜像**: prom/prometheus:latest
- **端口**: 9090 (仅本地)
- **功能**: 指标收集
- **启动**: `docker-compose --profile monitoring up -d prometheus`

#### Grafana (仪表板) - 可选
- **镜像**: grafana/grafana:latest
- **端口**: 3000 (仅本地)
- **功能**: 可视化监控
- **启动**: `docker-compose --profile monitoring up -d grafana`

---

## 🔒 SSL 证书配置

### 使用 Let's Encrypt (推荐 - 生产环境)

```bash
# 1. 安装 Certbot
sudo apt install certbot python3-certbot-nginx

# 2. 获取证书
sudo certbot certonly --nginx -d your-domain.com

# 3. 复制证书到项目目录
sudo cp /etc/letsencrypt/live/your-domain.com/fullchain.pem nginx/ssl/certificate.pem
sudo cp /etc/letsencrypt/live/your-domain.com/privkey.pem nginx/ssl/private.pem
sudo cp /etc/letsencrypt/live/your-domain.com/chain.pem nginx/ssl/ca.pem

# 4. 设置权限
sudo chmod 644 nginx/ssl/certificate.pem
sudo chmod 600 nginx/ssl/private.pem
sudo chmod 600 nginx/ssl/ca.pem

# 5. 自动续期 (Certbot 自动配置)
sudo systemctl status certbot.timer
```

### 自签名证书 (测试环境)

```bash
cd nginx
powershell -ExecutionPolicy Bypass -File generate-ssl.ps1 -Domain localhost
```

### SSL 配置说明

Nginx SSL 配置:
```nginx
ssl_certificate /etc/nginx/ssl/certificate.pem;
ssl_certificate_key /etc/nginx/ssl/private.pem;
ssl_trusted_certificate /etc/nginx/ssl/ca.pem;
ssl_protocols TLSv1.2 TLSv1.3;
ssl_ciphers 'ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-RSA-AES128-GCM-SHA256:...';
ssl_prefer_server_ciphers off;
ssl_session_cache shared:SSL:10m;
ssl_session_timeout 1d;
ssl_stapling on;
ssl_stapling_verify on;
```

---

## 🌐 Nginx 反向代理

### 主要功能

1. **HTTPS 终结**
   - 端口 80 → 443 重定向
   - SSL/TLS 加密
   - HSTS 安全头

2. **负载均衡**
   - upstream 配置
   - keepalive 连接池
   - 健康检查

3. **安全特性**
   - 速率限制
   - 连接限制
   - 安全响应头
   - CORS 配置

4. **性能优化**
   - Gzip 压缩
   - 静态资源缓存
   - 连接复用

### 速率限制配置

```nginx
# API 端点: 100 请求/秒
limit_req_zone $binary_remote_addr zone=api_limit:10m rate=100r/s;

# 认证端点: 5 请求/分钟 (更严格)
limit_req_zone $binary_remote_addr zone=auth_limit:10m rate=5r/m;

# 连接限制: 每 IP 10 个连接
limit_conn_zone $binary_remote_addr zone=conn_limit:10m;
```

### 应用示例

```nginx
location /api/ {
    limit_req zone=api_limit burst=20 nodelay;
    limit_conn conn_limit 10;
    proxy_pass http://backend;
}

location /api/auth/ {
    limit_req zone=auth_limit burst=5 nodelay;
    proxy_pass http://backend;
}
```

### WebSocket 支持

```nginx
location /ws {
    proxy_pass http://backend;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_read_timeout 86400;
}
```

---

## 📊 监控和日志

### 日志配置

#### 应用日志
```bash
# 查看服务器日志
docker-compose logs -f server

# 查看 Nginx 日志
docker-compose logs -f nginx

# 查看 PostgreSQL 日志
docker-compose logs -f postgres

# 查看 Redis 日志
docker-compose logs -f redis
```

#### 日志文件位置
| 服务 | Docker 内部 | 宿主机 |
|------|------------|--------|
| Server | /app/logs/ | cloud-server/logs/ |
| Nginx | /var/log/nginx/ | docker logs |
| PostgreSQL | /var/lib/postgresql/data/ | postgres-data volume |
| Redis | /data/ | redis-data volume |

#### 日志轮转
```bash
# 配置 logrotate
sudo nano /etc/logrotate.d/homeedge
```

```bash
/var/lib/docker/containers/*/*-json.log {
    daily
    rotate 7
    compress
    delaycompress
    missingok
    notifempty
    copytruncate
}
```

### Prometheus 监控

#### 启动监控栈
```bash
docker-compose --profile monitoring up -d
```

#### 访问监控
| 服务 | 地址 |
|------|------|
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 |
| Alertmanager | http://localhost:9093 |

#### Prometheus 配置
```yaml
prometheus:
  image: prom/prometheus:latest
  volumes:
    - ./prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro
  command:
    - '--config.file=/etc/prometheus/prometheus.yml'
    - '--storage.tsdb.path=/prometheus'
    - '--web.enable-lifecycle'
```

#### Grafana 配置
```yaml
grafana:
  image: grafana/grafana:latest
  environment:
    - GF_SECURITY_ADMIN_PASSWORD=${GRAFANA_PASSWORD}
    - GF_USERS_ALLOW_SIGN_UP=false
  volumes:
    - grafana-data:/var/lib/grafana
```

---

## 💾 备份和恢复

### 数据库备份

#### 自动备份 (使用 cron)
```bash
# 创建备份脚本
cat > backup.sh << 'EOF'
#!/bin/bash
DATE=$(date +%Y%m%d_%H%M%S)
BACKUP_DIR="./backups"
mkdir -p $BACKUP_DIR

# PostgreSQL 备份
docker-compose exec -T postgres pg_dump -U homeedge homeedge > $BACKUP_DIR/homeedge_$DATE.sql

# Redis 备份
docker-compose exec -T redis redis-cli -a $REDIS_PASSWORD SAVE

# 压缩备份
gzip $BACKUP_DIR/homeedge_$DATE.sql

# 删除 7 天前的备份
find $BACKUP_DIR -name "*.sql.gz" -mtime +7 -delete

echo "Backup completed: homeedge_$DATE.sql.gz"
EOF

chmod +x backup.sh

# 添加到 crontab
(crontab -l 2>/dev/null; echo "0 2 * * * /opt/homeedge-remote/backup.sh >> /var/log/homeedge_backup.log 2>&1") | crontab -
```

#### 手动备份
```bash
# 备份数据库
docker-compose exec -T postgres pg_dump -U homeedge homeedge > backup_$(date +%Y%m%d).sql

# 备份 Redis
docker-compose exec -T redis redis-cli -a $REDIS_PASSWORD BGSAVE
docker-compose cp redis:/dump.rdb ./redis_backup_$(date +%Y%m%d).rdb
```

#### 恢复数据库
```bash
# 停止服务
docker-compose stop server

# 恢复数据库
cat backup_20240101.sql | docker-compose exec -T postgres psql -U homeedge homeedge

# 启动服务
docker-compose start server
```

### Redis 备份

```bash
# BGSAVE 触发后台保存
docker-compose exec redis redis-cli -a $REDIS_PASSWORD BGSAVE

# 复制备份文件
docker-compose cp redis:/dump.rdb ./redis_backup.rdb

# 恢复
docker-compose cp ./redis_backup.rdb redis:/dump.rdb
docker-compose exec redis redis-cli -a $REDIS_PASSWORD DEBUG LOADAOF
```

### Volume 备份

```bash
# 备份所有 volumes
docker-compose down
sudo tar -czvf homeedge_volumes_$(date +%Y%m%d).tar.gz \
  $(docker volume ls -qf name=homeedge-)

# 恢复 volumes
sudo tar -xzvf homeedge_volumes_20240101.tar.gz
docker volume create homeedge-postgres-data
docker volume create homeedge-redis-data
docker volume create homeedge-prometheus-data
docker volume create homeedge-grafana-data
```

---

## 🔍 故障排查

### 常见问题

#### 1. 容器无法启动
```bash
# 检查容器状态
docker-compose ps -a

# 查看详细日志
docker-compose logs --tail=100 server

# 检查网络
docker network ls
docker network inspect homeedge-homeedge-network
```

#### 2. 数据库连接失败
```bash
# 检查 PostgreSQL 状态
docker-compose exec postgres pg_isready -U homeedge

# 测试连接
docker-compose exec postgres psql -U homeedge -d homeedge

# 检查连接日志
docker-compose logs postgres | grep -i error
```

#### 3. Redis 连接失败
```bash
# 检查 Redis 状态
docker-compose exec redis redis-cli -a $REDIS_PASSWORD ping

# 查看 Redis 日志
docker-compose logs redis
```

#### 4. Nginx 无法连接后端
```bash
# 测试 upstream
docker-compose exec nginx nginx -t

# 检查 Nginx 日志
docker-compose logs nginx | grep -i error

# 测试后端连通性
docker-compose exec nginx curl http://server:3001/api/health
```

#### 5. SSL 证书问题
```bash
# 检查证书文件
ls -la nginx/ssl/

# 验证证书
openssl x509 -in nginx/ssl/certificate.pem -text -noout

# 测试 HTTPS
curl -v https://localhost
```

#### 6. 性能问题
```bash
# 检查资源使用
docker stats

# 查看容器资源限制
docker-compose ps

# 检查日志中的性能警告
docker-compose logs | grep -i "performance\|slow\|timeout"
```

### 网络诊断
```bash
# 检查 DNS
docker-compose exec server nslookup postgres

# 检查端口
docker-compose exec server nc -zv postgres 5432

# 检查连接
docker-compose exec server telnet postgres 5432
```

### 调试模式
```bash
# 以调试模式启动服务
docker-compose up -d server
docker-compose exec server env NODE_ENV=development node server.js
```

---

## 🔒 安全加固

### 服务器安全

#### 防火墙配置
```bash
# Ubuntu/Debian
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable

# 仅允许特定 IP 访问管理端口
sudo ufw allow from 192.168.1.0/24 to any port 9090
sudo ufw allow from 192.168.1.0/24 to any port 3000
```

#### Docker 安全
```yaml
# docker-compose.yml
services:
  server:
    security_opt:
      - no-new-privileges:true
    read_only: true
    tmpfs:
      - /tmp
    user: "1000:1000"
```

#### 资源限制
```yaml
deploy:
  resources:
    limits:
      cpus: '1.0'
      memory: 1G
    reservations:
      cpus: '0.5'
      memory: 512M
```

### 数据库安全

#### PostgreSQL 安全配置
```sql
-- 启用 SSL
ALTER SYSTEM SET ssl = on;

-- 更改密码加密方式
ALTER SYSTEM SET password_encryption = 'scram-sha-256';

-- 设置连接超时
ALTER SYSTEM SET statement_timeout = '30s';

-- 重新加载配置
SELECT pg_reload_conf();
```

#### Redis 安全配置
```bash
# redis.conf
requirepass your_secure_password
bind 0.0.0.0
protected-mode yes
tcp-backlog 511
timeout 60
tcp-keepalive 300
```

### Nginx 安全配置

#### 安全响应头
```nginx
add_header Strict-Transport-Security "max-age=31536000; includeSubDomains; preload" always;
add_header X-Frame-Options "SAMEORIGIN" always;
add_header X-Content-Type-Options "nosniff" always;
add_header X-XSS-Protection "1; mode=block" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
```

#### 隐藏版本信息
```nginx
server_tokens off;
```

#### 限制请求方法
```nginx
location / {
    limit_except GET POST PUT DELETE {
        deny all;
    }
}
```

### 应用安全

#### JWT 密钥轮换
```bash
# 生成新密钥
openssl rand -hex 64 > new_jwt_secret.txt

# 更新 .env
JWT_SECRET=$(cat new_jwt_secret.txt)

# 重启服务
docker-compose restart server
```

#### API 密钥管理
```bash
# 创建新的 API 密钥
docker-compose exec server node -e "
const crypto = require('crypto');
const key = crypto.randomBytes(32).toString('hex');
console.log('New API Key:', key);
"
```

---

## 🚀 生产部署检查清单

### 部署前 ✅
- [x] 代码审查完成
- [x] 安全扫描通过
- [x] 性能测试通过
- [x] 备份策略制定

### 配置 ✅
- [x] 环境变量配置
- [x] SSL 证书配置
- [x] Nginx 配置
- [x] 数据库初始化

### 部署中 ⏳
- [ ] 服务器准备
- [ ] Docker 安装
- [ ] 服务启动
- [ ] 功能测试

### 部署后 ✅
- [ ] 监控配置
- [ ] 告警设置
- [ ] 备份验证
- [ ] 文档交付

---

## 📞 支持

- 文档: https://docs.homeedge.com
- 问题反馈: https://github.com/homeedge-remote/homeedge-remote/issues
- 邮箱: support@homeedge.com

---

## 📄 附录

### A. Docker Compose 常用命令
```bash
# 查看所有服务
docker-compose ps

# 查看资源使用
docker stats

# 进入容器
docker-compose exec server /bin/sh

# 查看网络
docker network ls

# 查看 volumes
docker volume ls
```

### B. 快速故障恢复
```bash
# 完全重建
docker-compose down -v
docker-compose up -d --build

# 单服务重启
docker-compose restart server

# 日志清理
docker-compose logs --tail=0 -f
```

### C. 性能调优
```yaml
# PostgreSQL 优化
postgres:
  command: >
    postgres
    -c max_connections=200
    -c shared_buffers=256MB
    -c effective_cache_size=1GB
    -c maintenance_work_mem=64MB
    -c checkpoint_completion_target=0.9
    -c wal_buffers=16MB
    -c default_statistics_target=100
```

---

**版本**: v4.1.0  
**更新日期**: 2024年  
**文档状态**: ✅ 完成
