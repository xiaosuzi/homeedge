# Global TURN Infrastructure Configuration
# HomeEdge WebRTC Media Relay - Multi-Region Deployment
# Version: 1.0.0
# Date: 2026-04-12

## 架构概览

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    Global TURN Infrastructure                                │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐              │
│  │  North America  │  │     Europe      │  │   Asia Pacific  │              │
│  │  ├─ us-east-1   │  │  ├─ eu-west-1   │  │  ├─ ap-east-1   │              │
│  │  │  (N.Virginia)│  │  │  (Ireland)   │  │  │  (Tokyo)      │              │
│  │  ├─ us-west-2   │  │  ├─ eu-central-1│  │  ├─ ap-southeast-1│             │
│  │  │  (Oregon)    │  │  │  (Frankfurt) │  │  │  (Singapore) │              │
│  │  └─ ca-central-1 │  │  └─ eu-west-2   │  │  └─ ap-south-1  │              │
│  │     (Montreal)  │  │     (London)    │  │     (Mumbai)   │              │
│  └─────────────────┘  └─────────────────┘  └─────────────────┘              │
│                                                                             │
│  ┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐              │
│  │  Greater China  │  │  South America  │  │  Middle East   │              │
│  │  ├─ cn-north-1 │  │  ├─ sa-east-1   │  │  ├─ me-south-1  │              │
│  │  │  (Beijing)   │  │  │  (São Paulo) │  │  │  (Bahrain)   │              │
│  │  ├─ cn-east-1   │  │  └─ co-central-1 │  │  └─ il-central-1│              │
│  │  │  (Shanghai)  │  │    (Bogotá)    │  │     (Tel Aviv)  │              │
│  │  └─ ap-southeast-1│ └─────────────────┘  └─────────────────┘              │
│  │     (Hong Kong) │                                                      │
│  └─────────────────┘                                                      │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

## 区域配置

### 1. 北美 (North America)

#### us-east-1 (N. Virginia) - 主区域
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=us-east-1.turn.homeedge.com
server-name=us-east-1.turn.homeedge.com
external-ip=52.55.XXX.XXX/10.0.0.0

# Performance
proc-pool-size=8
thread-pool-size=8
max-bps=10000000
bps-capacity=50000000

# Connection Limits
total-quota=500
stun-only
```

#### us-west-2 (Oregon) - 西海岸
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=us-west-2.turn.homeedge.com
server-name=us-west-2.turn.homeedge.com
external-ip=52.32.XXX.XXX/10.0.0.0

# Performance
proc-pool-size=8
thread-pool-size=8
max-bps=10000000
bps-capacity=50000000

total-quota=500
```

#### ca-central-1 (Montreal) - 加拿大
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=ca-central-1.turn.homeedge.com
server-name=ca-central-1.turn.homeedge.com
external-ip=52.60.XXX.XXX/10.0.0.0

total-quota=300
```

### 2. 欧洲 (Europe)

#### eu-west-1 (Ireland)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=eu-west-1.turn.homeedge.com
server-name=eu-west-1.turn.homeedge.com
external-ip=52.51.XXX.XXX/10.0.0.0

proc-pool-size=8
thread-pool-size=8
max-bps=10000000
bps-capacity=50000000
total-quota=500
```

#### eu-central-1 (Frankfurt)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=eu-central-1.turn.homeedge.com
server-name=eu-central-1.turn.homeedge.com
external-ip=18.184.XXX.XXX/10.0.0.0

total-quota=500
```

### 3. 亚太 (Asia Pacific)

#### ap-northeast-1 (Tokyo)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=ap-northeast-1.turn.homeedge.com
server-name=ap-northeast-1.turn.homeedge.com
external-ip=52.68.XXX.XXX/10.0.0.0

proc-pool-size=8
thread-pool-size=8
max-bps=10000000
bps-capacity=50000000
total-quota=500
```

#### ap-southeast-1 (Singapore)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=ap-southeast-1.turn.homeedge.com
server-name=ap-southeast-1.turn.homeedge.com
external-ip=52.76.XXX.XXX/10.0.0.0

total-quota=400
```

#### ap-south-1 (Mumbai)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=ap-south-1.turn.homeedge.com
server-name=ap-south-1.turn.homeedge.com
external-ip=52.66.XXX.XXX/10.0.0.0

total-quota=300
```

### 4. 中国大陆 (China)

#### cn-north-1 (北京) - 阿里云
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=cn-north-1.turn.homeedge.cn
server-name=cn-north-1.turn.homeedge.cn
external-ip=47.92.XXX.XXX

# 中国运营商STUN/TURN服务器
stun-server=stun.189.cn:3478
stun-server=stun.jsinfo.net:3478

proc-pool-size=8
thread-pool-size=8
max-bps=5000000
bps-capacity=20000000
total-quota=300
```

#### cn-east-1 (上海) - 阿里云
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=cn-east-1.turn.homeedge.cn
server-name=cn-east-1.turn.homeedge.cn
external-ip=47.100.XXX.XXX

total-quota=300
```

