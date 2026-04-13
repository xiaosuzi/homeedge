/**
 * HomeEdge Database Manager - Production Optimized with In-Memory Fallback
 * Version: 2.1.0
 * Features: Connection pooling, Read-write separation, Query optimization
 *           In-memory fallback for development/testing
 */

const { Pool, PoolCluster } = require('pg');
const fs = require('fs');
const path = require('path');
const config = require('./config');

class InMemoryDatabase {
  constructor() {
    this.users = new Map();
    this.devices = new Map();
    this.sessions = new Map();
    this.nextUserId = 1;
    this.nextDeviceId = 1;
  }

  async getUserByUsername(username) {
    for (const user of this.users.values()) {
      if (user.username === username) return user;
    }
    return null;
  }

  async getUserById(id) {
    return this.users.get(id) || null;
  }

  async createUser({ username, email, passwordHash, role }) {
    const id = this.nextUserId++;
    const user = {
      id,
      username,
      email,
      password_hash: passwordHash,
      role: role || 'user',
      created_at: new Date(),
      last_login: null
    };
    this.users.set(id, user);
    return user;
  }

  async updateUserLastLogin(userId) {
    const user = this.users.get(userId);
    if (user) {
      user.last_login = new Date();
    }
  }

  async healthCheck() {
    return { healthy: true, mode: 'in-memory' };
  }

  isConnected() {
    return true;
  }
}

class DatabaseManager {
  constructor() {
    this.primaryPool = null;
    this.replicaPool = null;
    this.cluster = null;
    this.isConnected = false;
    this.isMasterReplicaSetup = false;
    this.useInMemory = false;
    this.inMemoryDb = null;
    this.initPromise = null;
  }

  async ensureConnected() {
    if (this.isConnected) return true;
    if (this.initPromise) return this.initPromise;
    this.initPromise = this.connect();
    return this.initPromise;
  }

  async connect() {
    const dbConfig = config.get('db');
    const nodeEnv = config.get('nodeEnv');

    if (nodeEnv === 'development' || nodeEnv === 'test') {
      console.log('[Database] Running in development mode with in-memory database');
      this.inMemoryDb = new InMemoryDatabase();
      this.useInMemory = true;
      this.isConnected = true;
      return true;
    }

    const poolConfig = {
      host: dbConfig.host,
      port: dbConfig.port,
      database: dbConfig.database,
      user: dbConfig.user,
      password: dbConfig.password,
      max: dbConfig.poolSize || 50,
      min: dbConfig.poolMin || 10,
      idleTimeoutMillis: 30000,
      connectionTimeoutMillis: 5000,
      allowExitOnIdle: false,
      statement_timeout: 30000,
      query_timeout: 30000
    };

    try {
      this.primaryPool = new Pool(poolConfig);

      const client = await this.primaryPool.connect();
      await client.query('SELECT NOW()');
      client.release();

      this.isConnected = true;
      console.log(`[Database] Primary connected to ${dbConfig.host}:${dbConfig.port}, pool size: ${poolConfig.max}`);

      if (dbConfig.replicaHost) {
        await this.setupReplica(dbConfig);
      }

      if (nodeEnv === 'production') {
        this.startPoolHealthCheck();
      }

      return true;
    } catch (error) {
      console.error('[Database] Connection failed:', error.message);
      console.log('[Database] Falling back to in-memory database for development');
      this.inMemoryDb = new InMemoryDatabase();
      this.useInMemory = true;
      this.isConnected = true;
      return true;
    }
  }

  async setupReplica(dbConfig) {
    try {
      const replicaConfig = {
        host: dbConfig.replicaHost,
        port: dbConfig.replicaPort || dbConfig.port,
        database: dbConfig.database,
        user: dbConfig.user,
        password: dbConfig.password,
        max: Math.floor((dbConfig.poolSize || 50) / 2),
        min: Math.floor((dbConfig.poolMin || 10) / 2),
        idleTimeoutMillis: 30000,
        connectionTimeoutMillis: 5000,
        allowExitOnIdle: false
      };

      this.replicaPool = new Pool(replicaConfig);

      const client = await this.replicaPool.connect();
      await client.query('SELECT NOW()');
      client.release();

      this.isMasterReplicaSetup = true;
      console.log(`[Database] Replica connected to ${dbConfig.replicaHost}:${replicaConfig.port}`);
    } catch (error) {
      console.warn('[Database] Replica setup failed, falling back to single pool:', error.message);
      this.replicaPool = null;
      this.isMasterReplicaSetup = false;
    }
  }

  startPoolHealthCheck() {
    setInterval(async () => {
      try {
        const primaryHealthy = await this.checkPoolHealth(this.primaryPool);
        if (!primaryHealthy) {
          console.error('[Database] Primary pool health check failed');
        }

        if (this.replicaPool) {
          const replicaHealthy = await this.checkPoolHealth(this.replicaPool);
          if (!replicaHealthy) {
            console.error('[Database] Replica pool health check failed');
          }
        }
      } catch (error) {
        console.error('[Database] Health check error:', error.message);
      }
    }, 60000);
  }

  async checkPoolHealth(pool) {
    try {
      const client = await pool.connect();
      await client.query('SELECT 1');
      client.release();
      return true;
    } catch {
      return false;
    }
  }

  async disconnect() {
    if (this.primaryPool) {
      await this.primaryPool.end();
    }
    if (this.replicaPool) {
      await this.replicaPool.end();
    }
    this.isConnected = false;
    console.log('[Database] Disconnected');
  }

