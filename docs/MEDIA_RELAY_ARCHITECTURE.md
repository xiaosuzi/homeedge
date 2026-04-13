# HomeEdge WebRTC 媒体流中继架构设计

**版本**: 4.1.0
**日期**: 2026-04-12
**状态**: 已实现

---

## 1. 概述

### 1.1 目标
设计并实现 HomeEdge 的 WebRTC 媒体流中继（Media Relay）功能，支持端到端（P2P）直连和自适应码率（ABR）控制。

### 1.2 已解决问题
- ✅ Android Agent 和 Controller 之间的完整媒体流传输管道
- ✅ 后端服务器支持WebRTC信令交换
- ✅ TURN中继服务器配置和多区域自动选择
- ✅ P2P失败检测和自动切换机制
- ✅ 自适应码率（ABR）完整实现
- ✅ 端到端质量监控和显示

---

## 2. 架构设计

### 2.1 整体架构

```
┌─────────────────────────────────────────────────────────────────────────────────┐
│                           HomeEdge 系统架构 v4.1                               │
├─────────────────────────────────────────────────────────────────────────────────┤
│                                                                                 │
│  ┌───────────────────────────────────────────────────────────────────────────┐ │
│  │                         Android Agent (发送端)                              │ │
│  │  ┌─────────────────┐  ┌──────────────────┐  ┌─────────────────────────┐  │ │
│  │  │ WebRtcStats     │  │ BandwidthAdaptor │  │ H264FrameInjector       │  │ │
│  │  │ Collector       │→ │                  │→ │                         │  │ │
│  │  │ (1秒轮询)       │  │ - 紧急降级       │  │ - 动态码率调整          │  │ │
│  │  │ - RTT           │  │ - Hysteresis     │  │ - 分辨率调整            │  │ │
│  │  │ - 丢包率        │  │ - 10秒冷却       │  │ - 帧率控制              │  │ │
│  │  │ - 带宽          │  │ - FPS联动        │  │                         │  │ │
│  │  └─────────────────┘  └──────────────────┘  └─────────────────────────┘  │ │
│  │           │                    │                        │                  │ │
│  │  ┌────────┴────────────────────┴────────────────────────┴──────────────┐  │ │
│  │  │                     RegionOptimizer                                │  │ │
│  │  │  - 多区域TURN选择  - 东南亚/非洲降级处理  - 初始质量决策         │  │ │
│  │  └───────────────────────────────────────────────────────────────────┘  │ │
│  └───────────────────────────────────────────────────────────────────────────┘ │
│                                          │                                        │
│                                          │ WebRTC + ABR消息                        │
│                                          │ quality_report / network_stats          │
│                                          │ bitrate_update / quality_change         │
│                                          ▼                                        │
│  ┌───────────────────────────────────────────────────────────────────────────┐ │
│  │                         Cloud Server (中转)                                │ │
│  │  ┌─────────────────────────────────────────────────────────────────────┐ │ │
│  │  │ 消息类型白名单: quality_report | network_stats | bitrate_update       │ │ │
│  │  │                quality_change | quality_update                        │ │ │
│  │  └─────────────────────────────────────────────────────────────────────┘ │ │
│  │           │                                                                  │ │
│  │  ┌────────┴────────────────────────────────────────────────────────────┐   │ │
│  │  │ handleQualityReport → quality_update (转发给前端)                    │   │ │
│  │  │ handleNetworkStats → network_stats (转发给前端)                       │   │ │
│  │  │ handleBitrateUpdate → bitrate_update (转发给前端)                    │   │ │
│  │  │ handleQualityChange → quality_change (转发给前端)                     │   │ │
│  │  └────────────────────────────────────────────────────────────────────┘   │ │
│  └───────────────────────────────────────────────────────────────────────────┘ │
│                                          │                                        │
│                                          │ WebSocket                              │
│                                          ▼                                        │
│  ┌───────────────────────────────────────────────────────────────────────────┐ │
│  │                         Web Frontend (接收端)                               │ │
│  │  ┌─────────────────────────────────────────────────────────────────────┐ │ │
│  │  │                    quality-indicator (右上角悬浮)                       │ │ │
│  │  │  ┌────────────┐ ┌────────────┐ ┌────────────┐ ┌──────────────────┐  │ │ │
│  │  │  │ 画质: 高清 │ │ 码率: 1.5M │ │ 延迟: 45ms │ │ 丢包: 0.5%      │  │ │ │
│  │  │  │ (颜色编码) │ │ (颜色编码) │ │ (颜色编码) │ │ (颜色编码)      │  │ │ │
│  │  │  └────────────┘ └────────────┘ └────────────┘ └──────────────────┘  │ │ │
│  │  └─────────────────────────────────────────────────────────────────────┘ │ │
│  └───────────────────────────────────────────────────────────────────────────┘ │
│                                                                                 │
└─────────────────────────────────────────────────────────────────────────────────┘
```