### 5. 南美 (South America)

#### sa-east-1 (São Paulo)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=sa-east-1.turn.homeedge.com
server-name=sa-east-1.turn.homeedge.com
external-ip=177.71.XXX.XXX/10.0.0.0

total-quota=200
```

### 6. 中东 (Middle East)

#### me-south-1 (Bahrain)
```bash
# /etc/turnserver.conf
listening-port=3478
tls-listening-port=5349
realm=me-south-1.turn.homeedge.com
server-name=me-south-1.turn.homeedge.com
external-ip=15.185.XXX.XXX/10.0.0.0

total-quota=200
```

## 动态认证配置

### 动态用户数据库
```bash
# /etc/turnserver.conf
lt-cred-mech
userdb=/var/lib/turn/turndb

# OAuth/Custom认证 (生产环境推荐)
# oauth-enabled
# mac-secret-key-file=/etc/turn_server_mac_secret.key
```

### TURN凭证API端点 (Node.js)
```javascript
// turnCredentials.js - Enhanced for Global Deployment
const express = require('express');
const router = express.Router();

const TURN_SERVERS = {
  'us-east-1': { host: 'us-east-1.turn.homeedge.com', port: 3478 },
  'us-west-2': { host: 'us-west-2.turn.homeedge.com', port: 3478 },
  'eu-west-1': { host: 'eu-west-1.turn.homeedge.com', port: 3478 },
  'eu-central-1': { host: 'eu-central-1.turn.homeedge.com', port: 3478 },
  'ap-northeast-1': { host: 'ap-northeast-1.turn.homeedge.com', port: 3478 },
  'ap-southeast-1': { host: 'ap-southeast-1.turn.homeedge.com', port: 3478 },
  'ap-south-1': { host: 'ap-south-1.turn.homeedge.com', port: 3478 },
  'cn-north-1': { host: 'cn-north-1.turn.homeedge.cn', port: 3478 },
  'cn-east-1': { host: 'cn-east-1.turn.homeedge.cn', port: 3478 },
  'sa-east-1': { host: 'sa-east-1.turn.homeedge.com', port: 3478 },
  'me-south-1': { host: 'me-south-1.turn.homeedge.com', port: 3478 },
};

function selectBestRegion(latencyMap) {
  let bestRegion = 'us-east-1';
  let minLatency = Infinity;

  for (const [region, latency] of Object.entries(latencyMap)) {
    if (latency < minLatency) {
      minLatency = latency;
      bestRegion = region;
    }
  }

  return bestRegion;
}

router.post('/api/turn/credentials', (req, res) => {
  const { deviceId, region } = req.body;

  const targetRegion = region || selectBestRegion(req.latencyMap || {});
  const server = TURN_SERVERS[targetRegion];

  const username = `${Date.now()}:${deviceId}`;
  const password = crypto.createHmac('sha1', TURN_SECRET).update(username).digest('base64');

  res.json({
    username,
    password,
    ttl: 3600,
    uris: [
      `turn:${server.host}:${server.port}?transport=udp`,
      `turn:${server.host}:${server.port}?transport=tcp`,
      `stun:${server.host}:${server.port}`
    ],
    region: targetRegion
  });
});

module.exports = router;
```

## RegionOptimizer更新配置

### Android Agent配置
```java
// RegionOptimizer.java - 全球TURN服务器配置
public enum Region {
    // ... 现有区域 ...

    // 中国大陆 - 使用本地STUN/TURN
    CHINA_TELECOM("中国电信", "CN-CT", new String[]{
        "stun:stun.189.cn:3478",
        "turn:cn-north-1.turn.homeedge.cn:3478?transport=udp",
        "turn:cn-east-1.turn.homeedge.cn:3478?transport=tcp"
    }),
    CHINA_UNICOM("中国联通", "CN-CU", new String[]{
        "stun:stun.unicom.com:3478",
        "turn:cn-north-1.turn.homeedge.cn:3478?transport=udp",
        "turn:cn-east-1.turn.homeedge.cn:3478?transport=tcp"
    }),
    CHINA_MOBILE("中国移动", "CN-CM", new String[]{
        "stun:stun.cmcc.chinamobile.com:3478",
        "turn:cn-north-1.turn.homeedge.cn:3478?transport=udp",
        "turn:cn-east-1.turn.homeedge.cn:3478?transport=tcp"
    }),

    // 印度
    INDIA_JIO("印度-Jio", "IN-JIO", new String[]{
        "stun:stun.jio.com:3478",
        "turn:ap-south-1.turn.homeedge.com:3478?transport=udp"
    }),
    INDIA_OTHERS("印度-其他", "IN-OTH", new String[]{
        "stun:stun.airtel.com:3478",
        "turn:ap-south-1.turn.homeedge.com:3478?transport=tcp"
    }),

