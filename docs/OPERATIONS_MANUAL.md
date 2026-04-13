# HomeEdge 运维监控与灾难恢复手册

**版本**: 1.0.0
**日期**: 2026-04-12

---

## 1. 监控体系架构

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         HomeEdge 监控体系                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────────────────────────────────────────────────────────────────┐  │
│  │                    Metrics Collection Layer                           │  │
│  │  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐       │  │
│  │  │Prometheus│  │  Telegraf │  │  CloudWatch│  │ StatsD   │       │  │
│  │  └────┬─────┘  └────┬─────┘  └────┬─────┘  └────┬─────┘       │  │
│  │       └───────────────┴───────────────┴───────────────┘              │  │
│  └─────────────────────────────────────────────────────────────────────┘  │
│                                      │                                      │
│                                      ▼                                      │
│  ┌─────────────────────────────────────────────────────────────────────┐  │
│  │                       Time Series Database                            │  │
│  │  ┌─────────────────────────────────────────────────────────────┐   │  │
│  │  │                    InfluxDB / TimescaleDB                     │   │  │
│  │  └─────────────────────────────────────────────────────────────┘   │  │
│  └─────────────────────────────────────────────────────────────────────┘  │
│                                      │                                      │
│                                      ▼                                      │
│  ┌─────────────────────────────────────────────────────────────────────┐  │
│  │                       Visualization Layer                             │  │
│  │  ┌─────────────────────────────────────────────────────────────┐   │  │
│  │  │                        Grafana                                │   │  │
│  │  │  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐  │   │  │
│  │  │  │ ABR面板   │  │ TURN面板  │  │ 网络面板  │  │ 告警面板  │  │   │  │
│  │  │  └──────────┘  └──────────┘  └──────────┘  └──────────┘  │   │  │
│  │  └─────────────────────────────────────────────────────────────┘   │  │
│  └─────────────────────────────────────────────────────────────────────┘  │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## 2. ABR监控面板

### 2.1 核心指标

```json
{
  "dashboard": {
    "title": "HomeEdge ABR 质量监控",
    "uid": "abr-quality-panel",
    "panels": [
      {
        "title": "当前质量分布",
        "type": "piechart",
        "targets": [
          {"expr": "abr_current_quality_count", "legendFormat": "{{quality}}"}
        ]
      },
      {
        "title": "平均码率趋势",
        "type": "graph",
        "targets": [
          {"expr": "rate(abr_bitrate_bytes_total[5m]) * 8 / 1000", "legendFormat": "Mbps"}
        ]
      },
      {
        "title": "RTT分布",
        "type": "heatmap",
        "targets": [
          {"expr": "histogram_quantile(0.95, rate(abr_rtt_seconds_bucket[5m]))"}
        ]
      },
      {
        "title": "紧急降级事件",
        "type": "stat",
        "targets": [
          {"expr": "increase(abr_emergency_downgrade_total[1h])"}
        ]
      }
    ]
  }
}
```

### 2.2 告警规则

```yaml
# prometheus/abr-alerts.yml
groups:
  - name: abr_alerts
    rules:
      - alert: HighPacketLoss
        expr: abr_loss_rate > 0.1
        for: 1m
        labels:
          severity: critical
        annotations:
          summary: "High packet loss detected"
          description: "Packet loss rate is {{ $value }}%"

      - alert: HighLatency
        expr: abr_rtt_seconds > 0.4
        for: 1m
        labels:
          severity: warning
        annotations:
          summary: "High latency detected"

      - alert: QualityDowngrade
        expr: increase(abr_quality_change_total{reason="emergency"}[5m]) > 3
        for: 5m
        labels:
          severity: warning
        annotations:
          summary: "Multiple emergency downgrades detected"

      - alert: RegionOffline
        expr: turn_server_up == 0
        for: 2m
        labels:
          severity: critical
        annotations:
          summary: "TURN server in {{ $labels.region }} is down"
```

---

## 3. TURN服务器监控

### 3.1 指标定义

```javascript
// turn-metrics.js
const TURN_METRICS = {
  // 连接指标
  turn_active_connections: {
    type: 'gauge',
    description: 'Current active TURN connections',
    labels: ['region', 'server']
  },

  turn_total_connections: {
    type: 'counter',
    description: 'Total TURN connections since start',
    labels: ['region']
  },

  turn_connection_attempts: {
    type: 'counter',
    description: 'Connection attempts',
    labels: ['region', 'result']
  },

  // 带宽指标
  turn_bytes_transmitted: {
    type: 'counter',
    description: 'Total bytes transmitted',
    labels: ['region', 'direction']
  },

  turn_bandwidth_limit: {
    type: 'gauge',
    description: 'Bandwidth limit in bps',
    labels: ['region']
  },

  // 性能指标
  turn_avg_rtt: {
    type: 'gauge',
    description: 'Average RTT to clients',
    labels: ['region']
  },

  turn_relay_duration: {
    type: 'histogram',
    description: 'Duration of relay sessions'
  }
};
```