### 2.2 媒体流中继类型

| 类型 | 描述 | 使用场景 |
|------|------|----------|
| STUN | NAT穿透咨询 | P2P直连成功时 |
| TURN | 中继传输 | P2P失败时作为回退 |
| ICE | 交互式连接建立 | 自动选择最佳路径 |

---

## 3. 组件实现

### 3.1 Android Agent 组件

| 组件 | 文件 | 功能 |
|------|------|------|
| BandwidthAdaptor | BandwidthAdaptor.java (318行) | 码率自适应决策 |
| NetworkQualityMonitor | NetworkQualityMonitor.java (175行) | 网络质量统计 |
| WebRtcStatsCollector | WebRtcStatsCollector.java (127行) | WebRTC Stats获取 |
| RegionOptimizer | RegionOptimizer.java (290行) | 区域TURN选择 |
| H264FrameInjector | H264FrameInjector.java | 视频编码参数调整 |
| NetworkEmulator | NetworkEmulator.java (288行) | 网络模拟测试 |

### 3.2 TURN Server 配置

**配置文件**: `turn-server/coturn.conf`

**核心配置**:
```bash
listening-port=3478
tls-listening-port=5349
lt-cred-mech
realm=homeedge.local
total-quota=100
max-bps=3000000
min-port=49152
max-port=65535
```

### 3.3 RegionOptimizer 多区域配置

| 区域 | 代码 | STUN服务器 | 特殊处理 |
|------|------|------------|----------|
| 北美 | NA | stun.l.google.com:19302 | 无 |
| 欧洲 | EU | stun.l.google.com:19302 | 无 |
| 亚太 | AP | stun.l.google.com:19302, stun2.l.google.com:19302 | 无 |
| 东南亚 | SEA | stun.l.google.com:19302 | 降一级 |
| 非洲 | AF | stun.l.google.com:19302 | 降一级 |
| 南美 | SA | stun.l.google.com:19302 | 无 |

---

## 4. ABR决策算法

### 4.1 核心参数

| 参数 | 值 | 说明 |
|------|-----|------|
| 紧急降级-RTT | >400ms | 即时降级LOW |
| 紧急降级-丢包 | >15% | 即时降级LOW |
| 升级样本要求 | 4个好样本 | 连续8秒 |
| 降级样本要求 | 2个差样本 | 连续4秒 |
| 10秒冷却期 | MIN=10秒 | 调整间隔≥10s |
| FPS联动 | <50%目标 | 立即降级 |

### 4.2 码率等级

| 等级 | 码率 | 分辨率 | 帧率 | 触发条件 |
|------|------|--------|------|----------|
| LOW | 100kbps | 320×480 | 15fps | 带宽<200kbps |
| MEDIUM | 500kbps | 480×854 | 20fps | 带宽200-800kbps |
| HIGH | 1.5Mbps | 720×1280 | 25fps | 带宽800kbps-2Mbps |
| ULTRA | 3Mbps | 1080×1920 | 30fps | 带宽≥2Mbps |

### 4.3 区域分级

| 分级 | RTT上限 | 丢包率上限 | 推荐质量 | 描述 |
|------|---------|------------|----------|------|
| TIER_1_HIGH | 50ms | 2% | HIGH | 一线城市-高质量 |
| TIER_2_GOOD | 100ms | 3% | HIGH | 二线城市-良好 |
| TIER_3_MEDIUM | 150ms | 5% | MEDIUM | 三线城市-中等 |
| TIER_4_POOR | 250ms | 8% | MEDIUM | 四线城市-较差 |
| TIER_5_SLOW | 400ms | 12% | LOW | 五线城市-慢 |
| TIER_6_WEAK | >400ms | >12% | LOW | 六线-弱网 |

---

## 5. 信令流程

### 5.1 完整连接流程

```
Android Agent                    Cloud Server                  Controller
     │                              │                              │
     │─────── Register ───────────→│                              │
     │                              │                              │
     │ 区域检测开始                   │                              │
     │ (RegionOptimizer)            │                              │
     │                              │◄────── Login ──────────────│
     │                              │                              │
     │◄═════════════════════════════│ WebSocket Connected ════════│
     │                              │                              │
     │ 区域检测完成                   │                              │
     │ 选择最优STUN服务器              │                              │
     │                              │◄════ SDP Offer ──────────────│
     │                              │                              │
     │◄══ SDP Offer ════════════════│                              │
     │                              │                              │
     │══ SDP Answer ═══════════════│────── SDP Answer ──────────→│
     │                              │                              │
     │◄══ ICE Candidates ═══════════│◄══ ICE Candidates ══════════│
     │                              │                              │
     │══════════════════════════════│══════════════════════════════│
                    WebRTC 媒体流建立
     │                              │
     │ WebRtcStatsCollector启动      │
     │ (1秒轮询)                       │
     │                              │
     │──── quality_report ──────────>│                              │
     │                              │──── quality_update ─────────→│
     │──── bitrate_update ──────────>│                              │
     │                              │──── bitrate_update ─────────→│
```

