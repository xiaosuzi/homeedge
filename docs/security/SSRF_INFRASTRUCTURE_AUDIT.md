# SSRF 与基础设施攻击面安全审计报告 v1.0
**项目**: HomeEdge Remote Cloud Server
**审计时间**: 2026-04-12
**审计专家**: Infrastructure Security Auditor
**审计框架**: OWASP Top 10 + 云原生安全标准

---

## 一、SSRF 入口列表

### 1.1 已识别的服务端请求出口

| 位置 | 类型 | 用途 | SSRF风险 |
|------|------|------|----------|
| database.js:15-18 | PostgreSQL | 数据库连接 | ❌ 无用户输入 |
| middleware/rateLimit.js:24-26 | Redis | 限流缓存 | ❌ 内部配置 |
| server.js:736-737 | 日志输出 | 启动信息 | ❌ 固定输出 |

### 1.2 SSRF 入口分析结果

**结论**: ✅ **无 SSRF 风险** - 项目不包含任何用户可控 URL 的服务端请求

---

## 二、已确认的风险点

### 2.1 Redis 绑定地址配置

**严重等级**: 🟡 P2 - MEDIUM
**确认状态**: CONFIRMED
**位置**: [docker-compose.yml:108](file:///d:/code/homeedge-remote/docker-compose.yml#L108) 和 [middleware/rateLimit.js:24-26](file:///d:/code/homeedge-remote/cloud-server/middleware/rateLimit.js#L24-L26)

#### 风险证据
```yaml
# docker-compose.yml:108
redis:
  command: >
    redis-server
    --requirepass ${REDIS_PASSWORD}
    --bind 0.0.0.0  # ⚠️ 绑定到所有地址
    --protected-mode yes
```

```javascript
// middleware/rateLimit.js:24-26
redisClient = redis.createClient({
  socket: {
    host: REDIS_CONFIG.host,
    port: REDIS_CONFIG.port
  }
});
```

#### 问题分析
虽然 Redis 配置了 `--protected-mode yes` 和密码保护，但如果攻击者能够：
1. 绕过网络隔离访问到 Redis 端口
2. 获取 Redis 密码

则可能连接 Redis 进行未授权操作。

#### 影响范围
| 维度 | 评估 |
|------|------|
| 批量利用 | ⚠️ 需要网络访问 |
| 全租户影响 | ⚠️ Redis 影响所有用户 |
| 自动化 | ⚠️ 需要先获取密码 |
| 数据泄露 | ✅ 可能访问限流数据 |
| 资金损失 | ❌ 不涉及 |

#### 修复建议
```yaml
# docker-compose.yml - Redis 绑定到内部网络
command: >
  redis-server
  --requirepass ${REDIS_PASSWORD}
  --bind 127.0.0.1  # 仅绑定到本地
  --protected-mode yes
```

---

### 2.2 数据库连接配置

**严重等级**: 🟢 P3 - LOW
**确认状态**: CONFIRMED
**位置**: [database.js:15-18](file:///d:/code/homeedge-remote/cloud-server/database.js#L15-L18)

#### 风险证据
```javascript
// database.js:15-18
const pool = new Pool({
  host: config.config.db.host,
  port: config.config.db.port,
  database: config.config.db.database,
  user: config.config.db.user,
  password: config.config.db.password,
  max: 20,
  idleTimeoutMillis: 30000,
  connectionTimeoutMillis: 2000,
});
```

#### 问题分析
数据库连接配置从 config.js 读取，密码存储在环境变量中。

**当前保护**:
- ✅ 密码在环境变量中，不在代码中
- ✅ docker-compose.yml 使用 `${DB_PASSWORD}` 引用
- ✅ PostgreSQL 使用 scram-sha-256 认证

#### 修复建议
建议添加连接 SSL 验证：
```javascript
const pool = new Pool({
  // ... existing config
  ssl: {
    rejectUnauthorized: true  // 确保 SSL 证书验证
  }
});
```

---

## 三、docker-compose.yml 安全配置审计

### 3.1 网络隔离检查

| 服务 | 暴露方式 | 风险等级 | 状态 |
|------|----------|----------|------|
| server | "127.0.0.1:3001:3001" | ✅ 仅本地 | Safe |
| postgres | expose: 5432 | ✅ 内部网络 | Safe |
| redis | expose: 6379 | ✅ 内部网络 | Safe |
| nginx | "80:80", "443:443" | ⚠️ 必需暴露 | Acceptable |
| prometheus | "127.0.0.1:9090:9090" | ✅ 仅本地 | Safe |
| grafana | "127.0.0.1:3000:3000" | ✅ 仅本地 | Safe |

### 3.2 安全特性检查

| 安全特性 | 配置状态 | 评估 |
|----------|----------|------|
| 资源限制 | cpus/memory limits | ✅ 已配置 |
| 只读根文件系统 | read_only: true | ✅ 已配置 |
| 无新权限 | no-new-privileges: true | ✅ 已配置 |
| 用户权限隔离 | user: "1000:1000" | ✅ 已配置 |
| 临时文件系统 | tmpfs | ✅ 已配置 |
| 健康检查 | healthcheck | ✅ 已配置 |

### 3.3 Nginx 端口暴露

**位置**: [docker-compose.yml:139-141](file:///d:/code/homeedge-remote/docker-compose.yml#L139-L141)

```yaml
nginx:
  ports:
    - "80:80"
    - "443:443"
```

**分析**: Nginx 需要暴露 HTTP/HTTPS 端口，这是正常运营所需。

**保护措施**:
- ✅ 只读文件系统
- ✅ 资源限制
- ✅ 无新权限

---

## 四、潜在风险分析

### 4.1 服务间信任问题

**结论**: ✅ **无过度信任** - 各服务间需要独立认证

```
服务调用链:
nginx -> server (通过 Docker 网络)
server -> postgres (通过 Docker 网络，密码认证)
server -> redis (通过 Docker 网络，密码认证)
```

---

### 4.2 环境变量管理

**位置**: docker-compose.yml 使用 `${DB_PASSWORD}`, `${JWT_SECRET}` 等

#### 风险分析
| 风险 | 评估 |
|------|------|
| .env 文件泄露 | 🟡 需要确保 .env 不提交到代码库 |
| 环境变量被查看 | 🟢 Docker 内部变量默认不暴露 |

#### 建议
确保 .env 文件:
1. 在 `.gitignore` 中
2. 权限设置为 600
3. 不包含默认值

---

## 五、攻击路径分析

### 攻击路径 #1: Redis 未授权访问 (低风险)

```
前提条件:
- 攻击者能够访问 Docker 内部网络
- 或 Redis 密码被泄露

攻击步骤:
1. 连接到 Redis:6379
2. 使用密码认证
3. 访问限流数据

影响:
- 可能查看/修改限流记录
- 可能影响服务可用性

防御:
- Redis 绑定到内部网络
- 密码保护
- protected-mode yes
```

### 攻击路径 #2: 环境变量泄露 (中风险)

```
前提条件:
- .env 文件被泄露
- 或部署环境存在漏洞

攻击步骤:
1. 获取 DB_PASSWORD, JWT_SECRET
2. 连接数据库
3. 伪造用户身份

影响:
- 数据泄露
- 权限失陷

防御:
- .env 不提交到代码库
- 使用密钥管理服务
```

---

## 六、修复建议总结

### P2 - 中危

| ID | 问题 | 位置 | 修复建议 |
|----|------|------|----------|
| I001 | Redis 绑定 0.0.0.0 | docker-compose.yml:108 | 改为 127.0.0.1 或内部网络 |
| I002 | 数据库连接无 SSL | database.js | 添加 ssl: {rejectUnauthorized: true} |

### P3 - 低危

| ID | 问题 | 位置 | 修复建议 |
|----|------|------|----------|
| I003 | .env 安全 | 项目根目录 | 确保在 .gitignore 中 |
| I004 | Redis 备份 | docker-compose.yml | 建议添加备份策略 |

---

## 七、安全评分

| 类别 | 评分 | 说明 |
|------|------|------|
| SSRF 风险 | 100/100 | 无 SSRF 入口 |
| 内网访问 | 85/100 | 基本隔离，Redis 可改进 |
| 数据库安全 | 90/100 | 密码+认证，无 SSL |
| 容器安全 | 95/100 | 资源限制/只读/无新权限 |
| 网络隔离 | 90/100 | 大部分服务内部网络 |
| **综合评分** | **92/100** | **A Grade** |

---

## 八、验证方法

### 8.1 验证 Redis 绑定
```bash
# 在容器内执行
docker exec homeedge-redis netstat -tlnp | grep 6379
# 应该只监听内部 IP

# 从宿主机尝试连接
redis-cli -h localhost -p 6379
# 应该连接失败 (如果 protected-mode yes)
```

### 8.2 验证环境变量安全
```bash
# 确保 .env 不在代码库
git status | grep .env
# 应该无输出

# 确保文件权限
ls -la .env
# 应该显示 600 或更严格
```

### 8.3 验证网络隔离
```bash
# 从一个容器尝试访问另一个容器
docker exec homeedge-server nc -zv postgres 5432
# 应该连接成功 (内部网络)

docker exec homeedge-server nc -zv localhost 6379
# 应该连接成功 (本地)
```

---

## 九、总体评估

### 9.1 SSRF 与基础设施安全总结

| 类别 | 评估 | 说明 |
|------|------|------|
| SSRF 入口 | ✅ 无 | 不存在用户可控 URL 请求 |
| 内网服务暴露 | ✅ 受控 | 大部分服务仅内部访问 |
| 容器安全 | ✅ 优秀 | 资源限制/只读/无新权限 |
| 数据库安全 | ✅ 良好 | 密码认证，无 SSL |
| Redis 安全 | ⚠️ 可改进 | 绑定地址可改进 |

### 9.2 建议改进

| 优先级 | 项目 | 说明 |
|--------|------|------|
| P2 | Redis 绑定地址 | 改为 127.0.0.1 |
| P3 | 数据库 SSL | 添加证书验证 |
| P3 | .env 安全 | 确保不在代码库 |

---

**报告生成**: Infrastructure Security Auditor
**审计时间**: 2026-04-12
**报告版本**: v1.0