### 3.2 健康检查

```javascript
// turn-health.js
const healthCheck = {
  checkInterval: 30000,

  checks: [
    {
      name: 'turn_port_open',
      target: (region) => `turn-${region}.homeedge.com:3478`,
      expected: 'open'
    },
    {
      name: 'turn_auth_working',
      target: (region) => `turn-${region}.homeedge.com:3478`,
      test: async (target) => {
        const result = await testTurnConnection(target);
        return result.authenticated;
      }
    },
    {
      name: 'turn_bandwidth_limit',
      threshold: 0.8,
      check: (metrics) => {
        return (metrics.current_bandwidth / metrics.bandwidth_limit) < 0.8;
      }
    }
  ],

  onFailure: (check, region) => {
    console.error(`Health check failed: ${check.name} in ${region}`);
    triggerAlert('TURN_HEALTH_FAILURE', { check: check.name, region });
  }
};
```

---

## 4. 灾难恢复计划

### 4.1 恢复目标

| 指标 | 目标 | 说明 |
|------|------|------|
| RTO (恢复时间目标) | 15分钟 | 区域故障后恢复时间 |
| RPO (恢复点目标) | 5分钟 | 最大数据丢失容忍 |
| 可用性 | 99.99% | 年度目标 |

### 4.2 故障场景与响应

```yaml
# disaster_recovery.yml
scenarios:

  - name: single_turn_server_failure
    probability: high
    impact: low
    detection:
      - automated: health_check_failure
      - manual: support_ticket
    response:
      auto_failover: true
      actions:
        - remove_server_from_dns
        - redirect_traffic_to_backup
      recovery_time: 2 minutes

  - name: regional_outage
    probability: medium
    impact: high
    detection:
      - automated: region_health_check
      - manual: noc_dashboard_alert
    response:
      auto_failover: true
      actions:
        - activate_backup_region
        - update_dns_to_backup
        - notify_affected_users
      recovery_time: 15 minutes

  - name: database_failure
    probability: low
    impact: critical
    detection:
      - automated: health_check_failure
      - manual: monitoring_alert
    response:
      auto_failover: true
      actions:
        - failover_to_standby
        - verify_data_integrity
        - resume_operations
      recovery_time: 5 minutes

  - name: full_outage
    probability: very_low
    impact: critical
    detection:
      - manual: multiple_alerts
    response:
      auto_failover: false
      actions:
        - activate_all_backup_regions
        - scale_out_infrastructure
        - communicate_to_users
      recovery_time: 60 minutes
```

### 4.3 备份策略

```yaml
# backup_strategy.yml
backup:
  real_time_replication:
    - data_type: user_sessions
      destination: cross_region_replica
      rpo: 1 minute
    - data_type: abr_statistics
      destination: cross_region_replica
      rpo: 1 minute
    - data_type: quality_history
      destination: cross_region_replica
      rpo: 5 minutes

  hourly_backup:
    - data_type: user_data
      retention: 30 days
      destination: s3-standard
    - data_type: configuration
      retention: 90 days
      destination: s3-glacier

  daily_backup:
    - data_type: full_database
      retention: 365 days
      destination: s3-glacier
      encryption: AES-256

  weekly_backup:
    - data_type: audit_logs
      retention: 7 years
      destination: s3-glacier-deep-archive
```

### 4.4 故障切换流程

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         故障切换流程                                         │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  检测到故障                                                               │
│      │                                                                    │
│      ▼                                                                   │
│  ┌─────────────────┐                                                     │
│  │ 故障确认 (30秒)  │                                                     │
│  │ - 自动化验证     │                                                     │
│  │ - 影响范围评估   │                                                     │
│  └────────┬────────┘                                                     │
│           │                                                               │
│           ▼                                                               │
│  ┌─────────────────┐                                                     │
│  │ 启动应急预案     │                                                     │
│  │ - 通知相关人员  │                                                     │
│  │ - 准备切换      │                                                     │
│  └────────┬────────┘                                                     │
│           │                                                               │
│           ▼                                                               │
│  ┌─────────────────┐                                                     │
│  │ 执行切换        │                                                     │
│  │ - DNS切换       │                                                     │
│  │ - 流量切换      │                                                     │
│  │ - 服务启动      │                                                     │
│  └────────┬────────┘                                                     │
│           │                                                               │
│           ▼                                                               │
│  ┌─────────────────┐                                                     │
│  │ 验证恢复        │                                                     │
│  │ - 服务正常      │                                                     │
│  │ - 数据一致      │                                                     │
│  │ - 监控确认      │                                                     │
│  └────────┬────────┘                                                     │
│           │                                                               │
│           ▼                                                               │
│       恢复完成                                                            │
│       (RTO计时停止)                                                       │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 4.5 恢复检查清单

