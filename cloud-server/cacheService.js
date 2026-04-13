/**
 * HomeEdge Cache Service
 * Version: 1.0.0
 * Purpose: Integrated Redis caching for devices, sessions, and user data
 */

const cacheManager = require('./cacheManager');
const metrics = require('./prometheusMetrics');

const CACHE_TYPES = {
  DEVICE_STATE: 'device_state',
  USER_SESSION: 'user_session',
  USER_PROFILE: 'user_profile',
  DEVICE_LIST: 'device_list',
  API_RESPONSE: 'api_response',
  RATE_LIMIT: 'rate_limit'
};

const DEFAULT_TTL = {
  [CACHE_TYPES.DEVICE_STATE]: 300,
  [CACHE_TYPES.USER_SESSION]: 3600,
  [CACHE_TYPES.USER_PROFILE]: 1800,
  [CACHE_TYPES.DEVICE_LIST]: 60,
  [CACHE_TYPES.API_RESPONSE]: 30,
  [CACHE_TYPES.RATE_LIMIT]: 900
};

class CacheService {
  constructor() {
    this.cache = cacheManager;
    this.isInitialized = false;
  }

  async initialize() {
    this.isInitialized = await this.cache.initialize();
    if (this.isInitialized) {
      console.log('[CacheService] Initialized successfully');
    } else {
      console.warn('[CacheService] Running without cache - performance will be degraded');
    }
    return this.isInitialized;
  }

  async getDeviceState(deviceId) {
    if (!this.isInitialized) return null;

    const cacheKey = `device:state:${deviceId}`;
    const startTime = Date.now();

    try {
      const cached = await this.cache.get(cacheKey);
      if (cached) {
        metrics.recordCacheHit(CACHE_TYPES.DEVICE_STATE);
        return cached;
      }
      metrics.recordCacheMiss(CACHE_TYPES.DEVICE_STATE);
      return null;
    } catch (error) {
      console.error('[CacheService] Get device state error:', error.message);
      return null;
    }
  }

  async setDeviceState(deviceId, state, ttl = DEFAULT_TTL[CACHE_TYPES.DEVICE_STATE]) {
    if (!this.isInitialized) return false;

    const cacheKey = `device:state:${deviceId}`;
    try {
      return await this.cache.set(cacheKey, state, ttl);
    } catch (error) {
      console.error('[CacheService] Set device state error:', error.message);
      return false;
    }
  }

  async invalidateDeviceState(deviceId) {
    if (!this.isInitialized) return false;

    const cacheKey = `device:state:${deviceId}`;
    try {
      return await this.cache.del(cacheKey);
    } catch (error) {
      console.error('[CacheService] Invalidate device state error:', error.message);
      return false;
    }
  }

  async getUserSession(userId) {
    if (!this.isInitialized) return null;

    const cacheKey = `user:session:${userId}`;
    try {
      const cached = await this.cache.get(cacheKey);
      if (cached) {
        metrics.recordCacheHit(CACHE_TYPES.USER_SESSION);
        return cached;
      }
      metrics.recordCacheMiss(CACHE_TYPES.USER_SESSION);
      return null;
    } catch (error) {
      console.error('[CacheService] Get user session error:', error.message);
      return null;
    }
  }

  async setUserSession(userId, sessionData, ttl = DEFAULT_TTL[CACHE_TYPES.USER_SESSION]) {
    if (!this.isInitialized) return false;

    const cacheKey = `user:session:${userId}`;
    try {
      return await this.cache.set(cacheKey, sessionData, ttl);
    } catch (error) {
      console.error('[CacheService] Set user session error:', error.message);
      return false;
    }
  }

  async invalidateUserSession(userId) {
    if (!this.isInitialized) return false;

    const cacheKey = `user:session:${userId}`;
    try {
      return await this.cache.del(cacheKey);
    } catch (error) {
      console.error('[CacheService] Invalidate user session error:', error.message);
      return false;
    }
  }

  async getUserProfile(userId) {
    if (!this.isInitialized) return null;

    const cacheKey = `user:profile:${userId}`;
    try {
      const cached = await this.cache.get(cacheKey);
      if (cached) {
        metrics.recordCacheHit(CACHE_TYPES.USER_PROFILE);
        return cached;
      }
      metrics.recordCacheMiss(CACHE_TYPES.USER_PROFILE);
      return null;
    } catch (error) {
      console.error('[CacheService] Get user profile error:', error.message);
      return null;
    }
  }

  async setUserProfile(userId, profileData, ttl = DEFAULT_TTL[CACHE_TYPES.USER_PROFILE]) {
    if (!this.isInitialized) return false;

    const cacheKey = `user:profile:${userId}`;
    try {
      return await this.cache.set(cacheKey, profileData, ttl);
    } catch (error) {
      console.error('[CacheService] Set user profile error:', error.message);
      return false;
    }
  }