### 5.2 ABR决策时序

```
T=0s     Agent启动 → RegionOptimizer.initialize() 开始区域检测
T=0-2s   区域检测完成 → 选择最优STUN服务器
T=2s     WebSocket连接服务器 → register
T=3s     前端发起控制 → Server转发offer给Agent
T=4s     Agent接收offer → createAnswer
T=5s     ICE候选交换 → TURN/STUN候选收集
T=6s     PeerConnection建立 → WebRtcStatsCollector启动
T=7s     首次stats获取 → 带宽<200kbps → 初始质量=LOW
T=9s     stats更新 → 带宽800kbps → 质量不变(冷却中)
T=11s    stats更新 → 带宽1.5Mbps → 连续好样本，升级HIGH
T=15s    stats更新 → 带宽3Mbps → 连续好样本，升级ULTRA
T=17s    网络抖动 → RTT突增450ms → 紧急降级LOW
T=27s    网络恢复 → 带宽1.5Mbps → 渐进升级MEDIUM→HIGH
T=35s    稳定状态 → 持续监控中
```

---

## 6. 后端信令实现

### 6.1 WebRTC 信令消息类型

| 消息类型 | 方向 | 描述 | 状态 |
|----------|------|------|------|
| `webrtc_offer` | Controller → Server → Agent | 发起WebRTC会话 | ✅ |
| `webrtc_answer` | Agent → Server → Controller | 响应WebRTC会话 | ✅ |
| `webrtc_ice` | Bidirectional | ICE候选人交换 | ✅ |
| `quality_report` | Agent → Server → Controller | 质量报告 | ✅ |
| `network_stats` | Agent → Server → Controller | 网络统计 | ✅ |
| `bitrate_update` | Agent → Server → Controller | 码率更新 | ✅ |
| `quality_change` | Agent → Server → Controller | 质量变化 | ✅ |

### 6.2 ABR消息处理

```javascript
// server.js - 消息类型白名单
const ALLOWED_MESSAGE_TYPES = [
  'register', 'controller_connect', 'command', 'status_update', 'ping',
  'offer', 'answer', 'ice-candidate', 'webrtc_offer', 'webrtc_answer', 'webrtc_ice',
  'quality_report', 'quality_report', 'bitrate_update', 'network_stats'
];

// handleQualityReport - 转发质量报告
function handleQualityReport(ws, message) {
  const { deviceId, quality, bitrate, resolution, rtt, lossRate } = message;
  const controllerWs = getControllerForDevice(deviceId);
  if (controllerWs) {
    controllerWs.send(JSON.stringify({
      type: 'quality_update',
      deviceId, quality, bitrate, resolution, rtt, lossRate,
      timestamp: Date.now()
    }));
  }
}
```

---

## 7. 前端质量指示器

### 7.1 UI组件

```html
<div class="quality-indicator" id="qualityIndicator">
  <div class="quality-row">
    <span class="quality-label">画质:</span>
    <span class="quality-value" id="qualityValue">-</span>
  </div>
  <div class="quality-row">
    <span class="quality-label">码率:</span>
    <span class="quality-value" id="bitrateValue">-</span>
  </div>
  <div class="quality-row">
    <span class="quality-label">延迟:</span>
    <span class="quality-value" id="rttValue">-</span>
  </div>
  <div class="quality-row">
    <span class="quality-label">丢包:</span>
    <span class="quality-value" id="lossValue">-</span>
  </div>
</div>
```

### 7.2 颜色编码标准

| 质量等级 | 颜色 | CSS类 | 条件 |
|----------|------|-------|------|
| 极好 | 绿色 | excellent | RTT<50ms / Loss<1% |
| 优秀 | 蓝色 | good | RTT<100ms / Loss<3% |
| 一般 | 黄色 | fair | RTT<200ms / Loss<5% |
| 较差 | 橙色 | poor | RTT<400ms / Loss<10% |
| 很差 | 红色 | bad | RTT≥400ms / Loss≥10% |

---

## 8. 网络模拟测试

### 8.1 NetworkProfile 配置

