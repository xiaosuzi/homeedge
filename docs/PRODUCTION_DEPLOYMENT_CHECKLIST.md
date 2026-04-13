# HomeEdge Remote v2.1.0 生产环境部署检查清单

**版本**: v2.1.0
**更新日期**: 2026-04-12
**适用范围**: 阿里云/私有化部署

---

## 一、配置修改总览

### 1.1 必须修改的配置项统计

| 序号 | 类别 | 文件 | 配置项 | 优先级 | 当前值 |
|------|------|------|--------|--------|--------|
| 1 | 安全 | `.env.production` | `DB_PASSWORD` | 🔴 必须 | 示例密码 |
| 2 | 安全 | `.env.production` | `REDIS_PASSWORD` | 🔴 必须 | 示例密码 |
| 3 | 安全 | `.env.production` | `JWT_SECRET` | 🔴 必须 | 示例密钥 |
| 4 | 安全 | `.env.production` | `CORS_ORIGIN` | 🔴 必须 | `https://your-domain.com` |
| 5 | 应用 | `AgentService.java` | `SERVER_URL` | 🔴 必须 | `ws://YOUR_SERVER_IP:3001` |
| 6 | 应用 | `PreferencesManager.java` | 默认SERVER_URL | 🔴 必须 | `ws://YOUR_SERVER_IP:3001` |
| 7 | TURN | `.env.production` | `TURN_SERVER_HOST` | 🟡 推荐 | 空 |
| 8 | TURN | `.env.production` | `TURN_STATIC_AUTH_SECRET` | 🟡 推荐 | 空 |
| 9 | TURN | `.env.production` | `TURN_EXTERNAL_IP` | 🟡 推荐 | `your-external-ip` |
| 10 | 数据库 | `.env.production` | `DB_HOST` | 🟡 推荐 | `localhost` |
| 11 | Redis | `.env.production` | `REDIS_HOST` | 🟡 推荐 | `localhost` |
| 12 | Nginx | `nginx.conf` | `server_name` | 🟡 推荐 | `your-domain.com` |

---

## 二、必须修改的配置 (安全性)

### 2.1 数据库密码

| 配置项 | 文件位置 | 当前值 | 必须修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `DB_PASSWORD` | `.env.production` | `HomeEdgeDB_SecurePassword_2024!` | 强密码 (20+字符) | 数据库认证密码，必须使用强密码 |

**生成强密码命令**:
```bash
openssl rand -base64 32
```

**示例输出**:
```
a8f5f167f32485e58e4e4d82b36c4c3e7dc8b0f5c8e4a9b3c7d2e1f4a5b6c7
```

### 2.2 Redis密码

| 配置项 | 文件位置 | 当前值 | 必须修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `REDIS_PASSWORD` | `.env.production` | `HomeEdgeRedis_SecurePassword_2024!` | 强密码 (12+字符) | Redis认证密码，必须使用强密码 |

### 2.3 JWT密钥

| 配置项 | 文件位置 | 当前值 | 必须修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `JWT_SECRET` | `.env.production` | `HomeEdgeJWTSecret...` | 64字符随机字符串 | JWT签名密钥，泄露可导致伪造令牌 |

**生成JWT密钥命令**:
```bash
openssl rand -hex 64
```

**示例输出**:
```
7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6
```

### 2.4 CORS来源

| 配置项 | 文件位置 | 当前值 | 必须修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `CORS_ORIGIN` | `.env.production` | `https://your-domain.com` | 你的实际域名 | 跨域请求来源，生产环境不能为`*` |

**正确示例**:
```bash
CORS_ORIGIN=https://homeedge.example.com
CORS_ORIGIN=https://www.homeedge.com
```

---

## 三、必须修改的应用配置

### 3.1 Android Agent服务器地址

**文件1**: `android-agent/app/src/main/java/com/homeedge/remote/AgentService.java`

| 配置项 | 行号 | 当前值 | 必须修改为 | 修改目的 |
|--------|------|--------|-----------|----------|
| `SERVER_URL` | 68 | `ws://YOUR_SERVER_IP:3001` | `ws://你的服务器IP:3001` 或 `wss://你的域名` | Android设备连接服务器的地址 |

