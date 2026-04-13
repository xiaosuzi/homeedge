# HomeEdge Remote - 快速部署指南

## 📋 目录

1. [环境要求](#环境要求)
2. [快速部署 (Docker)](#快速部署-docker)
3. [开发模式部署](#开发模式部署)
4. [Android Agent 部署](#android-agent-部署)
5. [验证部署](#验证部署)
6. [故障排查](#故障排查)

---

## 环境要求

### 服务器环境

| 组件 | 最低配置 | 推荐配置 |
|------|----------|----------|
| CPU | 2 核心 | 4 核心 |
| 内存 | 4 GB | 8 GB |
| 磁盘 | 20 GB | 50 GB SSD |
| 系统 | Ubuntu 20.04+ / CentOS 8+ | Ubuntu 22.04 LTS |

### 软件依赖

- **Node.js**: 18+
- **Docker**: 20.10+
- **Docker Compose**: 2.0+
- **Git**: 最新版本

### 数据库 (二选一)

- **Docker**: 使用 docker-compose 自带 PostgreSQL 和 Redis
- **自建**: PostgreSQL 15+ 和 Redis 7+

---

## 快速部署 (Docker)

### 1. 克隆项目

```bash
git clone https://github.com/xiaosuzi/homeedge.git
cd homeedge
```

### 2. 配置环境变量

```bash
cd cloud-server
cp .env.example .env
```

编辑 `.env` 文件，配置以下必填项：

```env
# 数据库密码 (必须修改)
DB_PASSWORD=your_secure_database_password_here

# JWT 密钥 (必须修改，至少64字符)
JWT_SECRET=your_very_secure_jwt_secret_minimum_64_characters_here

# Redis 密码 (必须修改)
REDIS_PASSWORD=your_redis_password_here

# CORS 源站 (生产环境必须修改)
CORS_ORIGIN=https://your-domain.com

# 运行环境
NODE_ENV=production
```

### 3. 启动服务

```bash
# 启动所有服务 (PostgreSQL + Redis + App)
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f app
```

### 4. 验证服务

```bash
# 检查 API 健康状态
curl http://localhost:3001/api/health

# 检查 WebSocket 连接
curl -I http://localhost:3001/
```

---

## 开发模式部署

### 1. 安装 Node.js 依赖

```bash
cd cloud-server
npm install
```

### 2. 配置环境变量

```bash
cp .env.example .env
# 编辑 .env 设置开发环境配置
```

开发环境配置示例：

```env
NODE_ENV=development
PORT=3001

# 数据库 (本地或 Docker)
DB_HOST=localhost
DB_PASSWORD=dev_password

# Redis (本地或 Docker)
REDIS_HOST=localhost
REDIS_PASSWORD=dev_redis_password

# JWT
JWT_SECRET=dev_jwt_secret_minimum_64_characters_for_development

# CORS (开发环境允许所有源)
CORS_ORIGIN=*
```

### 3. 启动本地 PostgreSQL 和 Redis

```bash
# 使用 Docker 快速启动数据库
docker run -d \
  --name homeedge-postgres \
  -e POSTGRES_DB=homeedge \
  -e POSTGRES_USER=homeedge \
  -e POSTGRES_PASSWORD=dev_password \
  -p 5432:5432 \
  postgres:15

docker run -d \
  --name homeedge-redis \
  -e REDIS_PASSWORD=dev_redis_password \
  -p 6379:6379 \
  redis:7-alpine
```

### 4. 启动服务器

```bash
cd cloud-server
npm start

# 或开发模式 (带热重载)
npm run dev
```

### 5. 访问服务

```
http://localhost:3001
```

---

## Android Agent 部署

### 1. 配置服务器地址

编辑 `android-agent/app/src/main/java/com/homeedge/remote/AgentService.java`：

```java
private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3001";
```

将 `YOUR_SERVER_IP` 替换为你的云服务器公网 IP 或域名。

### 2. 构建 APK

```bash
cd android-agent

# 安装依赖
./gradlew assembleDebug

# APK 输出位置
# app/build/outputs/apk/debug/app-debug.apk
```

### 3. 安装到设备

```bash
# 通过 ADB 安装
adb install app/build/outputs/apk/debug/app-debug.apk

# 或拖拽 APK 到设备安装
```

### 4. 配置 Android 设备

1. **授予权限**：
   - 悬浮窗权限 (Settings > Apps > HomeEdge > Overlay)
   - 屏幕录制权限 (首次启动时申请)
   - 无障碍服务 (Settings > Accessibility > HomeEdge)

2. **启动 Agent**：
   - 打开 HomeEdge Agent 应用
   - 点击"启动代理"按钮
   - 服务将在后台运行

### 5. 验证连接

在 Web 控制台查看设备列表，应该能看到已连接的 Android 设备。

---

## 验证部署

### 1. API 健康检查

```bash
curl http://localhost:3001/api/health
```

预期响应：
```json
{
  "success": true,
  "status": "healthy"
}
```

### 2. WebSocket 连接

在浏览器控制台测试：

```javascript
const ws = new WebSocket('ws://localhost:3001');
ws.onopen = () => console.log('Connected');
ws.onmessage = (e) => console.log('Message:', e.data);
```

### 3. 设备注册

```bash
curl -X POST http://localhost:3001/api/device/register \
  -H "Content-Type: application/json" \
  -d '{
    "deviceId": "test-device-001",
    "name": "Test Phone",
    "model": "Pixel 7",
    "osVersion": "14"
  }'
```

### 4. 远程控制测试

1. 打开 Web 控制台 `http://localhost:3001`
2. 在设备列表中点击已连接的设备
3. 应该能看到设备屏幕画面
4. 点击"连接设备"开始远程控制

---

## 故障排查

### 服务无法启动

**问题**: `docker-compose up -d` 失败

**解决方案**:
```bash
# 查看详细错误
docker-compose logs

# 检查端口占用
netstat -tlnp | grep 3001

# 重启服务
docker-compose down
docker-compose up -d
```

### 数据库连接失败

**问题**: 提示 `Connection refused` 或 `Authentication failed`

**解决方案**:
```bash
# 检查 PostgreSQL 容器
docker-compose ps postgres

# 查看数据库日志
docker-compose logs postgres

# 重新创建数据库
docker-compose down -v
docker-compose up -d
```

### Android 设备无法连接

**问题**: 设备显示"离线"或无法连接

**解决方案**:
1. 检查服务器地址是否正确
2. 检查防火墙是否开放 3001 端口
3. 检查设备网络连接
4. 查看 Agent 日志：`adb logcat | grep HomeEdge`

### WebRTC 连接失败

**问题**: 点击连接后无画面

**解决方案**:
1. 检查 STUN/TURN 服务器配置
2. 确保 19302 (STUN) 端口开放
3. 检查浏览器控制台错误
4. 尝试使用 HTTPS 访问

### 性能问题

**问题**: 延迟高、卡顿

**解决方案**:
1. 降低视频质量：`VIDEO_WIDTH=480 VIDEO_HEIGHT=854`
2. 减少帧率：`VIDEO_FPS=15`
3. 降低码率：`VIDEO_BITRATE=500000`
4. 使用有线网络代替 WiFi

---

## 常用命令

```bash
# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f

# 重启服务
docker-compose restart

# 停止服务
docker-compose down

# 重建服务
docker-compose up -d --force-recreate

# 进入容器
docker exec -it homeedge-app-1 /bin/sh
```

---

## 下一步

- [配置详解](CONFIGURATION.md) - 了解所有配置选项
- [架构文档](../architecture/) - 系统架构设计
- [安全文档](../security/) - 安全配置和最佳实践
