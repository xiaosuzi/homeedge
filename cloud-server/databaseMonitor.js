/**
 * HomeEdge Database Performance Monitor
 * Version: 1.0.0
 * Features: pg_stat_statements integration, slow query tracking, connection pool monitoring
 */

const config = require('./config');
const metrics = require('./prometheusMetrics');

class DatabasePerformanceMonitor {
  constructor(database) {
    this.db = database;
    this.slowQueryThreshold = 100;
    this.slowQueries = [];
    this.maxSlowQueries = 100;
  }

  async initialize() {
    if (config.get('nodeEnv') === 'production') {
      await this.enablePgStatStatements();
      this.startMonitoring();
    }
  }

  async enablePgStatStatements() {
    try {
      await this.db.query(`
        CREATE EXTENSION IF NOT EXISTS pg_stat_statements;
      `);
      console.log('[DBMonitor] pg_stat_statements extension enabled');

      await this.db.query(`
        ALTER SYSTEM SET pg_stat_statements.track = 'all';
      `);
      console.log('[DBMonitor] pg_stat_statements tracking configured');
    } catch (error) {
      console.warn('[DBMonitor] Could not enable pg_stat_statements:', error.message);
    }
  }

  startMonitoring() {
    setInterval(() => {
      this.collectMetrics();
    }, 30000);
  }

  async collectMetrics() {
    try {
      await this.updateConnectionPoolMetrics();
      await this.updateQueryStatistics();
    } catch (error) {
      console.error('[DBMonitor] Error collecting metrics:', error.message);
    }
  }

  async updateConnectionPoolMetrics() {
    const status = this.db.getPoolStatus();
    if (status.mode === 'in-memory') return;

    if (status.primary) {
      metrics.setDbConnections('primary', 'total', status.primary.total);
      metrics.setDbConnections('primary', 'idle', status.primary.idle);
      metrics.setDbConnections('primary', 'waiting', status.primary.waiting);
    }

    if (status.replica) {
      metrics.setDbConnections('replica', 'total', status.replica.total);
      metrics.setDbConnections('replica', 'idle', status.replica.idle);
      metrics.setDbConnections('replica', 'waiting', status.replica.waiting);
    }
  }

  async updateQueryStatistics() {
    try {
      const result = await this.db.query(`
        SELECT query,
               calls,
               total_exec_time,
               mean_exec_time,
               max_exec_time,
               min_exec_time,
               stddev_exec_time,
               shared_blks_hit,
               shared_blks_read,
               shared_blks_written,
               local_blks_hit,
               local_blks_read,
               local_blks_written,
               temp_blks_read,
               temp_blks_written
        FROM pg_stat_statements
        WHERE calls > 0
        ORDER BY total_exec_time DESC
        LIMIT 20;
      `, [], { useReplica: false });

      if (result.rows && result.rows.length > 0) {
        console.log('[DBMonitor] Top 5 slow queries by total time:');
        result.rows.slice(0, 5).forEach((row, index) => {
          console.log(`  ${index + 1}. ${row.query.substring(0, 80)}... - calls: ${row.calls}, total: ${row.total_exec_time.toFixed(2)}ms, mean: ${row.mean_exec_time.toFixed(2)}ms`);

          if (row.mean_exec_time > this.slowQueryThreshold) {
            this.recordSlowQuery({
              query: row.query,
              calls: row.calls,
              meanExecTime: row.mean_exec_time,
              maxExecTime: row.max_exec_time,
              totalExecTime: row.total_exec_time
            });
          }
        });
      }
    } catch (error) {
      if (error.message.includes('pg_stat_statements')) {
        console.warn('[DBMonitor] pg_stat_statements not available:', error.message);
      }
    }
  }

  async getSlowQueries(limit = 10) {
    return this.slowQueries.slice(0, limit);
  }

  async getQueryStatistics(limit = 20) {
    try {
      const result = await this.db.query(`
        SELECT query,
               calls,
               total_exec_time,
               mean_exec_time,
               max_exec_time,
               min_exec_time,
               stddev_exec_time,
               rows
        FROM pg_stat_statements
        WHERE calls > 0
        ORDER BY mean_exec_time DESC
        LIMIT $1;
      `, [limit], { useReplica: false });

      return result.rows || [];
    } catch (error) {
      console.warn('[DBMonitor] Could not get query statistics:', error.message);
      return [];
    }
  }

