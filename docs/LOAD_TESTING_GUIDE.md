# HomeEdge Load Testing Guide

## Overview

This document describes the comprehensive load testing strategy, scenarios, and procedures for the HomeEdge system.

## Prerequisites

1. **k6** - Load testing tool
   ```bash
   # Install k6
   winget install k6

   # Or via Chocolatey
   choco install k6
   ```

2. **Node.js** - For server and monitoring

3. **Prometheus & Grafana** - For metrics collection (optional but recommended)

## Load Testing Types

| Type | VUs | Duration | Purpose |
|------|-----|----------|---------|
| **Smoke Test** | 1-5 | 1-5 min | Verify basic functionality under minimal load |
| **Load Test** | 10-100 | 15-30 min | Normal operating conditions |
| **Stress Test** | 100-1000 | 30-60 min | Peak expected load |
| **Soak Test** | 50-500 | 2-8 hours | Prolonged steady state |
| **Spike Test** | 10 → 1000 | 10-30 min | Sudden traffic bursts |
| **Breakpoint Test** | 100-2000 | Until failure | Find system limits |

## Quick Start

### 1. Start the Server

```bash
cd d:\code\homeedge-remote\cloud-server
node server.js
```

### 2. Run Smoke Test

```bash
cd d:\code\homeedge-remote\load-tests
k6 run smoke-test.js
```

### 3. Run Load Test

```bash
k6 run scenarios.js
```

### 4. Run Stress Test

```bash
k6 run stress-test.js --env VUS=500 --env DURATION=1h
```

## Test Scenarios

### Scenario 1: Normal Load (Ramp-up)

```bash
k6 run scenarios.js --env BASE_URL=http://localhost:3001
```

**Expected Results:**
- P95 latency < 500ms
- Error rate < 1%
- System remains stable during ramp-up

### Scenario 2: Peak Load

```bash
k6 run stress-test.js --env VUS=500 --env DURATION=30m
```

**Expected Results:**
- P95 latency < 1000ms
- P99 latency < 2000ms
- Error rate < 2%
- No memory leaks after 30 minutes

### Scenario 3: Sustained Load (Soak Test)

```bash
k6 run soak-test.js --env DURATION=8h
```

**Expected Results:**
- Memory stable (no growth > 10%)
- No connection pool exhaustion
- Database slow query count stable

## Monitoring During Tests

### Prometheus Metrics

The server exposes metrics at `http://localhost:3001/api/metrics`:

```
# HELP http_request_duration_seconds Duration of HTTP requests in seconds
# TYPE http_request_duration_seconds histogram
http_request_duration_seconds_bucket{method="GET",route="/api/devices",status_code="200",le="0.1"}
http_request_duration_seconds_sum{method="GET",route="/api/devices",status_code="200"}
http_request_duration_seconds_count{method="GET",route="/api/devices",status_code="200"}

# HELP homeedge_cache_hits_total Total number of cache hits
# TYPE homeedge_cache_hits_total counter
homeedge_cache_hits_total{cache_type="device_state"}

# HELP homeedge_db_connections Database connection pool status
# TYPE homeedge_db_connections gauge
homeedge_db_connections{pool="primary",state="total"}
```

### Key Metrics to Watch

| Metric | Warning | Critical | Action |
|--------|---------|----------|--------|
| P95 Latency | > 500ms | > 1000ms | Scale horizontally |
| Error Rate | > 1% | > 5% | Check logs, scale |
| CPU Usage | > 70% | > 90% | Scale up or optimize |
| Memory Usage | > 80% | > 95% | Check for leaks |
| DB Connections | > 40 | > 48 | Increase pool or optimize queries |

### Grafana Dashboard

Import `prometheus/grafana-dashboards/homeedge-production.json` for visualization.

## Test Scripts

### scenarios.js - Standard Load Test

Comprehensive scenario-based testing with:
- 6 different user actions
- Realistic user behavior simulation
- WebSocket testing
- Batch operation testing

**Run with:**
```bash
k6 run scenarios.js
```

### stress-test.js - High Load Test

Aggressive testing with:
- 100-1000 concurrent VUs
- Mixed CRUD operations
- Batch operations under load
- Search stress testing

**Run with:**
```bash
k6 run stress-test.js --env VUS=500 --env DURATION=1h
```

### smoke-test.js - Quick Validation

Minimal test for smoke testing:
- 5 VUs
- 2 minute duration
- Basic functionality check

**Run with:**
```bash
k6 run smoke-test.js
```

## Interpreting Results

