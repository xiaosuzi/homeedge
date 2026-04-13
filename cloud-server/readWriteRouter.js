/**
 * HomeEdge Read-Write Router with Health Checks and Failover
 * Version: 1.0.0
 * Features: Automatic routing, health checks, failover, lag monitoring
 */

const metrics = require('./prometheusMetrics');

const ROUTE_RULES = {
  SELECT: 'replica',
  INSERT: 'primary',
  UPDATE: 'primary',
  DELETE: 'primary',
  WITH: 'primary',
  EXPLAIN: 'primary',
  ANALYZE: 'primary'
};

class ReadWriteRouter {
  constructor(database) {
    this.db = database;
    this.replicaHealthy = true;
    this.replicaLagMs = 0;
    this.lastReplicaCheck = 0;
    this.replicaCheckInterval = 5000;
    this.maxAcceptableLag = 1000;
    this.consecutiveFailures = 0;
    this.maxConsecutiveFailures = 3;
  }

  getRoute(sql) {
    const trimmed = sql.trim().toUpperCase();
    for (const [keyword, route] of Object.entries(ROUTE_RULES)) {
      if (trimmed.startsWith(keyword)) {
        return route;
      }
    }
    return 'primary';
  }

  async checkReplicaHealth() {
    const now = Date.now();
    if (now - this.lastReplicaCheck < this.replicaCheckInterval) {
      return this.replicaHealthy;
    }

    this.lastReplicaCheck = now;

    try {
      const start = Date.now();
      await this.db.query('SELECT 1', [], { useReplica: true });
      this.replicaLagMs = Date.now() - start;
      this.replicaHealthy = true;
      this.consecutiveFailures = 0;

      metrics.recordDbQuery('health_check', 'replica', this.replicaLagMs / 1000);

      if (this.replicaLagMs > this.maxAcceptableLag) {
        console.warn(`[ReadWriteRouter] Replica lag is ${this.replicaLagMs}ms, exceeds threshold of ${this.maxAcceptableLag}ms`);
      }

      return true;
    } catch (error) {
      this.consecutiveFailures++;
      console.error(`[ReadWriteRouter] Replica health check failed (${this.consecutiveFailures}/${this.maxConsecutiveFailures}):`, error.message);

      if (this.consecutiveFailures >= this.maxConsecutiveFailures) {
        this.replicaHealthy = false;
        console.error('[ReadWriteRouter] Replica marked as unhealthy, falling back to primary');
      }

      return false;
    }
  }

  async execute(sql, params, options = {}) {
    const route = this.getRoute(sql);
    const shouldUseReplica = route === 'replica' && this.db.isMasterReplicaSetup && this.replicaHealthy;

    if (shouldUseReplica) {
      await this.checkReplicaHealth();
    }

    const useReplica = shouldUseReplica && this.replicaHealthy;
    const startTime = Date.now();

    try {
      const result = await this.db.query(sql, params, { ...options, useReplica });
      const duration = Date.now() - startTime;

      metrics.recordDbQuery(route.toLowerCase(), this.getTableName(sql), duration / 1000);

      return result;
    } catch (error) {
      if (useReplica && error.code) {
        console.warn(`[ReadWriteRouter] Replica query failed, retrying on primary:`, error.message);
        this.replicaHealthy = false;
        this.consecutiveFailures = this.maxConsecutiveFailures;

        const result = await this.db.query(sql, params, { ...options, useReplica: false });
        metrics.recordCacheMiss('read_replica');
        return result;
      }
      throw error;
    }
  }

  getTableName(sql) {
    const match = sql.match(/(?:FROM|INTO|UPDATE)\s+(\w+)/i);
    return match ? match[1] : 'unknown';
  }

  async executeParallel(queries) {
    const promises = queries.map(q => this.execute(q.text, q.params, q.options));
    return Promise.all(promises);
  }

  async executeBatch(queries, batchSize = 10) {
    const results = [];
    for (let i = 0; i < queries.length; i += batchSize) {
      const batch = queries.slice(i, i + batchSize);
      const batchResults = await Promise.all(
        batch.map(q => this.execute(q.text, q.params, q.options))
      );
      results.push(...batchResults);
    }
    return results;
  }

  getStats() {
    return {
      replicaHealthy: this.replicaHealthy,
      replicaLagMs: this.replicaLagMs,
      lastReplicaCheck: this.lastReplicaCheck,
      isMasterReplicaSetup: this.db.isMasterReplicaSetup,
      consecutiveFailures: this.consecutiveFailures
    };
  }

  isReadQuery(sql) {
    return this.getRoute(sql) === 'replica';
  }

  isWriteQuery(sql) {
    return !this.isReadQuery(sql);
  }
}

module.exports = ReadWriteRouter;