  async resetStatistics() {
    try {
      await this.db.query('SELECT pg_stat_statements_reset();', [], { useReplica: false });
      this.slowQueries = [];
      console.log('[DBMonitor] Statistics reset');
    } catch (error) {
      console.warn('[DBMonitor] Could not reset statistics:', error.message);
    }
  }

  async getWaitStatistics() {
    try {
      const result = await this.db.query(`
        SELECT
          wait_event_type,
          wait_event,
          COUNT(*) as count,
          AVG(EXTRACT(EPOCH FROM NOW() - state_change)) as avg_duration
        FROM pg_stat_activity
        WHERE state IS NOT NULL
          AND pid != pg_backend_pid()
        GROUP BY wait_event_type, wait_event
        ORDER BY count DESC
        LIMIT 10;
      `, [], { useReplica: false });

      return result.rows || [];
    } catch (error) {
      console.warn('[DBMonitor] Could not get wait statistics:', error.message);
      return [];
    }
  }

  async getTableStatistics() {
    try {
      const result = await this.db.query(`
        SELECT
          schemaname,
          tablename,
          seq_scan,
          seq_tup_read,
          idx_scan,
          idx_tup_fetch,
          n_tup_ins,
          n_tup_upd,
          n_tup_del,
          n_live_tup,
          n_dead_tup,
          last_vacuum,
          last_autovacuum,
          last_analyze,
          last_autoanalyze
        FROM pg_stat_user_tables
        ORDER BY seq_scan DESC;
      `, [], { useReplica: false });

      return result.rows || [];
    } catch (error) {
      console.warn('[DBMonitor] Could not get table statistics:', error.message);
      return [];
    }
  }

  async getIndexStatistics() {
    try {
      const result = await this.db.query(`
        SELECT
          schemaname,
          tablename,
          indexname,
          idx_scan,
          idx_tup_read,
          idx_tup_fetch,
          idx_blks_read,
          idx_blks_hit
        FROM pg_stat_user_indexes
        ORDER BY idx_scan DESC;
      `, [], { useReplica: false });

      return result.rows || [];
    } catch (error) {
      console.warn('[DBMonitor] Could not get index statistics:', error.message);
      return [];
    }
  }

  async analyzeSlowQuery(query) {
    try {
      const explained = await this.db.query(`EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ${query}`, [], { useReplica: false });
      return explained.rows;
    } catch (error) {
      console.error('[DBMonitor] Could not analyze query:', error.message);
      return null;
    }
  }

  recordSlowQuery(slowQueryInfo) {
    this.slowQueries.unshift({
      ...slowQueryInfo,
      recordedAt: new Date().toISOString()
    });

    if (this.slowQueries.length > this.maxSlowQueries) {
      this.slowQueries.pop();
    }
  }

  setSlowQueryThreshold(ms) {
    this.slowQueryThreshold = ms;
  }

  async healthCheck() {
    const status = this.db.getPoolStatus();
    const slowQueries = await this.getSlowQueries();
    const tableStats = await this.getTableStatistics();

    const health = {
      status: 'healthy',
      poolStatus: status,
      slowQueryCount: slowQueries.length,
      recentSlowQueries: slowQueries.slice(0, 5),
      tablesNeedingVacuum: []
    };

    if (tableStats.length > 0) {
      health.tablesNeedingVacuum = tableStats
        .filter(t => t.n_dead_tup > 1000 || t.last_vacuum === null)
        .map(t => ({ table: t.tablename, deadTuples: t.n_dead_tup }));
    }

    if (status.primary?.waiting > 10) {
      health.status = 'degraded';
      health.issues = ['High connection wait count'];
    }

    if (slowQueries.length > 20) {
      health.status = 'degraded';
      health.issues = [...(health.issues || []), 'Too many slow queries'];
    }

    return health;
  }
}

const databasePerformanceMonitor = new DatabasePerformanceMonitor(null);

module.exports = databasePerformanceMonitor;
