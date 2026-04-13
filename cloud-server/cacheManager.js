/**
 * HomeEdge Redis Cache Manager
 * Version: 1.0.0
 * Purpose: Multi-layer caching for high-performance distributed deployment
 */

const config = require('../config');
const { createClient } = require('redis');

class CacheManager {
  constructor() {
    this.client = null;
    this.isConnected = false;
    this.defaultTTL = 3600;
    this.keyPrefix = 'homeedge:cache:';
  }

  async initialize() {
    const redisConfig = config.get('redis');

    if (!redisConfig.host) {
      console.log('[Cache] Redis not configured, caching disabled');
      return false;
    }

    try {
      const redisUrl = redisConfig.password
        ? `redis://:${redisConfig.password}@${redisConfig.host}:${redisConfig.port}`
        : `redis://${redisConfig.host}:${redisConfig.port}`;

      this.client = createClient({ url: redisUrl });

      this.client.on('error', (err) => {
        console.error('[Cache] Redis error:', err.message);
        this.isConnected = false;
      });

      this.client.on('connect', () => {
        console.log('[Cache] Connected to Redis');
        this.isConnected = true;
      });

      this.client.on('reconnecting', () => {
        console.log('[Cache] Reconnecting to Redis...');
      });

      await this.client.connect();
      return true;
    } catch (error) {
      console.error('[Cache] Failed to connect to Redis:', error.message);
      return false;
    }
  }

  key(name) {
    return `${this.keyPrefix}${name}`;
  }

  async get(key) {
    if (!this.isConnected) return null;

    try {
      const data = await this.client.get(this.key(key));
      if (data) {
        try {
          return JSON.parse(data);
        } catch {
          return data;
        }
      }
      return null;
    } catch (error) {
      console.error('[Cache] Get error:', error.message);
      return null;
    }
  }

  async set(key, value, ttl = this.defaultTTL) {
    if (!this.isConnected) return false;

    try {
      const serialized = typeof value === 'string' ? value : JSON.stringify(value);
      await this.client.setEx(this.key(key), ttl, serialized);
      return true;
    } catch (error) {
      console.error('[Cache] Set error:', error.message);
      return false;
    }
  }

  async del(key) {
    if (!this.isConnected) return false;

    try {
      await this.client.del(this.key(key));
      return true;
    } catch (error) {
      console.error('[Cache] Del error:', error.message);
      return false;
    }
  }

  async exists(key) {
    if (!this.isConnected) return false;

    try {
      const result = await this.client.exists(this.key(key));
      return result === 1;
    } catch (error) {
      console.error('[Cache] Exists error:', error.message);
      return false;
    }
  }

  async mget(keys) {
    if (!this.isConnected || !keys.length) return [];

    try {
      const prefixedKeys = keys.map(k => this.key(k));
      const results = await this.client.mGet(prefixedKeys);
      return results.map(r => {
        if (r) {
          try {
            return JSON.parse(r);
          } catch {
            return r;
          }
        }
        return null;
      });
    } catch (error) {
      console.error('[Cache] MGet error:', error.message);
      return [];
    }
  }

  async mset(keyValuePairs, ttl = this.defaultTTL) {
    if (!this.isConnected || !keyValuePairs.length) return false;

    try {
      const pipeline = this.client.multi();
      for (const [key, value] of keyValuePairs) {
        const serialized = typeof value === 'string' ? value : JSON.stringify(value);
        pipeline.setEx(this.key(key), ttl, serialized);
      }
      await pipeline.exec();
      return true;
    } catch (error) {
      console.error('[Cache] MSet error:', error.message);
      return false;
    }
  }

  async incr(key) {
    if (!this.isConnected) return null;

    try {
      return await this.client.incr(this.key(key));
    } catch (error) {
      console.error('[Cache] Incr error:', error.message);
      return null;
    }
  }

  async decr(key) {
    if (!this.isConnected) return null;

    try {
      return await this.client.decr(this.key(key));
    } catch (error) {
      console.error('[Cache] Decr error:', error.message);
      return null;
    }
  }

  async expire(key, ttl) {
    if (!this.isConnected) return false;

    try {
      await this.client.expire(this.key(key), ttl);
      return true;
    } catch (error) {
      console.error('[Cache] Expire error:', error.message);
      return false;
    }
  }

  async ttl(key) {
    if (!this.isConnected) return -1;

    try {
      return await this.client.ttl(this.key(key));
    } catch (error) {
      console.error('[Cache] TTL error:', error.message);
      return -1;
    }
  }

  async flushPattern(pattern) {
    if (!this.isConnected) return 0;

    try {
      const keys = await this.client.keys(this.key(pattern));
      if (keys.length) {
        await this.client.del(keys);
      }
      return keys.length;
    } catch (error) {
      console.error('[Cache] FlushPattern error:', error.message);
      return 0;
    }
  }

  async getStats() {
    if (!this.isConnected) {
      return { connected: false };
    }

    try {
      const info = await this.client.info('memory');
      const usedMemory = info.match(/used_memory:(\d+)/)?.[1] || '0';
      const connectedClients = info.match(/connected_clients:(\d+)/)?.[1] || '0';

      return {
        connected: true,
        usedMemory: parseInt(usedMemory),
        connectedClients: parseInt(connectedClients),
        uptime: await this.client.uptime()
      };
    } catch (error) {
      return { connected: false, error: error.message };
    }
  }
}

class SessionCache {
  constructor(cacheManager) {
    this.cache = cacheManager;
    this.prefix = 'session:';
    this.defaultTTL = 86400;
  }

  async get(sessionId) {
    return this.cache.get(`${this.prefix}${sessionId}`);
  }

  async set(sessionId, sessionData, ttl = this.defaultTTL) {
    return this.cache.set(`${this.prefix}${sessionId}`, sessionData, ttl);
  }