  async invalidateUserProfile(userId) {
    if (!this.isInitialized) return false;

    const cacheKey = `user:profile:${userId}`;
    try {
      return await this.cache.del(cacheKey);
    } catch (error) {
      console.error('[CacheService] Invalidate user profile error:', error.message);
      return false;
    }
  }

  async getDeviceList(userId) {
    if (!this.isInitialized) return null;

    const cacheKey = `user:${userId}:devices`;
    try {
      const cached = await this.cache.get(cacheKey);
      if (cached) {
        metrics.recordCacheHit(CACHE_TYPES.DEVICE_LIST);
        return cached;
      }
      metrics.recordCacheMiss(CACHE_TYPES.DEVICE_LIST);
      return null;
    } catch (error) {
      console.error('[CacheService] Get device list error:', error.message);
      return null;
    }
  }

  async setDeviceList(userId, deviceList, ttl = DEFAULT_TTL[CACHE_TYPES.DEVICE_LIST]) {
    if (!this.isInitialized) return false;

    const cacheKey = `user:${userId}:devices`;
    try {
      return await this.cache.set(cacheKey, deviceList, ttl);
    } catch (error) {
      console.error('[CacheService] Set device list error:', error.message);
      return false;
    }
  }

  async invalidateUserDeviceList(userId) {
    if (!this.isInitialized) return false;

    const cacheKey = `user:${userId}:devices`;
    try {
      return await this.cache.del(cacheKey);
    } catch (error) {
      console.error('[CacheService] Invalidate device list error:', error.message);
      return false;
    }
  }

  async getCachedApiResponse(cacheKey) {
    if (!this.isInitialized) return null;

    try {
      const cached = await this.cache.get(`api:${cacheKey}`);
      if (cached) {
        metrics.recordCacheHit(CACHE_TYPES.API_RESPONSE);
        return cached;
      }
      metrics.recordCacheMiss(CACHE_TYPES.API_RESPONSE);
      return null;
    } catch (error) {
      console.error('[CacheService] Get API response error:', error.message);
      return null;
    }
  }

  async setCachedApiResponse(cacheKey, response, ttl = DEFAULT_TTL[CACHE_TYPES.API_RESPONSE]) {
    if (!this.isInitialized) return false;

    try {
      return await this.cache.set(`api:${cacheKey}`, response, ttl);
    } catch (error) {
      console.error('[CacheService] Set API response error:', error.message);
      return false;
    }
  }

  async invalidateApiCache(pattern) {
    if (!this.isInitialized) return false;

    try {
      const count = await this.cache.flushPattern(`api:${pattern}`);
      console.log(`[CacheService] Invalidated ${count} API cache entries matching: ${pattern}`);
      return count;
    } catch (error) {
      console.error('[CacheService] Invalidate API cache error:', error.message);
      return 0;
    }
  }

  async updateDeviceLastSeen(deviceId) {
    if (!this.isInitialized) return false;

    try {
      const key = `device:lastseen:${deviceId}`;
      const now = Date.now();
      return await this.cache.set(key, { timestamp: now, deviceId }, 300);
    } catch (error) {
      console.error('[CacheService] Update device last seen error:', error.message);
      return false;
    }
  }

  async getDeviceLastSeen(deviceId) {
    if (!this.isInitialized) return null;

    try {
      const key = `device:lastseen:${deviceId}`;
      return await this.cache.get(key);
    } catch (error) {
      console.error('[CacheService] Get device last seen error:', error.message);
      return null;
    }
  }

  async incrementApiCounter(endpoint, windowSeconds = 60) {
    if (!this.isInitialized) return null;

    try {
      const key = `counter:api:${endpoint}:${Math.floor(Date.now() / (windowSeconds * 1000))}`;
      const count = await this.cache.incr(key);
      if (count === 1) {
        await this.cache.expire(key, windowSeconds * 2);
      }
      return count;
    } catch (error) {
      console.error('[CacheService] Increment API counter error:', error.message);
      return null;
    }
  }

  async getStats() {
    if (!this.isInitialized) {
      return { connected: false, mode: 'disabled' };
    }

    try {
      const stats = await this.cache.getStats();
      return {
        connected: true,
        ...stats
      };
    } catch (error) {
      console.error('[CacheService] Get stats error:', error.message);
      return { connected: false, error: error.message };
    }
  }

  async healthCheck() {
    if (!this.isInitialized) {
      return {
        healthy: false,
        status: 'Cache not initialized',
        connected: false
      };
    }

    try {
      const stats = await this.getStats();
      return {
        healthy: true,
        status: 'Connected',
        connected: true,
        memoryUsed: stats.usedMemory,
        connectedClients: stats.connectedClients,
        uptime: stats.uptime
      };
    } catch (error) {
      return {
        healthy: false,
        status: error.message,
        connected: false
      };
    }
  }

  async shutdown() {
    await this.cache.shutdown();
    console.log('[CacheService] Shutdown complete');
  }
}

const cacheService = new CacheService();

module.exports = cacheService;
module.exports.CACHE_TYPES = CACHE_TYPES;
