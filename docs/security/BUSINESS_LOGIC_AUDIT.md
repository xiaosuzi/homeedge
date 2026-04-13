# 业务逻辑漏洞安全审计报告 v1.0
**项目**: HomeEdge Remote Cloud Server
**审计时间**: 2026-04-12
**审计专家**: Business Logic Security Auditor
**审计框架**: OWASP Top 10 + 企业 SaaS 业务安全标准

---

## 一、高风险业务入口清单

### 1.1 计费/支付相关入口

| 入口 | 类型 | 文件:行号 | 状态 |
|------|------|-----------|------|
| 支付接口 | ❌ 不存在 | N/A | 无此功能 |
| 扣费接口 | ❌ 不存在 | N/A | 无此功能 |
| 套餐管理 | ❌ 不存在 | N/A | 无此功能 |
| 配额管理 | ❌ 不存在 | N/A | 无此功能 |
| 余额管理 | ❌ 不存在 | N/A | 无此功能 |
| 积分系统 | ❌ 不存在 | N/A | 无此功能 |

### 1.2 AI生成/任务相关入口

| 入口 | 类型 | 文件:行号 | 状态 |
|------|------|-----------|------|
| AI生成任务 | ❌ 不存在 | N/A | 无此功能 |
| 队列任务 | ⚠️ batchOperations | batchOperations.js | 无API入口 |
| 异步任务 | ❌ 不存在 | N/A | 无此功能 |
| 定时任务 | ❌ 不存在 | N/A | 无此功能 |
| Webhook回调 | ❌ 不存在 | N/A | 无此功能 |

### 1.3 促销/活动相关入口

| 入口 | 类型 | 文件:行号 | 状态 |
|------|------|-----------|------|
| 优惠券 | ❌ 不存在 | N/A | 无此功能 |
| 邀请码 | ❌ 不存在 | N/A | 无此功能 |
| 邀请奖励 | ❌ 不存在 | N/A | 无此功能 |
| 首充奖励 | ❌ 不存在 | N/A | 无此功能 |

### 1.4 数据库事务使用情况

| 操作 | 文件:行号 | 事务保护 |
|------|-----------|----------|
| createUser | database.js:90 | ❌ 无事务 |
| createDevice | database.js:119 | ❌ 无事务 |
| addDeviceToGroup | database.js:183 | ⚠️ 有事务 |
| removeDeviceFromGroup | database.js:185 | ⚠️ 有事务 |
| createApiKey | database.js:254 | ❌ 无事务 |
| createAuditLog | database.js:295 | ❌ 无事务 |

---

## 二、已确认的业务逻辑漏洞

### 2.1 数据库事务缺失 - 用户创捷无原子性

