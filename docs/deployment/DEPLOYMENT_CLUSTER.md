# HomeEdge Remote - 集群模式部署指南 (10万设备支持)

## 📋 概述

本文档说明如何部署支持 **10万用户 + 10万设备** 的高可用集群架构。

## 🏗️ 架构图

```
                          ┌─────────────────────────────────────────┐
                          │            Nginx Load Balancer           │
                          │         (端口 80/443 HTTPS)              │
                          └──────────────────┬────────────────────────┘
                                             │
                    ┌─────────────────────────┼─────────────────────────┐
                    │                         │                         │
                    ▼                         ▼                         ▼
          ┌─────────────────┐      ┌─────────────────┐      ┌─────────────────┐
          │ Server Primary │      │ Server Replica 1│      │ Server Replica 2│
          │  (主节点/写入)   │      │  (从节点/读取)   │      │  (从节点/读取)   │
          │  2CPU 2GB RAM   │      │  2CPU 2GB RAM   │      │  2CPU 2GB RAM   │
          └────────┬────────┘      └────────┬────────┘      └────────┬────────┘
                   │                        │                        │
         ┌─────────┴─────────┐              │                        │
         │                   │              │                        │
         ▼                   ▼              ▼                        ▼
┌─────────────────┐  ┌─────────────────┐                    ┌─────────────────┐
│  PostgreSQL     │  │  PostgreSQL     │◄───────────────────┤     Redis       │
│  Primary        │  │  Replica        │   Streaming Repl   │    Cluster      │
│  (主库/写入)     │  │  (从库/读取)    │                    │   (缓存/会话)    │
│  2CPU 2GB       │  │  2CPU 2GB       │                    │   1CPU 1GB      │
└─────────────────┘  └─────────────────┘                    └─────────────────┘
```

## 📦 部署模式

### 1. 单机模式 (开发/测试)
```bash
docker-compose up -d
```
适用于：功能测试、小规模试用 (< 100设备)

### 2. 集群模式 (生产环境)
```bash
docker-compose -f docker-compose.cluster.yml up -d
```
适用于：10万设备商用部署

## 🚀 快速部署

### 前置要求
- Docker 20.10+
- Docker Compose 2.0+
- 最低配置：8核CPU, 16GB RAM

### 步骤 1: 配置环境变量
```bash
cd cloud-server
cp .env.example .env
nano .env  # 编辑必要的配置
```

关键配置项：
```env
# 集群模式
ENABLE_CLUSTER_MODE=true
INSTANCE_ID=primary
IS_LEADER=true

# 数据库 (必须设置强密码)
DB_PASSWORD=your_very_secure_password_here

# Redis (必须设置密码)
REDIS_PASSWORD=your_redis_password_here

# JWT密钥 (必须使用强密钥)
JWT_SECRET=your_very_long_jwt_secret_key_minimum_64_characters

# 允许的域名
CORS_ORIGIN=https://your-domain.com
```

### 步骤 2: 生成SSL证书
```bash
cd ../nginx
./generate-ssl.ps1
```

### 步骤 3: 启动集群
```bash
# 启动所有服务
docker-compose -f docker-compose.cluster.yml up -d

# 查看服务状态
docker-compose -f docker-compose.cluster.yml ps

# 查看日志
docker-compose -f docker-compose.cluster.yml logs -f
```

### 步骤 4: 验证部署
```bash
# 健康检查
curl http://localhost/health

# 集群状态
curl http://localhost/api/admin/stats

# Nginx 状态
docker exec homeedge-nginx-lb nginx -v
```

## 📊 性能配置

### 10万设备推荐配置

| 组件 | CPU | 内存 | 数量 | 说明 |
|------|-----|------|------|------|
| Server | 4核 | 4GB | 3+ | 水平扩展 |
| PostgreSQL | 4核 | 4GB | 2 | 主从复制 |
| Redis | 2核 | 2GB | 3 | 哨兵/集群 |
| Nginx | 2核 | 1GB | 2 | 负载均衡 |
| **总计** | **24核** | **26GB** | - | 基础配置 |

### 20万设备推荐配置

| 组件 | CPU | 内存 | 数量 |
|------|-----|------|------|
| Server | 4核 | 4GB | 6 |
| PostgreSQL | 8核 | 8GB | 3 |
| Redis | 4核 | 4GB | 3 |
| Nginx | 4核 | 2GB | 3 |
| **总计** | **48核** | **52GB** | - |

## 🔧 运维命令

### 扩缩容
```bash
# 增加Server节点
docker-compose -f docker-compose.cluster.yml up -d --scale server-replica-1=2

# 减少Server节点
docker-compose -f docker-compose.cluster.yml up -d --scale server-replica-1=1
```