**修改方法**:
```java
// 第68行 - 修改前
private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3001";

// 第68行 - 修改后 (使用IP)
private static final String SERVER_URL = "ws://123.456.789.10:3001";

// 第68行 - 修改后 (使用域名，推荐)
private static final String SERVER_URL = "wss://homeedge.example.com";
```

**文件2**: `android-agent/app/src/main/java/com/homeedge/remote/PreferencesManager.java`

| 配置项 | 行号 | 当前值 | 必须修改为 | 修改目的 |
|--------|------|--------|-----------|----------|
| 默认SERVER_URL | 28 | `ws://YOUR_SERVER_IP:3001` | 你的实际服务器地址 | 用户首次使用时的默认服务器 |

**修改方法**:
```java
// 第28行 - 修改前
return prefs.getString(KEY_SERVER_URL, "ws://YOUR_SERVER_IP:3001");

// 第28行 - 修改后
return prefs.getString(KEY_SERVER_URL, "wss://homeedge.example.com");
```

---

## 四、推荐修改的配置

### 4.1 TURN服务器配置

| 配置项 | 文件位置 | 当前值 | 推荐修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `TURN_SERVER_HOST` | `.env.production` | 空 | 你的TURN服务器域名 | WebRTC NAT穿透，需要公网可访问 |
| `TURN_STATIC_AUTH_SECRET` | `.env.production` | 空 | 16+字符随机字符串 | TURN认证密钥 |
| `TURN_EXTERNAL_IP` | `.env.production` | `your-external-ip` | 服务器公网IP | TURN服务器外部IP |

**生成TURN密钥命令**:
```bash
openssl rand -base64 24
```

### 4.2 数据库主从配置

| 配置项 | 文件位置 | 当前值 | 推荐修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `DB_HOST` | `.env.production` | `localhost` | 阿里云RDS内网地址 | 生产环境使用云数据库 |
| `DB_REPLICA_HOST` | `.env.production` | 空 | RDS只读副本地址 | 读写分离，从库处理查询 |

**示例**:
```bash
DB_HOST=rm-xxxxx.mysql.rds.aliyuncs.com
DB_REPLICA_HOST=rm-xxxxx-ro.mysql.rds.aliyuncs.com
```

### 4.3 Redis配置

| 配置项 | 文件位置 | 当前值 | 推荐修改为 | 修改目的 |
|--------|----------|--------|-----------|----------|
| `REDIS_HOST` | `.env.production` | `localhost` | 阿里云Redis内网地址 | 生产环境使用云Redis |
| `REDIS_PORT` | `.env.production` | `6379` | `6379` | Redis端口 |

---

## 五、Nginx配置修改

### 5.1 Nginx域名配置

**文件**: `nginx/nginx.conf`

| 配置项 | 行号 | 当前值 | 推荐修改为 | 修改目的 |
|--------|------|--------|-----------|----------|
| `server_name` | 17 | `your-domain.com` | 你的实际域名 | Nginx监听域名 |

**修改方法**:
```nginx
# 第17行 - 修改前
server_name your-domain.com;

# 第17行 - 修改后
server_name homeedge.example.com;
```

### 5.2 SSL证书路径

如果启用HTTPS，需要修改SSL证书路径:

| 配置项 | 行号 | 当前值 | 推荐修改为 |
|--------|------|--------|-----------|
| `ssl_certificate` | 34 | `./ssl/certificate.pem` | 实际证书路径 |
| `ssl_certificate_key` | 35 | `./ssl/private.pem` | 实际私钥路径 |

---

## 六、Docker Compose 环境变量

### 6.1 创建生产环境配置文件

```bash
# 在项目根目录执行
cp .env.example .env.production
```

### 6.2 必须设置的环境变量

```bash
# ============================================
# 安全性配置 (必须修改)
# ============================================
DB_PASSWORD=你的强数据库密码
REDIS_PASSWORD=你的强Redis密码
JWT_SECRET=你的64字符JWT密钥
CORS_ORIGIN=https://你的实际域名

# ============================================
# 数据库配置 (推荐修改)
# ============================================
DB_HOST=阿里云RDS内网地址
DB_REPLICA_HOST=阿里云RDS只读副本地址

# ============================================
# Redis配置 (推荐修改)
# ============================================
REDIS_HOST=阿里云Redis内网地址

# ============================================
# TURN配置 (推荐修改)
# ============================================
TURN_SERVER_HOST=你的TURN服务器地址
TURN_STATIC_AUTH_SECRET=你的TURN密钥
TURN_EXTERNAL_IP=服务器公网IP
```