  async query(text, params, options = {}) {
    if (!this.isConnected) {
      throw new Error('Database not connected');
    }

    if (this.useInMemory) {
      throw new Error('In-memory database does not support raw queries');
    }

    const { useReplica = false, transaction = false } = options;
    const pool = useReplica && this.replicaPool ? this.replicaPool : this.primaryPool;

    const start = Date.now();
    try {
      const result = await pool.query(text, params);
      const duration = Date.now() - start;

      if (config.get('nodeEnv') === 'development' || config.get('db').logQueries) {
        console.log('[Database] Query executed', {
          text: text.substring(0, 100),
          duration: `${duration}ms`,
          rows: result.rowCount,
          pool: useReplica ? 'replica' : 'primary'
        });
      }

      return result;
    } catch (error) {
      console.error('[Database] Query error:', error.message);
      throw error;
    }
  }

  async transaction(callback) {
    if (this.useInMemory) {
      return await callback();
    }

    const client = await this.primaryPool.connect();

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

  async getConnection() {
    if (this.useInMemory) {
      return this.inMemoryDb;
    }
    return this.primaryPool.connect();
  }

  async transactionWithRetry(callback, maxRetries = 3) {
    if (this.useInMemory) {
      return await callback();
    }

    let retries = 0;

    while (retries < maxRetries) {
      try {
        return await this.transaction(callback);
      } catch (error) {
        if (error.code === '40001' && retries < maxRetries - 1) {
          retries++;
          console.log(`[Database] Transaction deadlock, retry ${retries}/${maxRetries}`);
          await new Promise(resolve => setTimeout(resolve, 100 * retries));
          continue;
        }
        throw error;
      }
    }
  }

  getPoolStatus() {
    if (this.useInMemory) {
      return { mode: 'in-memory' };
    }
    return {
      primary: {
        total: this.primaryPool.totalCount,
        idle: this.primaryPool.idleCount,
        waiting: this.primaryPool.waitingCount
      },
      replica: this.replicaPool ? {
        total: this.replicaPool.totalCount,
        idle: this.replicaPool.idleCount,
        waiting: this.replicaPool.waitingCount
      } : null
    };
  }

  async executeBatch(queries) {
    if (this.useInMemory) {
      return queries.map(() => ({ rowCount: 0 }));
    }

    const client = await this.primaryPool.connect();

    try {
      await client.query('BEGIN');

      const results = [];
      for (const { text, params } of queries) {
        const result = await client.query(text, params);
        results.push(result);
      }

      await client.query('COMMIT');
      return results;
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }

  async healthCheck() {
    if (this.useInMemory) {
      return this.inMemoryDb.healthCheck();
    }

    try {
      const result = await this.query('SELECT 1 as health');
      return {
        healthy: true,
        responseTime: Date.now(),
        poolStatus: this.getPoolStatus()
      };
    } catch (error) {
      return {
        healthy: false,
        error: error.message,
        poolStatus: this.getPoolStatus()
      };
    }
  }

  async getUserByUsername(username) {
    await this.ensureConnected();
    if (this.useInMemory) {
      return this.inMemoryDb.getUserByUsername(username);
    }
    const result = await this.query(
      'SELECT * FROM users WHERE username = $1',
      [username]
    );
    return result.rows[0] || null;
  }

  async getUserById(id) {
    await this.ensureConnected();
    if (this.useInMemory) {
      return this.inMemoryDb.getUserById(id);
    }
    const result = await this.query(
      'SELECT * FROM users WHERE id = $1',
      [id]
    );
    return result.rows[0] || null;
  }

  async createUser({ username, email, passwordHash, role }) {
    await this.ensureConnected();
    if (this.useInMemory) {
      return this.inMemoryDb.createUser({ username, email, passwordHash, role });
    }
    const result = await this.query(
      `INSERT INTO users (username, email, password_hash, role, created_at)
       VALUES ($1, $2, $3, $4, NOW())
       RETURNING *`,
      [username, email, passwordHash, role || 'user']
    );
    return result.rows[0];
  }

  async updateUserLastLogin(userId) {
    await this.ensureConnected();
    if (this.useInMemory) {
      return this.inMemoryDb.updateUserLastLogin(userId);
    }
    await this.query(
      'UPDATE users SET last_login = NOW() WHERE id = $1',
      [userId]
    );
  }
}

class ReadReplicaRouter {
  constructor(database) {
    this.db = database;
    this.routeRules = new Map();

    this.registerDefaultRoutes();
  }

  registerDefaultRoutes() {
    this.routeRules.set('SELECT', 'replica');
    this.routeRules.set('INSERT', 'primary');
    this.routeRules.set('UPDATE', 'primary');
    this.routeRules.set('DELETE', 'primary');
  }

  getRoute(sql) {
    const trimmed = sql.trim().toUpperCase();
    for (const [keyword, route] of this.routeRules) {
      if (trimmed.startsWith(keyword)) {
        return route;
      }
    }
    return 'primary';
  }

  async execute(sql, params) {
    const route = this.getRoute(sql);
    const useReplica = route === 'replica' && this.db.isMasterReplicaSetup;
    return this.db.query(sql, params, { useReplica });
  }
}

const database = new DatabaseManager();
const replicaRouter = new ReadReplicaRouter(database);

module.exports = database;
module.exports.replicaRouter = replicaRouter;