  async del(sessionId) {
    return this.cache.del(`${this.prefix}${sessionId}`);
  }

  async refresh(sessionId, ttl = this.defaultTTL) {
    return this.cache.expire(`${this.prefix}${sessionId}`, ttl);
  }
}

class DeviceStateCache {
  constructor(cacheManager) {
    this.cache = cacheManager;
    this.prefix = 'device:state:';
    this.defaultTTL = 300;
  }

  async get(deviceId) {
    return this.cache.get(`${this.prefix}${deviceId}`);
  }

  async set(deviceId, state, ttl = this.defaultTTL) {
    return this.cache.set(`${this.prefix}${deviceId}`, state, ttl);
  }

  async del(deviceId) {
    return this.cache.del(`${this.prefix}${deviceId}`);
  }

  async updateLastSeen(deviceId) {
    const state = await this.get(deviceId);
    if (state) {
      state.lastSeen = Date.now();
      return this.set(deviceId, state);
    }
    return false;
  }

  async getMultiple(deviceIds) {
    return this.cache.mget(deviceIds.map(id => `${this.prefix}${id}`));
  }

  async setMultiple(states, ttl = this.defaultTTL) {
    const pairs = states.map(([id, state]) => [`device:state:${id}`, state]);
    return this.cache.mset(pairs, ttl);
  }
}

class UserCache {
  constructor(cacheManager) {
    this.cache = cacheManager;
    this.prefix = 'user:';
    this.defaultTTL = 1800;
  }

  async get(userId) {
    return this.cache.get(`${this.prefix}${userId}`);
  }

  async set(userId, userData, ttl = this.defaultTTL) {
    return this.cache.set(`${this.prefix}${userId}`, userData, ttl);
  }

  async del(userId) {
    return this.cache.del(`${this.prefix}${userId}`);
  }

  async refresh(userId) {
    return this.cache.expire(`${this.prefix}${userId}`, this.defaultTTL);
  }
}

class RateLimitCache {
  constructor(cacheManager) {
    this.cache = cacheManager;
    this.prefix = 'ratelimit:';
  }

  async check(identifier, limit, windowMs) {
    const key = `${this.prefix}${identifier}`;
    const current = await this.cache.incr(key);

    if (current === 1) {
      await this.cache.expire(key, Math.ceil(windowMs / 1000));
    }

    return {
      allowed: current <= limit,
      current,
      limit,
      remaining: Math.max(0, limit - current)
    };
  }

  async getStatus(identifier) {
    const key = `${this.prefix}${identifier}`;
    const ttl = await this.cache.ttl(key);
    const value = await this.cache.get(key);

    return {
      count: value ? parseInt(value) : 0,
      expiresIn: ttl
    };
  }
}

class TokenCache {
  constructor(cacheManager) {
    this.cache = cacheManager;
    this.prefix = 'token:';
    this.defaultTTL = 604800;
  }

  async get(tokenId) {
    return this.cache.get(`${this.prefix}${tokenId}`);
  }

  async set(tokenId, tokenData, ttl = this.defaultTTL) {
    return this.cache.set(`${this.prefix}${tokenId}`, tokenData, ttl);
  }

  async del(tokenId) {
    return this.cache.del(`${this.prefix}${tokenId}`);
  }

  async isRevoked(tokenId) {
    const data = await this.get(tokenId);
    return data?.revoked === true;
  }

  async revoke(tokenId) {
    const data = await this.get(tokenId);
    if (data) {
      data.revoked = true;
      return this.set(tokenId, data);
    }
    return false;
  }
}

class UsageStatsCache {
  constructor(cacheManager) {
    this.cache = cacheManager;
    this.prefix = 'stats:';
    this.defaultTTL = 3600;
  }

  async increment(deviceId, field, amount = 1) {
    const key = `${this.prefix}device:${deviceId}:${field}`;
    return this.cache.incr(key);
  }

  async getStats(deviceId, fields = ['connections', 'messages', 'bytes']) {
    const keys = fields.map(f => `${this.prefix}device:${deviceId}:${f}`);
    const values = await this.cache.mget(keys);

    const stats = {};
    fields.forEach((field, index) => {
      stats[field] = parseInt(values[index]) || 0;
    });

    return stats;
  }

  async resetStats(deviceId, fields = ['connections', 'messages', 'bytes']) {
    const keys = fields.map(f => `${this.prefix}device:${deviceId}:${f}`);
    for (const key of keys) {
      await this.cache.del(key);
    }
  }
}

class CacheManagerFacade {
  constructor() {
    this.cacheManager = new CacheManager();
    this.session = null;
    this.deviceState = null;
    this.user = null;
    this.rateLimit = null;
    this.token = null;
    this.usageStats = null;
  }

  async initialize() {
    const connected = await this.cacheManager.initialize();

    if (connected) {
      this.session = new SessionCache(this.cacheManager);
      this.deviceState = new DeviceStateCache(this.cacheManager);
      this.user = new UserCache(this.cacheManager);
      this.rateLimit = new RateLimitCache(this.cacheManager);
      this.token = new TokenCache(this.cacheManager);
      this.usageStats = new UsageStatsCache(this.cacheManager);
    }

    return connected;
  }

  async get(key) {
    return this.cacheManager.get(key);
  }

  async set(key, value, ttl) {
    return this.cacheManager.set(key, value, ttl);
  }

  async del(key) {
    return this.cacheManager.del(key);
  }

  async getStats() {
    return this.cacheManager.getStats();
  }

  async shutdown() {
    if (this.cacheManager.client) {
      await this.cacheManager.client.quit();
    }
  }
}

const cacheManagerFacade = new CacheManagerFacade();

module.exports = cacheManagerFacade;