```markdown
## 灾难恢复检查清单

### 故障前检查
- [ ] 监控系统正常运行
- [ ] 告警规则已配置
- [ ] 备份已验证可恢复
- [ ] DNS故障转移已测试
- [ ] 应急通信渠道畅通
- [ ] 恢复文档已更新

### 故障后恢复
- [ ] 故障已确认和记录
- [ ] 相关团队已通知
- [ ] 切换已执行
- [ ] 服务已恢复
- [ ] 数据完整性已验证
- [ ] 监控已恢复正常
- [ ] 用户已通知
- [ ] 事后报告已编写

### 事后分析
- [ ] 故障根本原因分析
- [ ] 恢复时间评估
- [ ] 改进措施制定
- [ ] 文档已更新
- [ ] 团队培训完成
```

---

## 5. SLA服务级别协议

### 5.1 服务级别定义

```yaml
# SLA服务级别
service_tiers:

  enterprise:
    availability: 99.99%
    monthly_downtime: 4.38 minutes
    first_byte_latency:
      p50: < 50ms
      p95: < 100ms
      p99: < 200ms
    packet_loss:
      p50: < 0.01%
      p95: < 0.1%
      p99: < 0.5%
    support:
      response_time: 15 minutes
      channels: phone, email, chat
      hours: 24/7
    compensation:
      downtime_credit: 10% per hour

  professional:
    availability: 99.9%
    monthly_downtime: 43.8 minutes
    first_byte_latency:
      p50: < 100ms
      p95: < 200ms
      p99: < 400ms
    packet_loss:
      p50: < 0.1%
      p95: < 0.5%
      p99: < 1%
    support:
      response_time: 1 hour
      channels: email, chat
      hours: business_hours
    compensation:
      downtime_credit: 5% per hour

  starter:
    availability: 99.5%
    monthly_downtime: 3.65 hours
    support:
      response_time: 4 hours
      channels: email
      hours: business_hours
```

### 5.2 监控指标收集

```javascript
// sla-metrics.js
const SlaMetrics = {
  trackAvailability(service, startTime, endTime, downtime) {
    const totalTime = endTime - startTime;
    const uptime = totalTime - downtime;
    const availability = (uptime / totalTime) * 100;

    return {
      service,
      period: { start: startTime, end: endTime },
      availability: availability.toFixed(4) + '%',
      downtime: (downtime / 1000 / 60).toFixed(2) + ' minutes',
      met_sla: availability >= 99.9
    };
  },

  trackLatency(service, measurements) {
    const sorted = measurements.sort((a, b) => a - b);
    const count = sorted.length;

    return {
      service,
      p50: sorted[Math.floor(count * 0.5)],
      p95: sorted[Math.floor(count * 0.95)],
      p99: sorted[Math.floor(count * 0.99)],
      unit: 'ms'
    };
  },

  generateReport(service, period) {
    return {
      service,
      period,
      generated_at: new Date().toISOString(),
      metrics: {
        availability: this.trackAvailability(...),
        latency: this.trackLatency(...),
        packet_loss: this.trackPacketLoss(...)
      },
      compliance: this.checkCompliance(...)
    };
  }
};
```

---

## 6. 运营手册

### 6.1 日常检查

```markdown
## 每日运营检查 (每日 09:00 UTC)

### 系统健康
- [ ] 所有TURN服务器在线
- [ ] ABR质量分布正常 (HIGH/MEDIUM > 80%)
- [ ] 告警队列清空
- [ ] 备份任务完成

### 性能指标
- [ ] 平均延迟 < 200ms
- [ ] 丢包率 < 1%
- [ ] 紧急降级事件 < 10/小时

### 客户反馈
- [ ] 无重大投诉
- [ ] 支持工单正常处理

### 报告
- [ ] 发送每日状态报告
```

### 6.2 应急联系方式

| 角色 | 电话 | 邮箱 | 响应时间 |
|------|------|------|----------|
| On-Call SRE | +1-xxx-xxx-xxxx | oncall@homeedge.com | 5分钟 |
| DevOps Lead | +1-xxx-xxx-xxxx | devops@homeedge.com | 15分钟 |
| Engineering Manager | +1-xxx-xxx-xxxx | eng@homeedge.com | 30分钟 |
| VP Engineering | +1-xxx-xxx-xxxx | vp@homeedge.com | 1小时 |

---

*文档版本: 1.0.0 | 最后更新: 2026-04-12*