### Success Criteria

| Metric | Target | Acceptable | Failed |
|--------|--------|------------|--------|
| HTTP P95 | < 200ms | < 500ms | > 500ms |
| HTTP P99 | < 500ms | < 1000ms | > 1000ms |
| Error Rate | < 0.1% | < 1% | > 1% |
| CPU (sustained) | < 60% | < 80% | > 80% |
| Memory Growth | < 5% | < 10% | > 10% |
| DB Connection Wait | < 10 | < 50 | > 50 |

### Common Issues

#### High Latency Spikes
- **Cause**: GC pauses, connection pool exhaustion, slow queries
- **Check**: Node.js memory, DB slow queries, pool status

#### Memory Leaks
- **Cause**: Unclosed connections, accumulating caches, event listeners
- **Check**: heapUsed over time, object counts

#### Connection Pool Exhaustion
- **Cause**: Slow queries holding connections, connection leaks
- **Check**: `homeedge_db_connections{pool="primary",state="waiting"}`

#### Cache Miss Rate
- **Cause**: Cold cache, TTL too low, cache invalidation
- **Check**: `homeedge_cache_hits_total` vs `homeedge_cache_misses_total`

## Database Read-Write Separation

The system supports automatic read-write splitting:

### Configuration

```javascript
// config.js
module.exports = {
  db: {
    host: 'primary-db-host',
    replicaHost: 'replica-db-host',
    port: 5432,
    poolSize: 50,
  }
};
```

### Behavior

- **SELECT queries** → Routed to replica (if healthy)
- **INSERT/UPDATE/DELETE** → Always routed to primary
- **Replica unhealthy** → Falls back to primary automatically

### Monitoring

```bash
# Check replica lag
curl http://localhost:3001/api/monitor/db/health | jq

# View query distribution
curl http://localhost:3001/api/monitor/db/stats | jq
```

## Batch Operation Optimization

### New Batch Manager Features

The optimized `batchOperationManager.js` provides:

- **Parallel Processing**: Up to 10 concurrent operations
- **Rate Limiting**: Max 100 operations/second per batch
- **Progress Tracking**: Real-time progress via events
- **Auto-Retry**: Failed items automatically retried
- **Metrics**: Full observability via Prometheus

### Usage Example

```javascript
const batchManager = require('./batchOperationManager');
const { OPERATION_TYPES } = require('./batchOperationManager');

// Submit batch operation
const operationId = await batchManager.submitOperation(
  OPERATION_TYPES.DEVICE_BATCH_REGISTER,
  devices.map(d => ({ name: d.name, type: d.type })),
  { concurrency: 20, timeout: 60000 }
);

// Monitor progress
batchManager.on('operation:progress', (op) => {
  console.log(`Progress: ${op.progress.toFixed(2)}%`);
});

// Get result
const operation = batchManager.getOperation(operationId);
console.log(`Status: ${operation.status}`);
console.log(`Results:`, operation.result);
```

## Load Testing Runbook

### Pre-Test Checklist

- [ ] Server running and healthy
- [ ] Database connected and healthy
- [ ] Redis connected (if available)
- [ ] Monitoring dashboards accessible
- [ ] Test user credentials ready
- [ ] Baseline metrics recorded

### During Test

1. **Monitor dashboards** - Watch for anomalies
2. **Check logs** - Error patterns
3. **Note incidents** - Time and context
4. **Sample queries** - Check slow query log

### Post-Test Checklist

- [ ] Record final metrics
- [ ] Save test artifacts (logs, metrics)
- [ ] Analyze failures
- [ ] Document issues found
- [ ] Create improvement tickets

## CI/CD Integration

### GitHub Actions Example

```yaml
name: Load Test

on:
  schedule:
    - cron: '0 2 * * *'  # Run daily at 2 AM

jobs:
  load-test:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v3

      - name: Setup k6
        run: |
          sudo gpg -k
          sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69
          echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" | sudo tee /etc/apt/sources.list.d/k6.list
          sudo apt-get update
          sudo apt-get install k6

      - name: Run Load Test
        run: |
          k6 run load-tests/scenarios.js \
            --env BASE_URL=${{ secrets.STAGING_URL }} \
            --summary-export results.json

      - name: Upload Results
        uses: actions/upload-artifact@v3
        with:
          name: load-test-results
          path: results.json
```

## Contact & Support

For issues or questions about load testing:
- Check server logs: `cloud-server/logs/`
- Check Prometheus metrics: `http://localhost:9090`
- Check Grafana: `http://localhost:3000`
