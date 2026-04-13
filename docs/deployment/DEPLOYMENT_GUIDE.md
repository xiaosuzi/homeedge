# HomeEdge Remote - 生产环境部署指南

## 📋 目录

1. [系统要求](#系统要求)
2. [快速部署 (Docker)](#快速部署-docker)
3. [手动部署](#手动部署)
4. [配置说明](#配置说明)
5. [HTTPS 配置](#https-配置)
6. [运维指南](#运维指南)
7. [故障排查](#故障排查)

---

## 🖥️ 系统要求

### 最低配置

| 组件 | 要求 |
|------|------|
| CPU | 2 核心 |
| 内存 | 4 GB |
| 磁盘 | 20 GB |
| 系统 | Ubuntu 20.04+ / CentOS 8+ / Docker |

### 推荐配置

| 组件 | 要求 |
|------|------|
| CPU | 4 核心 |
| 内存 | 8 GB |
| 磁盘 | 50 GB SSD |
| 系统 | Ubuntu 22.04 LTS |

### 软件依赖

- Docker 20.10+
- Docker Compose 2.0+
- OpenSSL (用于生成 SSL 证书)

---

## 🚀 快速部署 (Docker)

### 1. 准备工作

```bash
# 安装 Docker
curl -fsSL https://get.docker.com | sh

# 安装 Docker Compose
sudo apt install docker-compose

# 启动 Docker
sudo systemctl start docker
sudo systemctl enable docker
```

### 2. 下载项目

```bash
cd /opt
git clone https://github.com/your-repo/homeedge-remote.git
cd homeedge-remote
```

### 3. 配置环境变量

```bash
# 复制环境变量模板
cp .env.example .env

# 编辑配置文件
nano .env
```

配置以下必需项：

```env
# 数据库密码 (必须修改)
DB_PASSWORD=your_secure_database_password

# JWT 密钥 (必须修改)
JWT_SECRET=your_secure_jwt_secret_minimum_32_characters

# CORS 域名 (生产环境必须修改)
CORS_ORIGIN=https://your-domain.com

# Redis 密码 (可选)
REDIS_PASSWORD=your_redis_password
```

### 4. 生成 SSL 证书 (可选)

```bash
# 创建证书目录
mkdir -p nginx/ssl

# 生成自签名证书 (测试用)
openssl req -x509 -nodes -days 365 -newkey rsa:2048 \
  -keyout nginx/ssl/private.pem \
  -out nginx/ssl/certificate.pem \
  -subj "/C=CN/ST=Beijing/L=Beijing/O=HomeEdge/OU=IT/CN=your-domain.com"

# 或使用 Let's Encrypt (生产环境推荐)
# 请参考 https://certbot.eff.org/ 进行配置
```

### 5. 启动服务

```bash
# 构建并启动所有服务
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f
```

### 6. 访问服务

| 服务 | 地址 |
|------|------|
| Web 控制台 | http://your-server-ip |
| 管理后台 | http://your-server-ip/admin.html |
| API 文档 | http://your-server-ip/api/health |
| 监控 Dashboard | http://your-server-ip/dashboard.html |

### 7. 初始化管理员账号

```bash
# 查看日志获取初始密码
docker-compose logs server | grep -i password
```

默认管理员：
- 用户名: `admin`
- 密码: (首次启动时自动生成)

---

## 🔧 手动部署

### 1. 安装 Node.js

```bash
# 安装 Node.js 18
curl -fsSL https://deb.nodesource.com/setup_18.x | sudo -E bash -
sudo apt install -y nodejs

# 验证安装
node --version  # v18.x.x
npm --version    # 9.x.x
```

### 2. 安装 PostgreSQL

```bash
# 安装 PostgreSQL 15
sudo apt install -y postgresql-15

# 启动服务
sudo systemctl start postgresql
sudo systemctl enable postgresql

# 创建数据库和用户
sudo -u postgres psql << EOF
CREATE DATABASE homeedge;
CREATE USER homeedge WITH PASSWORD 'your_secure_password';
GRANT ALL PRIVILEGES ON DATABASE homeedge TO homeedge;
ALTER DATABASE homeedge OWNER TO homeedge;
\q
EOF
```

### 3. 安装 Redis

```bash
# 安装 Redis
sudo apt install -y redis-server

# 启动服务
sudo systemctl start redis-server
sudo systemctl enable redis-server
```

### 4. 配置应用

```bash
# 安装依赖
cd cloud-server
npm install

# 复制配置文件
cp .env.example .env
nano .env
```

### 5. 初始化数据库

```bash
# 连接数据库并执行初始化脚本
psql -h localhost -U homeedge -d homeedge -f ../init-scripts/01-init.sql
```

### 6. 启动服务

```bash
# 生产环境启动
NODE_ENV=production npm start

# 或使用 PM2
npm install -g pm2
pm2 start server.js --name homeedge
pm2 save
pm2 startup
```

---

## ⚙️ 配置说明

### 环境变量详解

| 变量 | 默认值 | 说明 | 必需 |
|------|--------|------|------|
| `NODE_ENV` | development | 运行环境 | 是 |
| `PORT` | 3001 | HTTP 端口 | 否 |
| `HTTPS_PORT` | 3002 | HTTPS 端口 | 否 |
| `ENABLE_HTTPS` | false | 启用 HTTPS | 否 |
| `DB_HOST` | localhost | 数据库地址 | 是 |
| `DB_PORT` | 5432 | 数据库端口 | 否 |
| `DB_NAME` | homeedge | 数据库名 | 否 |
| `DB_USER` | homeedge | 数据库用户 | 是 |
| `DB_PASSWORD` | - | 数据库密码 | **是** |
| `REDIS_HOST` | localhost | Redis 地址 | 否 |
| `REDIS_PORT` | 6379 | Redis 端口 | 否 |
| `CORS_ORIGIN` | * | CORS 允许的域名 | 生产环境是 |
| `JWT_SECRET` | - | JWT 密钥 | **是** |
| `LOG_LEVEL` | info | 日志级别 | 否 |

### Docker Compose 配置

```yaml
# 环境变量说明
services:
  server:
    environment:
      - NODE_ENV=production          # 必须为 production
      - DB_PASSWORD=${DB_PASSWORD}    # 必需
      - JWT_SECRET=${JWT_SECRET}      # 必需
      - CORS_ORIGIN=${CORS_ORIGIN}   # 生产环境必需
```

---

## 🔒 HTTPS 配置

### 使用 Nginx 反向代理 (推荐)

```bash
# 安装 Nginx
sudo apt install nginx

# 配置 Nginx
sudo nano /etc/nginx/sites-available/homeedge
```

```nginx
server {
    listen 80;
    server_name your-domain.com;
    return 301 https://$server_name$request_uri;
}

server {
    listen 443 ssl http2;
    server_name your-domain.com;

    ssl_certificate /etc/ssl/certs/your-cert.pem;
    ssl_certificate_key /etc/ssl/private/your-key.pem;
    
    # ... 其他配置同 nginx/nginx.conf
}
```

### 使用 Let's Encrypt 免费证书

```bash
# 安装 Certbot
sudo apt install certbot python3-certbot-nginx

# 获取证书
sudo certbot --nginx -d your-domain.com

# 自动续期
sudo systemctl status certbot.timer
```

---

## 📊 运维指南

### 常用命令

```bash
# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f server

# 重启服务
docker-compose restart server

# 更新服务
git pull
docker-compose build server
docker-compose up -d

# 备份数据库
docker-compose exec postgres pg_dump -U homeedge homeedge > backup_$(date +%Y%m%d).sql

# 恢复数据库
docker-compose exec -T postgres psql -U homeedge homeedge < backup_file.sql
```

### 监控

```bash
# 启动监控组件
docker-compose --profile monitoring up -d

# 访问 Prometheus
http://your-server-ip:9090

# 访问 Grafana
http://your-server-ip:3000
```

### 日志管理

```bash
# 查看错误日志
docker-compose logs server | grep ERROR

# 查看访问日志
tail -f /var/log/nginx/access.log

# 日志轮转 (已配置)
# 查看日志配置
cat /etc/logrotate.d/homeedge
```

### 性能优化

```bash
# PostgreSQL 优化
docker-compose exec postgres psql -U homeedge

# 设置共享缓冲区
ALTER SYSTEM SET shared_buffers = '256MB';

# 设置有效缓存
ALTER SYSTEM SET effective_cache_size = '1GB';

# 重载配置
SELECT pg_reload_conf();
```

---

## 🔍 故障排查

### 常见问题

#### 1. 服务无法启动

```bash
# 检查端口占用
netstat -tulpn | grep 3001

# 检查容器日志
docker-compose logs server
```

#### 2. 数据库连接失败

```bash
# 检查 PostgreSQL 状态
docker-compose ps postgres

# 测试连接
docker-compose exec server nc -zv postgres 5432

# 查看数据库日志
docker-compose logs postgres
```

#### 3. 前端无法访问

```bash
# 检查 Nginx 状态
sudo systemctl status nginx

# 测试 Nginx 配置
sudo nginx -t

# 查看 Nginx 日志
sudo tail -f /var/log/nginx/error.log
```

#### 4. WebSocket 连接失败

```bash
# 检查反向代理 WebSocket 配置
# 确保包含以下配置：
proxy_http_version 1.1;
proxy_set_header Upgrade $http_upgrade;
proxy_set_header Connection "upgrade";
```

### 日志位置

| 组件 | Docker 方式 | 手动方式 |
|------|------------|---------|
| 应用日志 | `docker-compose logs server` | `cloud-server/logs/app.log` |
| Nginx 日志 | `docker-compose logs nginx` | `/var/log/nginx/` |
| PostgreSQL 日志 | `docker-compose logs postgres` | `/var/log/postgresql/` |
| 系统日志 | `docker-compose logs` | `/var/log/syslog` |

### 安全检查清单

- [ ] 修改默认管理员密码
- [ ] 配置 HTTPS (生产环境)
- [ ] 设置 CORS 白名单
- [ ] 启用防火墙
- [ ] 配置日志轮转
- [ ] 定期备份数据库
- [ ] 更新系统和依赖

---

## 📞 技术支持

- 文档: https://docs.homeedge.com
- 问题反馈: https://github.com/your-repo/homeedge-remote/issues
- 邮箱: support@homeedge.com

---

**版本**: v4.0.0  
**更新日期**: 2024年  
**文档状态**: ✅ 完成