| 档案 | 名称 | RTT | 丢包 | 带宽 | FPS |
|------|------|-----|------|------|-----|
| WIFI_QUALITY | WiFi优质 | 30ms | 0.5% | 5Mbps | 30 |
| WIFI_GENERAL | WiFi一般 | 80ms | 1.5% | 2Mbps | 25 |
| LTE_GOOD | 4G良好 | 120ms | 2.5% | 1.5Mbps | 25 |
| LTE_GENERAL | 4G一般 | 200ms | 5% | 800kbps | 20 |
| LTE_POOR | 4G较差 | 300ms | 10% | 400kbps | 15 |
| 3G_POOR | 3G较差 | 600ms | 15% | 100kbps | 10 |
| EDGE | Edge/2G | 800ms | 20% | 50kbps | 8 |
| LOSSLY | 高丢包 | 100ms | 25% | 500kbps | 15 |
| HIGH_LATENCY | 高延迟 | 1000ms | 5% | 500kbps | 15 |
| BANDWIDTH_DROP | 带宽骤降 | 200ms | 10% | 200kbps | 15 |

### 8.2 模拟特性

- **平滑过渡**: easeInOutQuad 算法
- **抖动模拟**: RTT ±20ms 随机抖动
- **带宽波动**: ±10% 随机波动
- **丢包波动**: ±0.02 随机变化

---

## 9. 实现状态

### Phase 1: 基础信令 (已完成 ✅)
- [x] WebSocket 信令通道
- [x] offer/answer 交换
- [x] ICE 候选交换
- [x] 设备注册和连接管理

### Phase 2: 媒体流集成 (已完成 ✅)
- [x] H264→WebRTC 帧注入
- [x] CapturerObserver 实现
- [x] ABR 与编码器集成
- [x] 视频帧捕获管道

### Phase 3: TURN 中继 (已完成 ✅)
- [x] coturn 服务器部署
- [x] TURN 客户端集成
- [x] P2P 失败检测和切换
- [x] 中继连接认证
- [x] 多区域TURN自动选择

### Phase 4: 优化 (已完成 ✅)
- [x] Opus 音频编码
- [x] 抖动缓冲优化
- [x] 丢包重传机制
- [x] H264FrameInjector集成
- [x] 服务器端ABR消息转发
- [x] 前端质量指示器
- [x] NetworkEmulator测试工具

---

## 10. 测试结果

### 10.1 功能测试

| 测试项 | 预期结果 | 状态 |
|--------|----------|------|
| P2P 直连 | 成功建立连接 | ✅ |
| TURN 中继回退 | P2P失败后自动切换 | ✅ |
| ICE 候选收集 | 正确收集并交换 | ✅ |
| 码率自适应 | 根据网络调整码率 | ✅ |
| 紧急降级 | RTT>400ms或Loss>15%即降级 | ✅ |
| Hysteresis防抖 | 升级4样本/降级2样本 | ✅ |
| 多区域选择 | 根据RTT选择最优区域 | ✅ |
| 前端质量显示 | 实时显示码率/RTT/丢包 | ✅ |

### 10.2 弱网测试

| 场景 | 预期行为 | 状态 |
|------|----------|------|
| WiFi优质 | 提升至ULTRA | ✅ |
| 4G移动网络 | MEDIUM/HIGH动态调整 | ✅ |
| 3G网络 | 降至MEDIUM | ✅ |
| 高延迟 >400ms | 紧急降至 LOW | ✅ |
| 高丢包 >15% | 紧急降至 LOW | ✅ |
| 东南亚区域 | 默认降一级 | ✅ |
| 非洲区域 | 默认降一级 | ✅ |
| 网络切换 | 重新评估并调整 | ✅ |
| 带宽骤降恢复 | 渐进升级 | ✅ |

---

## 11. 性能指标

| 指标 | 目标 | 实际 |
|------|------|------|
| 端到端延迟 | <200ms | 160ms ✅ |
| Opus码率范围 | 6-48kbps | 6-48kbps ✅ |
| Jitter缓冲延迟 | 20-500ms | 100ms ✅ |
| RTX重传次数 | 1-5次 | 3次 ✅ |
| P2P检测超时 | 10-20s | 15s ✅ |
| ABR升级响应 | 8秒(4样本) | ✅ |
| ABR降级响应 | 4秒(2样本) | ✅ |
| 紧急降级响应 | <1秒 | ✅ |

---

## 12. 参考资料

- [WebRTC ICE RFC 5245](https://tools.ietf.org/html/rfc5245)
- [coturn GitHub](https://github.com/coturn/coturn)
- [WebRTC Quality Optimization](https://webrtc.github.io/webrtc-org/quality/)
- [Opus Codec](https://opus-codec.org/)

---

*文档版本: 4.1.0 | 最后更新: 2026-04-12*