### 日志查看
```bash
# 所有服务日志
docker-compose -f docker-compose.cluster.yml logs -f

# 指定服务日志
docker-compose -f docker-compose.cluster.yml logs -f server-primary

# 最近100行
docker-compose -f docker-compose.cluster.yml logs --tail=100
```

### 数据库维护
```bash
# 连接数据库
docker exec -it homeedge-postgres-primary psql -U homeedge -d homeedge

# 备份数据库
docker exec homeedge-postgres-primary pg_dump -U homeedge homeedge > backup.sql

# 恢复数据库
cat backup.sql | docker exec -i homeedge-postgres-primary psql -U homeedge -d homeedge
```

### Redis维护
```bash
# 连接Redis
docker exec -it homeedge-redis-cluster redis-cli -a $REDIS_PASSWORD

# 查看连接数
docker exec homeedge-redis-cluster redis-cli -a $REDIS_PASSWORD INFO clients

# 清除所有缓存
docker exec homeedge-redis-cluster redis-cli -a $REDIS_PASSWORD FLUSHALL
```

### 监控
```bash
# 启动监控栈 (可选)
docker-compose -f docker-compose.cluster.yml --profile monitoring up -d

# Prometheus: http://localhost:9090
# Grafana: http://localhost:3000
```

## 🔒 安全配置

### 防火墙设置
```bash
# 仅允许80/443端口
ufw allow 80/tcp
ufw allow 443/tcp

# 禁止直接访问后端服务
ufw deny 3001/tcp
ufw deny 5432/tcp
ufw deny 6379/tcp
```

### 定期更新
```bash
# 更新Docker镜像
docker-compose -f docker-compose.cluster.yml pull

# 重启服务
docker-compose -f docker-compose.cluster.yml up -d
```

## ⚠️ 故障排除

### 服务启动失败
```bash
# 检查配置
docker-compose -f docker-compose.cluster.yml config

# 查看详细日志
docker-compose -f docker-compose.cluster.yml logs --verbose
```

### 数据库连接失败
```bash
# 检查PostgreSQL健康状态
docker-compose -f docker-compose.cluster.yml ps postgres-primary

# 重启PostgreSQL
docker-compose -f docker-compose.cluster.yml restart postgres-primary
```

### Redis连接失败
```bash
# 检查Redis状态
docker exec homeedge-redis-cluster redis-cli -a $REDIS_PASSWORD PING

# 重建Redis容器
docker-compose -f docker-compose.cluster.yml up -d --force-recreate redis-cluster
```

### Nginx 502错误
```bash
# 检查上游服务器状态
docker-compose -f docker-compose.cluster.yml ps

# 重启Nginx
docker-compose -f docker-compose.cluster.yml restart nginx-lb
```

## 📈 性能优化

### 数据库优化
```sql
-- 连接池状态
SELECT * FROM pg_stat_activity WHERE datname = 'homeedge';

-- 慢查询日志
ALTER DATABASE homeedge SET log_min_duration_statement = 1000;

-- 索引优化
CREATE INDEX idx_devices_user_id ON devices(user_id);
CREATE INDEX idx_devices_status ON devices(status);
CREATE INDEX idx_usage_stats_date ON usage_stats(date);
```

### Redis优化
```bash
# 查看内存使用
docker exec homeedge-redis-cluster redis-cli -a $REDIS_PASSWORD INFO memory

# 设置内存限制
docker exec homeedge-redis-cluster redis-cli -a $REDIS_PASSWORD CONFIG SET maxmemory 1gb
```

## 🔄 备份策略

### 自动备份脚本
```bash
#!/bin/bash
# backup.sh - 每日自动备份

DATE=$(date +%Y%m%d)
BACKUP_DIR=/backups

# 数据库备份
docker exec homeedge-postgres-primary pg_dump -U homeedge homeedge | gzip > $BACKUP_DIR/db_$DATE.sql.gz

# 保留最近30天
find $BACKUP_DIR -name "*.sql.gz" -mtime +30 -delete
```

### Cron 任务
```bash
crontab -e
# 每天凌晨3点执行备份
0 3 * * * /opt/homeedge/backup.sh >> /var/log/backup.log 2>&1
```

## 📞 支持

如遇问题，请检查：
1. Docker版本兼容性
2. 端口占用情况
3. 防火墙设置
4. 资源充足性 (内存/CPU)

---

**版本**: 5.0.0 Cluster
**更新日期**: 2026-04-12
**支持规模**: 10万-20万设备