    // 中东
    MIDDLE_EAST("中东的", "ME", new String[]{
        "stun:stun.l.google.com:19302",
        "turn:me-south-1.turn.homeedge.com:3478?transport=udp"
    }),
}
```

## Docker Compose 部署

```yaml
# docker-compose.turn-global.yml
version: '3.8'

services:
  turn-us-east-1:
    image: coturn/coturn:latest
    container_name: turn-us-east-1
    ports:
      - "3478:3478/udp"
      - "3478:3478/tcp"
      - "5349:5349/udp"
      - "5349:5349/tcp"
    environment:
      - TURN_SERVER_NAME=us-east-1.turn.homeedge.com
      - TURN_REALM=us-east-1.turn.homeedge.com
      - TURN_EXTERNAL_IP=${US_EAST_1_IP}
    volumes:
      - ./turn-data:/var/lib/turn
      - ./turn-us-east-1.conf:/etc/coturn/turnserver.conf
    restart: unless-stopped
    mem_limit: 2g
    cpus: 2

  turn-eu-west-1:
    image: coturn/coturn:latest
    container_name: turn-eu-west-1
    ports:
      - "3479:3478/udp"
      - "3479:3478/tcp"
    environment:
      - TURN_SERVER_NAME=eu-west-1.turn.homeedge.com
      - TURN_REALM=eu-west-1.turn.homeedge.com
      - TURN_EXTERNAL_IP=${EU_WEST_1_IP}
    volumes:
      - ./turn-data:/var/lib/turn
    restart: unless-stopped

  turn-ap-northeast-1:
    image: coturn/coturn:latest
    container_name: turn-ap-northeast-1
    ports:
      - "3480:3478/udp"
      - "3480:3478/tcp"
    environment:
      - TURN_SERVER_NAME=ap-northeast-1.turn.homeedge.com
      - TURN_REALM=ap-northeast-1.turn.homeedge.com
      - TURN_EXTERNAL_IP=${AP_NORTHEAST_1_IP}
    restart: unless-stopped

  # ... 其他区域类似配置 ...
```

## 监控配置

### Prometheus Metrics
```yaml
# prometheus/turn-metrics.yml
- job_name: 'turn-servers'
  static_configs:
    - targets:
        - 'us-east-1.turn.homeedge.com:3478'
        - 'us-west-2.turn.homeedge.com:3478'
        - 'eu-west-1.turn.homeedge.com:3478'
        - 'ap-northeast-1.turn.homeedge.com:3478'
        - 'ap-southeast-1.turn.homeedge.com:3478'
        - 'cn-north-1.turn.homeedge.cn:3478'
```

### Grafana Dashboard
```json
{
  "dashboard": {
    "title": "HomeEdge TURN Global",
    "panels": [
      {
        "title": "Active Connections by Region",
        "targets": [
          {"expr": "turn_active_connections"}
        ]
      },
      {
        "title": "Bandwidth Usage (Mbps)",
        "targets": [
          {"expr": "rate(turn_bytes_transmitted[5m]) * 8 / 1000000"}
        ]
      },
      {
        "title": "Connection Success Rate",
        "targets": [
          {"expr": "turn_successful_connections / turn_connection_attempts"}
        ]
      }
    ]
  }
}
```

## 成本估算 (AWS EC2)

| 区域 | 实例类型 | 数量 | 月费用 | 带宽 |
|------|----------|------|--------|------|
| us-east-1 | t3.medium | 2 | ~$50 | 10Gbps |
| us-west-2 | t3.medium | 2 | ~$50 | 10Gbps |
| eu-west-1 | t3.medium | 2 | ~$50 | 10Gbps |
| eu-central-1 | t3.medium | 2 | ~$50 | 10Gbps |
| ap-northeast-1 | t3.medium | 2 | ~$60 | 10Gbps |
| ap-southeast-1 | t3.medium | 2 | ~$60 | 10Gbps |
| ap-south-1 | t3.medium | 2 | ~$40 | 10Gbps |
| cn-north-1 | ecs.sn2ne.large | 2 | ~$150 | 5Gbps |
| cn-east-1 | ecs.sn2ne.large | 2 | ~$150 | 5Gbps |
| sa-east-1 | t3.medium | 1 | ~$25 | 5Gbps |
| me-south-1 | t3.medium | 1 | ~$25 | 5Gbps |
| **总计** | | **20** | **~$720/月** | |

## 部署检查清单

- [ ] 所有区域TURN服务器已部署
- [ ] DNS记录已配置 (turn.{region}.homeedge.com)
- [ ] SSL证书已配置 (如使用TLS)
- [ ] 防火墙规则已开放 3478/UDP, 3478/TCP
- [ ] TURN凭证API端点已测试
- [ ] RegionOptimizer已更新中国/印度区域
- [ ] 监控仪表盘已配置
- [ ] 告警规则已设置
- [ ] 负载均衡已配置 (可选)
- [ ] 灾难恢复计划已验证