---

## 七、密码强度要求

| 密码类型 | 最小长度 | 必须包含 | 生成命令 |
|----------|----------|----------|----------|
| 数据库密码 | 20字符 | 大小写字母、数字、特殊字符 | `openssl rand -base64 32` |
| Redis密码 | 12字符 | 大小写字母、数字 | `openssl rand -base64 16` |
| JWT密钥 | 64字符 | 随机字符串 | `openssl rand -hex 64` |
| TURN密钥 | 16字符 | 随机字符串 | `openssl rand -base64 24` |

---

## 八、完整配置修改清单

### 8.1 第一阶段：安全配置 (必须)

| # | 文件 | 配置项 | 修改操作 | 目标值 |
|---|------|--------|----------|--------|
| 1 | `.env.production` | `DB_PASSWORD` | 替换为强密码 | `openssl rand -base64 32`输出 |
| 2 | `.env.production` | `REDIS_PASSWORD` | 替换为强密码 | `openssl rand -base64 16`输出 |
| 3 | `.env.production` | `JWT_SECRET` | 替换为64字符密钥 | `openssl rand -hex 64`输出 |
| 4 | `.env.production` | `CORS_ORIGIN` | 替换为实际域名 | `https://your-domain.com` |

### 8.2 第二阶段：应用配置 (必须)

| # | 文件 | 配置项 | 修改操作 | 目标值 |
|---|------|--------|----------|--------|
| 5 | `AgentService.java` | `SERVER_URL` | 替换为实际地址 | `ws://IP:3001`或`wss://domain` |
| 6 | `PreferencesManager.java` | 默认SERVER_URL | 替换为实际地址 | 同上 |

### 8.3 第三阶段：网络配置 (推荐)

| # | 文件 | 配置项 | 修改操作 | 目标值 |
|---|------|--------|----------|--------|
| 7 | `.env.production` | `TURN_SERVER_HOST` | 替换为TURN服务器 | 你的TURN域名或IP |
| 8 | `.env.production` | `TURN_STATIC_AUTH_SECRET` | 替换为密钥 | `openssl rand -base64 24`输出 |
| 9 | `.env.production` | `TURN_EXTERNAL_IP` | 替换为公网IP | 服务器公网IP |
| 10 | `nginx.conf` | `server_name` | 替换为实际域名 | `your-domain.com` |

### 8.4 第四阶段：数据库配置 (推荐)

| # | 文件 | 配置项 | 修改操作 | 目标值 |
|---|------|--------|----------|--------|
| 11 | `.env.production` | `DB_HOST` | 替换为RDS地址 | 阿里云RDS内网地址 |
| 12 | `.env.production` | `DB_REPLICA_HOST` | 添加只读副本 | RDS只读副本地址 |
| 13 | `.env.production` | `REDIS_HOST` | 替换为Redis地址 | 阿里云Redis内网地址 |

---

## 九、部署前验证

### 9.1 验证脚本

创建 `validate-production.sh`:

```bash
#!/bin/bash

echo "=============================================="
echo "HomeEdge v2.1.0 生产环境配置验证"
echo "=============================================="

ERRORS=0
WARNINGS=0

# 检查.env.production是否存在
if [ ! -f ".env.production" ]; then
    echo "❌ .env.production 文件不存在"
    exit 1
fi

# 1. DB_PASSWORD
if grep -q "HomeEdgeDB_SecurePassword" .env.production; then
    echo "❌ DB_PASSWORD 未修改 (发现默认密码)"
    ERRORS=$((ERRORS+1))
else
    echo "✅ DB_PASSWORD 已修改"
fi

# 2. REDIS_PASSWORD
if grep -q "HomeEdgeRedis_SecurePassword" .env.production; then
    echo "❌ REDIS_PASSWORD 未修改 (发现默认密码)"
    ERRORS=$((ERRORS+1))
else
    echo "✅ REDIS_PASSWORD 已修改"
fi

# 3. JWT_SECRET
if grep -q "HomeEdgeJWTSecret" .env.production; then
    echo "❌ JWT_SECRET 未修改 (发现默认密钥)"
    ERRORS=$((ERRORS+1))
else
    echo "✅ JWT_SECRET 已修改"
fi

# 4. CORS_ORIGIN
if grep -q "your-domain.com" .env.production; then
    echo "❌ CORS_ORIGIN 未修改"
    ERRORS=$((ERRORS+1))
else
    echo "✅ CORS_ORIGIN 已修改"
fi

# 5. Android SERVER_URL
if grep -q "YOUR_SERVER_IP" android-agent/app/src/main/java/com/homeedge/remote/AgentService.java; then
    echo "❌ AgentService.java SERVER_URL 未修改"
    ERRORS=$((ERRORS+1))
else
    echo "✅ AgentService.java SERVER_URL 已修改"
fi

# 6. TURN配置检查
if grep -q "TURN_SERVER_HOST=$" .env.production; then
    echo "⚠️ TURN_SERVER_HOST 未配置 (WebRTC可能受限)"
    WARNINGS=$((WARNINGS+1))
else
    echo "✅ TURN_SERVER_HOST 已配置"
fi

# 7. Nginx server_name
if grep -q "your-domain.com" nginx/nginx.conf; then
    echo "⚠️ nginx.conf server_name 未修改"
    WARNINGS=$((WARNINGS+1))
else
    echo "✅ nginx.conf server_name 已修改"
fi

echo "=============================================="
echo "验证结果: $ERRORS 个错误, $WARNINGS 个警告"
echo "=============================================="

if [ $ERRORS -eq 0 ]; then
    echo "✅ 配置验证通过，可以部署!"
    exit 0
else
    echo "❌ 发现 $ERRORS 个配置错误，请修改后再部署"
    exit 1
fi
```

### 9.2 验证执行

```bash
chmod +x validate-production.sh
./validate-production.sh
```

---

## 十、配置修改记录模板

部署时记录实际修改的配置:

```
===============================================
HomeEdge v2.1.0 部署配置记录
部署日期: ___________
部署人员: ___________
===============================================

【第一阶段：安全配置】
- DB_PASSWORD: [已修改] 长度=__字符
- REDIS_PASSWORD: [已修改] 长度=__字符
- JWT_SECRET: [已修改] 长度=64字符
- CORS_ORIGIN: https://___________

【第二阶段：应用配置】
- Agent SERVER_URL: ws://___________:3001 或 wss://___________
- PreferencesManager默认: ws://___________:3001 或 wss://___________

【第三阶段：网络配置】
- TURN_SERVER_HOST: ___________
- TURN_STATIC_AUTH_SECRET: [已修改]
- TURN_EXTERNAL_IP: ___________
- Nginx server_name: ___________

【第四阶段：数据库配置】
- DB_HOST: ___________
- DB_REPLICA_HOST: ___________
- REDIS_HOST: ___________

【SSL证书】
- 证书路径: ___________
- 私钥路径: ___________

【其他配置】
- 服务器公网IP: ___________
- 服务器内网IP: ___________
```

---

## 十一、常见问题

### Q1: 如果不修改密码会怎样?
**A**: 系统在生产模式下会拒绝启动，并在控制台输出错误信息。

### Q2: CORS_ORIGIN 设置为 * 会怎样?
**A**: 存在安全风险，任何网站都可以调用你的API接口，导致数据泄露风险。

### Q3: Android SERVER_URL 可以使用域名吗?
**A**: 可以，如果你的服务器配置了域名解析，建议使用 `wss://你的域名` 加密连接。

### Q4: TURN服务器可以不配置吗?
**A**: 可以，但如果没有公网IP的设备可能无法建立WebRTC连接。建议生产环境配置。

### Q5: 数据库密码太简单会怎样?
**A**: 可能被暴力破解，导致数据泄露。建议使用20+字符的强密码。

### Q6: 如何验证配置是否正确?
**A**: 运行项目根目录的 `validate-production.sh` 脚本进行验证。

---

## 十二、快速参考

### 快速生成强密码
```bash
# 数据库密码 (推荐32字符)
openssl rand -base64 32

# Redis密码 (推荐16字符)
openssl rand -base64 16

# JWT密钥 (必须64字符)
openssl rand -hex 64

# TURN密钥 (推荐24字符)
openssl rand -base64 24
```

### 修改优先级
```
🔴 必须修改 (1-6项) ──▶  🟡 推荐修改 (7-13项)
   不修改无法启动             不修改功能受限
```

---

**维护者**: HomeEdge Team
**版本**: v2.1.0