**严重等级**: P2 - MEDIUM
**确认状态**: CONFIRMED
**位置**: [database.js:90-101](file:///d:/code/homeedge-remote/cloud-server/database.js#L90-L101)

#### 漏洞证据
```javascript
// database.js:90-101 - 用户创建无事务保护
async createUser(userData) {
  const { username, email, passwordHash, role = 'user' } = userData;

  const result = await this.query(
    `INSERT INTO users (username, email, password_hash, role)
     VALUES ($1, $2, $3, $4)
     RETURNING id, username, email, role, status, created_at`,
    [username, email, passwordHash, role]
  );

  return result.rows[0];  // ❌ 如果成功返回用户，但可能后续操作失败
}
```

**问题**: 用户创建后如果需要执行额外操作（如发送欢迎邮件、初始化默认资源），这些操作失败不会导致用户创建回滚。

#### 影响范围
| 维度 | 评估 |
|------|------|
| 批量利用 | ❌ 不适用 |
| 全租户影响 | ❌ 仅影响单个用户 |
| 自动化 | ⚠️ 难以自动化利用 |
| 数据泄露 | ❌ 不涉及 |
| 资金损失 | ❌ 不涉及 |
| 资源滥用 | ⚠️ 可能创建孤立资源 |
| 管理员权限失陷 | ❌ 不涉及 |

#### 修复建议
```javascript
async createUser(userData, options = {}) {
  const { username, email, passwordHash, role = 'user' } = userData;

  if (options.needsTransaction) {
    return this.transaction(async (client) => {
      const result = await client.query(
        `INSERT INTO users (username, email, password_hash, role)
         VALUES ($1, $2, $3, $4)
         RETURNING id, username, email, role, status, created_at`,
        [username, email, passwordHash, role]
      );

      // 初始化其他资源...

      return result.rows[0];
    });
  }

  // 原有逻辑
}
```

---

### 2.2 设备Token存储无过期机制

**严重等级**: P2 - MEDIUM
**确认状态**: CONFIRMED
**位置**: [server.js:72](file:///d:/code/homeedge-remote/cloud-server/server.js#L72) 和 [server.js:444-451](file:///d:/code/homeedge-remote/cloud-server/server.js#L444-L451)

#### 漏洞证据
```javascript
// server.js:72 - 设备Token存储
const deviceTokens = new Map();  // deviceId -> token

// server.js:444-451 - Token验证
const expectedToken = deviceTokens.get(deviceId);
if (!expectedToken || expectedToken !== deviceToken) {
  console.warn(`[WebSocket] Invalid device token for device: ${deviceId}`);
  ws.close();
  return;
}
```

**问题**: deviceTokens 永久存储，永不过期。如果Token泄露，攻击者可以永久使用。

#### 影响范围
| 维度 | 评估 |
|------|------|
| 批量利用 | ⚠️ 需要获取有效Token |
| 全租户影响 | ⚠️ 仅影响单个设备 |
| 自动化 | ⚠️ 需要物理访问或社工 |
| 数据泄露 | ⚠️ 可能访问设备数据 |
| 资金损失 | ❌ 不涉及 |
| 资源滥用 | ✅ 可控制设备 |

#### 修复建议
```javascript
// 添加Token过期时间
const deviceTokens = new Map();  // deviceId -> {token, expiresAt}

// 验证时检查过期
const tokenData = deviceTokens.get(deviceId);
if (!tokenData || tokenData.expiresAt < Date.now() || tokenData.token !== deviceToken) {
  ws.close();
  return;
}
```

---

### 2.3 内存Map遍历可能暴露所有在线设备

**严重等级**: P3 - LOW
**确认状态**: NEEDS VERIFICATION
**位置**: [server.js:305-321](file:///d:/code/homeedge-remote/cloud-server/server.js#L305-L321)

#### 漏洞证据
```javascript
// server.js:305-310 - 如果userId过滤失效，可能暴露全部设备
const deviceList = Array.from(devices.values())
  .filter(d => d.userId === userId)
  .map(d => ({...}));
```

**问题**: 虽然有userId过滤，但需要验证userId是否总是正确设置。

#### 攻击场景 (理论)
```
1. 攻击者获取有效JWT
2. 构造特殊请求使 userId = null/undefined
3. 如果过滤失效，可能获取所有设备
```

#### 实际风险评估
| 维度 | 评估 |
|------|------|
| 批量利用 | ⚠️ 理论上可批量获取 |
| 全租户影响 | ⚠️ 理论上影响所有用户 |
| 自动化 | ⚠️ 理论上可自动化 |
| 数据泄露 | ✅ 可能泄露设备列表 |
| 资金损失 | ❌ 不涉及 |
| 资源滥用 | ⚠️ 可能获取设备控制权 |

#### 修复建议
```javascript
// 确保userId始终有效
const userId = req.user?.id;
if (!userId) {
  return res.status(401).json({ error: 'Authentication required' });
}

const deviceList = Array.from(devices.values())
  .filter(d => d.userId === userId)
  .map(d => ({...}));
```

---

## 三、高疑似竞态/幂等性问题

### 3.1 设备添加分组 - 可能的竞态条件

**严重等级**: P2 - MEDIUM
**确认状态**: LIKELY
**位置**: [database.js:183-197](file:///d:/code/homeedge-remote/cloud-server/database.js#L183-L197)

#### 漏洞证据
```javascript
// database.js:183-197
async addDeviceToGroup(deviceId, groupId) {
  // 检查设备是否存在
  const device = await this.getDeviceByDeviceId(deviceId);
  if (!device) {
    throw new Error('Device not found');
  }

  // 检查分组是否存在
  const group = await this.query(
    'SELECT * FROM device_groups WHERE id = $1',
    [groupId]
  );
  if (group.rows.length === 0) {
    throw new Error('Group not found');
  }

  // 添加到分组
  await this.query(
    `INSERT INTO device_group_mapping (device_id, group_id) VALUES ($1, $2)
     ON CONFLICT (device_id, group_id) DO NOTHING`,
    [deviceId, groupId]
  );
}
```

**问题**: 设备添加到分组的过程不是原子的，高并发时可能存在竞态条件。

**攻击场景**:
```
1. 用户快速点击"添加到分组"按钮多次
2. 两个请求同时通过检查
3. 可能导致重复的审计日志或状态不一致
```

#### 影响范围
| 维度 | 评估 |
|------|------|
| 批量利用 | ⚠️ 需要快速连续请求 |
| 全租户影响 | ❌ 仅影响单个操作 |
| 自动化 | ⚠️ 可自动化快速请求 |
| 数据泄露 | ❌ 不涉及 |
| 资金损失 | ❌ 不涉及 |
| 资源滥用 | ⚠️ 可能重复添加 |

#### 修复建议
```javascript
// 使用事务确保原子性
async addDeviceToGroup(deviceId, groupId) {
  return this.transaction(async (client) => {
    const device = await client.query(
      'SELECT * FROM devices WHERE device_id = $1',
      [deviceId]
    );
    if (device.rows.length === 0) {
      throw new Error('Device not found');
    }

    await client.query(
      `INSERT INTO device_group_mapping (device_id, group_id) VALUES ($1, $2)
       ON CONFLICT (device_id, group_id) DO NOTHING`,
      [deviceId, groupId]
    );
  });
}
```

---

### 3.2 Refresh Token - 可能的Token替换竞态

**严重等级**: P2 - MEDIUM
**确认状态**: NEEDS VERIFICATION
**位置**: [server.js:270-285](file:///d:/code/homeedge-remote/cloud-server/server.js#L270-L285)

#### 漏洞证据
```javascript
// server.js:270-285 - Token刷新
// Generate new access token
const newToken = generateToken({...});

// Optionally generate new refresh token (token rotation)
const newRefreshToken = generateRefreshToken(user);

// 返回新旧token
res.json({
  token: newToken,
  refreshToken: newRefreshToken,
  expiresIn: JWT_EXPIRES_IN
});
```

**问题**: 如果用户同时发起多个refresh请求，可能导致多个有效refresh token共存。

**攻击场景**:
```
1. 攻击者在获取refresh token后
2. 同时发起多个refresh请求
3. 可能获得多个有效的refresh token
4. 实现refresh token劫持
```

#### 影响范围
| 维度 | 评估 |
|------|------|
| 批量利用 | ⚠️ 需要同时发起请求 |
| 全租户影响 | ❌ 仅影响单个用户 |
| 自动化 | ⚠️ 可自动化 |
| 数据泄露 | ⚠️ 可能被Token劫持 |
| 资金损失 | ❌ 不涉及 |
| 资源滥用 | ⚠️ 可能重复使用Token |

#### 修复建议
```javascript
// 在数据库中追踪refresh token状态
// 或使用token版本号(tokenVersion)实现rotation
```

---

## 四、攻击路径分析

### 攻击路径 #1: 通过设备Token持久化控制设备

```
攻击前提:
- 攻击者获取目标用户的 deviceToken (通过中间人攻击、社工等)

攻击步骤:
1. 获取目标用户的 deviceToken
2. 使用该Token连接WebSocket
3. 向设备发送控制命令

影响:
- 设备控制权被持久窃取
- 可能获取设备上的敏感数据
```

### 攻击路径 #2: 通过内存Map遍历获取所有设备信息

```
攻击前提:
- 攻击者持有有效JWT，但userId过滤失效

攻击步骤:
1. 获取有效JWT token
2. 尝试构造特殊请求绕过userId过滤
3. 如果成功，获取所有设备列表

影响:
- 所有用户的设备信息泄露
- 可能进一步控制他人设备
```

### 攻击路径 #3: 设备添加分组竞态

```
攻击前提:
- 攻击者是合法用户

攻击步骤:
1. 快速连续发送多个添加设备的请求
2. 利用竞态条件绕过检查
3. 可能导致设备被重复添加到分组

影响:
- 分组状态可能不一致
- 审计日志可能产生重复记录
```

---

## 五、业务损失评估

### 5.1 量化损失模型

| 漏洞类型 | 潜在损失 | 发生概率 | 风险等级 |
|----------|----------|----------|----------|
| 设备Token永不过期 | 设备被持久控制 | 低 | P2 |
| 设备列表泄露 | 用户数据泄露 | 中 | P2 |
| 分组添加竞态 | 状态不一致 | 低 | P3 |
| 用户创建无事务 | 孤立资源 | 低 | P3 |

### 5.2 风险矩阵

```
损失类型        | 低概率 | 中概率 | 高概率
----------------|--------|--------|--------
数据泄露        | -      | P3     | P2
资金损失        | P3     | -      | -
资源滥用        | P3     | P2     | -
服务中断        | -      | -      | -
```

---

## 六、修复优先级总结

### P0 - 关键 (无发现)
无此类漏洞

### P1 - 高危 (无发现)
无此类漏洞

### P2 - 中危 (4个)

| ID | 漏洞 | 位置 | 批量利用 | 全租户 |
|----|------|------|----------|--------|
| B001 | 用户创建无事务 | database.js:90 | ❌ | ❌ |
| B002 | 设备Token无过期 | server.js:72 | ⚠️ | ⚠️ |
| B003 | 设备添加分组竞态 | database.js:183 | ⚠️ | ❌ |
| B004 | Refresh Token多共存 | server.js:270 | ⚠️ | ❌ |

### P3 - 低危 (2个)

| ID | 漏洞 | 位置 | 批量利用 | 全租户 |
|----|------|------|----------|--------|
| B005 | 内存Map遍历风险 | server.js:305 | ⚠️ | ⚠️ |
| B006 | 审计日志无事务 | database.js:295 | ❌ | ❌ |

---

## 七、验证方法

### 7.1 验证用户创建事务问题

```bash
# 1. 创建用户后立即检查是否完全初始化
curl -X POST http://localhost:3001/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"testuser","password":"Test123!@#","email":"test@test.com"}'

# 2. 验证用户是否正确创建
curl -H "Authorization: Bearer $TOKEN" \
  http://localhost:3001/api/devices
# 如果报错但用户已创建，说明无事务保护
```

### 7.2 验证设备Token过期问题

```bash
# 1. 获取设备Token
# 2. 等待任意时间
# 3. 再次使用同一Token连接
# 如果仍然有效，说明无过期机制
```

### 7.3 验证竞态条件

```bash
# 使用并发工具(如wrk)快速发送多个请求
wrk -t10 -c100 -d10 -s post.lua http://localhost:3001/api/groups/group_xxx/devices
# 检查结果是否有异常
```

---

## 八、总体评估

### 8.1 业务逻辑安全总结

| 类别 | 评估 | 说明 |
|------|------|------|
| 支付/计费 | ✅ 无此类功能 | 安全 |
| 套餐/配额 | ✅ 无此类功能 | 安全 |
| AI生成 | ✅ 无此类功能 | 安全 |
| 并发控制 | ⚠️ 存在潜在问题 | 需改进 |
| 事务保护 | ⚠️ 部分缺失 | 需改进 |
| Token管理 | ⚠️ 存在缺陷 | 需改进 |

### 8.2 安全评分

| 安全类别 | 评分 | 说明 |
|----------|------|------|
| 支付安全 | 100/100 | 无支付功能 |
| 配额安全 | 100/100 | 无配额功能 |
| 事务完整性 | 75/100 | 部分缺失 |
| 并发安全 | 80/100 | 存在潜在竞态 |
| Token安全 | 75/100 | 无过期机制 |
| **综合评分** | **86/100** | **B Grade** |

### 8.3 建议改进

| 项目 | 优先级 | 说明 |
|------|--------|------|
| 添加设备Token过期机制 | P2 | 防止Token持久化滥用 |
| 增强事务保护 | P3 | 关键操作添加事务 |
| 验证userId过滤有效性 | P3 | 防止数据泄露 |
| 添加Refresh Token版本控制 | P3 | 防止Token多共存 |

---

**报告生成**: Business Logic Security Auditor
**审计时间**: 2026-04-12
**报告版本**: v1.0