/**
 * HomeEdge Database Sharding Manager
 * Version: 1.0.0
 * Purpose: Horizontal sharding by user ID for 100K+ users
 */

const { Pool } = require('pg');
const config = require('../config');

class ShardingManager {
  constructor() {
    this.shards = new Map();
    this.shardCount = 0;
    this.shardingKey = 'userId';
    this.isInitialized = false;
  }

  async initialize() {
    const dbConfig = config.get('databaseSharding');

    if (!dbConfig || !dbConfig.enabled) {
      console.log('[Sharding] Sharding not enabled, using single database');
      return false;
    }

    this.shardCount = dbConfig.shardCount || 4;
    this.shardingKey = dbConfig.shardingKey || 'userId';

    console.log(`[Sharding] Initializing ${this.shardCount} shards...`);

    for (let i = 0; i < this.shardCount; i++) {
      await this.createShard(i, dbConfig.shards[i]);
    }

    this.isInitialized = true;
    console.log('[Sharding] All shards initialized');
    return true;
  }

  async createShard(shardIndex, shardConfig) {
    try {
      const pool = new Pool({
        host: shardConfig.host,
        port: shardConfig.port || 5432,
        database: shardConfig.database || `homeedge_shard_${shardIndex}`,
        user: shardConfig.user || shardConfig.username,
        password: shardConfig.password,
        max: shardConfig.poolSize || 20,
        min: shardConfig.poolMin || 5,
        idleTimeoutMillis: 30000,
        connectionTimeoutMillis: 5000
      });

      const client = await pool.connect();
      await client.query('SELECT 1');
      client.release();

      this.shards.set(shardIndex, {
        pool,
        host: shardConfig.host,
        database: shardConfig.database,
        shardIndex,
        stats: {
          totalConnections: 0,
          activeConnections: 0,
          queriesExecuted: 0
        }
      });

      console.log(`[Sharding] Shard ${shardIndex} connected to ${shardConfig.host}`);
      return true;
    } catch (error) {
      console.error(`[Sharding] Failed to create shard ${shardIndex}:`, error.message);
      return false;
    }
  }

  getShardIndex(shardingKey) {
    if (typeof shardingKey === 'string') {
      let hash = 0;
      for (let i = 0; i < shardingKey.length; i++) {
        hash = ((hash << 5) - hash) + shardingKey.charCodeAt(i);
        hash = hash & hash;
      }
      return Math.abs(hash) % this.shardCount;
    }

    const numericKey = parseInt(shardingKey, 10);
    if (!isNaN(numericKey)) {
      return numericKey % this.shardCount;
    }

    return 0;
  }

  getShardForKey(key) {
    if (!this.isInitialized) {
      return null;
    }

    const shardIndex = this.getShardIndex(key);
    return this.shards.get(shardIndex);
  }

  async query(shardingKey, queryText, params = []) {
    const shard = this.getShardForKey(shardingKey);

    if (!shard) {
      throw new Error('Sharding not initialized or invalid sharding key');
    }

    shard.stats.queriesExecuted++;

    try {
      const result = await shard.pool.query(queryText, params);
      return {
        ...result,
        shardIndex: shard.shardIndex
      };
    } catch (error) {
      console.error(`[Sharding] Query error on shard ${shard.shardIndex}:`, error.message);
      throw error;
    }
  }

  async transaction(shardingKey, callback) {
    const shard = this.getShardForKey(shardingKey);

    if (!shard) {
      throw new Error('Sharding not initialized or invalid sharding key');
    }

    const client = await shard.pool.connect();

    try {
      await client.query('BEGIN');
      const result = await callback(client);
      await client.query('COMMIT');
      return result;
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }

  async executeOnAllShards(queryText, params = []) {
    const results = [];

    for (const [shardIndex, shard] of this.shards) {
      try {
        const result = await shard.pool.query(queryText, params);
        results.push({
          shardIndex,
          success: true,
          result
        });
      } catch (error) {
        results.push({
          shardIndex,
          success: false,
          error: error.message
        });
      }
    }

    return results;
  }

  async broadcastQuery(queryText, params = []) {
    return this.executeOnAllShards(queryText, params);
  }

  getShardStats() {
    const stats = {
      totalShards: this.shardCount,
      activeShards: this.shards.size,
      shards: []
    };

    for (const [index, shard] of this.shards) {
      stats.shards.push({
        index,
        host: shard.host,
        database: shard.database,
        queriesExecuted: shard.stats.queriesExecuted,
        poolStatus: {
          total: shard.pool.totalCount,
          idle: shard.pool.idleCount,
          waiting: shard.pool.waitingCount
        }
      });
    }

    return stats;
  }

  getShardDistribution() {
    const distribution = [];

    for (const [index, shard] of this.shards) {
      distribution.push({
        shardIndex: index,
        host: shard.host,
        queryCount: shard.stats.queriesExecuted
      });
    }

    return distribution;
  }

  async healthCheck() {
    const results = [];

    for (const [index, shard] of this.shards) {
      try {
        const client = await shard.pool.connect();
        await client.query('SELECT 1');
        client.release();
        results.push({
          shardIndex: index,
          healthy: true
        });
      } catch (error) {
        results.push({
          shardIndex: index,
          healthy: false,
          error: error.message
        });
      }
    }

    const allHealthy = results.every(r => r.healthy);

    return {
      healthy: allHealthy,
      shards: results
    };
  }

  async shutdown() {
    console.log('[Sharding] Shutting down all shards...');

    for (const [index, shard] of this.shards) {
      await shard.pool.end();
      console.log(`[Sharding] Shard ${index} closed`);
    }

    this.shards.clear();
    this.isInitialized = false;
    console.log('[Sharding] Shutdown complete');
  }
}

class ShardRouter {
  constructor(shardingManager) {
    this.shardingManager = shardingManager;
  }

  route(shardingKey) {
    return this.shardingManager.getShardForKey(shardingKey);
  }

  async executeRead(queryText, params = [], shardingKey = null) {
    if (shardingKey) {
      return this.shardingManager.query(shardingKey, queryText, params);
    }

    throw new Error('Sharding key required for routing');
  }

  async executeWrite(queryText, params = [], shardingKey = null) {
    if (shardingKey) {
      return this.shardingManager.query(shardingKey, queryText, params);
    }

    throw new Error('Sharding key required for routing');
  }

  async executeTransaction(shardingKey, callback) {
    return this.shardingManager.transaction(shardingKey, callback);
  }
}

const shardingManager = new ShardingManager();
const shardRouter = new ShardRouter(shardingManager);

module.exports = shardingManager;
module.exports.shardRouter = shardRouter;