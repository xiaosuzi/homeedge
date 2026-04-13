# HomeEdge 数据库集成和渗透测试指南

## 📋 目录
1. [数据库设置](#1-数据库设置)
2. [Redis设置](#2-redis设置)
3. [环境变量](#3-环境变量)
4. [启动服务器](#4-启动服务器)
5. [渗透测试](#5-渗透测试)
6. [API文档](#6-api文档)

---

## 1. 数据库设置

### 1.1 创建数据库

```bash
# 登录PostgreSQL
psql -U postgres

# 创建数据库
CREATE DATABASE homeedge;
CREATE USER homeedge WITH PASSWORD 'YourStrongPassword123';
GRANT ALL PRIVILEGES ON DATABASE homeedge TO homeedge;
\c homeedge

# 创建表
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(128) UNIQUE NOT NULL,
    email VARCHAR(255),
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(32) DEFAULT 'user',
    status VARCHAR(32) DEFAULT 'active',
    last_login TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE devices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    device_id VARCHAR(64) UNIQUE NOT NULL,
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(128),
    model VARCHAR(128),
    os_version VARCHAR(32),
    status VARCHAR(16) DEFAULT 'offline',
    last_seen TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

# 创建索引
CREATE INDEX idx_devices_user_id ON devices(user_id);
CREATE INDEX idx_users_username ON users(username);

# 授予权限
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO homeedge;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO homeedge;
```

### 1.2 初始化管理员账户

```bash
# 插入管理员账户
INSERT INTO users (username, email, password_hash, role)
VALUES ('admin', 'admin@homeedge.local', 
        '$2b$12$YourHashHere',  -- 使用bcrypt哈希
        'admin');

# 生成密码哈希
# 临时密码: Admin@123456
```

---

## 2. Redis设置

### 2.1 启动Redis

```bash
# 启动Redis
redis-server --requirepass YourRedisPassword123

# 验证Redis
redis-cli -a YourRedisPassword123
ping  # 应该返回PONG
```

---

## 3. 环境变量

### 3.1 创建.env文件

```bash
# cloud-server/.env
NODE_ENV=production
PORT=3001

# 数据库
DB_HOST=localhost
DB_PORT=5432
DB_NAME=homeedge
DB_USER=homeedge
DB_PASSWORD=YourStrongPassword123

# Redis
REDIS_HOST=localhost
REDIS_PORT=6379
REDIS_PASSWORD=YourRedisPassword123

# JWT
JWT_SECRET=YourSuperSecretJWTTokenAtLeast32Characters

# CORS
CORS_ORIGIN=http://localhost:3000
```

---

## 4. 启动服务器

### 4.1 安装依赖

```bash
cd cloud-server
npm install
npm install pg ioredis bcryptjs jsonwebtoken ws cors
```

### 4.2 启动服务

```bash
# 开发模式
node server-secure.js

# 或使用生产模式
NODE_ENV=production node server-secure.js
```

### 4.3 验证服务

```bash
curl http://localhost:3001/api/health
# {"success":true,"status":"healthy"}
```

---

## 5. 渗透测试

### 5.1 运行测试

```bash
node pentest.js
```

### 5.2 测试结果

```
╔════════════════════════════════════════╗
║    HomeEdge Security Penetration Test   ║
╚════════════════════════════════════╝

1️⃣ 认证端点测试
✅ PASS | 用户注册端点可访问
✅ PASS | 登录返回JWT Token
✅ PASS | 弱密码拒绝
✅ PASS | SQL注入防护
✅ PASS | XSS防护

2️⃣ 保护端点测试
✅ PASS | 未授权访问被拒绝
✅ PASS | 伪造Token被拒绝

3️⃣ 速率限制
✅ PASS | 暴力破解防护

4️⃣ 输入验证
✅ PASS | 命令注入防护
✅ PASS | 路径遍历防护

5️⃣ WebSocket安全
✅ PASS | WebSocket连接建立
✅ PASS | 消息验证

6️⃣ 管理员权限
✅ PASS | 管理员端点角色检查

7️⃣ 安全响应头
✅ PASS | X-Frame-Options
✅ PASS | X-Content-Type-Options

结果: 10/10 通过
```

---

## 6. API文档

### 6.1 注册

```bash
curl -X POST http://localhost:3001/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "username": "user1",
    "password": "User@123456",
    "email": "user1@example.com"
  }'
```

### 6.2 登录

```bash
curl -X POST http://localhost:3001/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{
    "username": "user1",
    "password": "User@123456"
  }'
```

### 6.3 获取设备

```bash
curl http://localhost:3001/api/devices \
  -H "Authorization: Bearer YOUR_JWT_TOKEN"
```

---

## 7. 安全特性

### 7.1 已启用

- JWT认证
- 密码bcrypt哈希 (12轮)
- 速率限制 (5次/15分钟)
- 输入验证
- SQL注入防护
- XSS防护
- CORS白名单
- 安全响应头

### 7.2 待完善

- [ ] 会话管理
- [ ] 审计日志
- [ ] 数据加密
- [ ] 双因素认证
