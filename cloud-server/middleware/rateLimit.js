/**
 * HomeEdge Rate Limiting Middleware
 * SECURITY: V010 - Rate Limiting for Brute Force Protection
 *
 * Note: For production deployment with multiple instances,
 * consider using Redis-backed rate limiting for distributed
 * protection. Current implementation uses in-memory storage.
 */

const config = require('../config');

const cfg = config.getAll();
const rateLimitStore = new Map();

const REDIS_CONFIG = cfg.redis;
const USE_REDIS = REDIS_CONFIG?.host && process.env.USE_REDIS_RATE_LIMIT === 'true';

let redisClient = null;
if (USE_REDIS) {
  try {
    const redis = require('redis');
    redisClient = redis.createClient({
      socket: {
        host: REDIS_CONFIG.host,
        port: REDIS_CONFIG.port
      },
      password: REDIS_CONFIG.password
    });
    redisClient.on('error', (err) => console.error('[RateLimit] Redis error:', err));
  } catch (e) {
    console.warn('[RateLimit] Redis not available, using in-memory store');
  }
}

/**
 * Rate Limiting Configuration
 */
const RATE_LIMIT_CONFIG = {
  windowMs: cfg.rateLimit?.windowMs || 15 * 60 * 1000,
  maxRequests: cfg.rateLimit?.maxRequests || 100,

  auth: {
    windowMs: 15 * 60 * 1000,
    maxRequests: 5
  },

  api: {
    windowMs: 60 * 1000,
    maxRequests: 30
  },

  strict: {
    windowMs: 5 * 60 * 1000,
    maxRequests: 10
  }
};

/**
 * Get client identifier (IP + optional User ID)
 */
const getClientIdentifier = (req, options = {}) => {
  const ip = getClientIP(req);
  if (options.useUserId && req.user?.id) {
    return `user:${req.user.id}:${options.type || 'default'}`;
  }
  return `${ip}:${options.type || 'default'}`;
};

/**
 * Create IP-based rate limiter
 * SECURITY: V010 - Brute force protection
 */
const createRateLimiter = (options = {}) => {
  const { windowMs, maxRequests } = { ...RATE_LIMIT_CONFIG, ...options };

  return async (req, res, next) => {
    const key = getClientIdentifier(req, options);
    const now = Date.now();

    if (redisClient && USE_REDIS) {
      try {
        const redisKey = `ratelimit:${key}`;
        const current = await redisClient.get(redisKey);
        const count = parseInt(current) || 0;

        if (count >= maxRequests) {
          const ttl = await redisClient.ttl(redisKey);
          console.warn(`[RateLimit] Redis: IP ${getClientIP(req)} exceeded rate limit: ${count}/${maxRequests}`);

          return res.status(429).json({
            success: false,
            error: 'Too many requests',
            code: 'RATE_LIMIT_EXCEEDED',
            retryAfter: ttl > 0 ? ttl : Math.ceil(windowMs / 1000)
          });
        }

        await redisClient.incr(redisKey);
        if (count === 0) {
          await redisClient.expire(redisKey, Math.ceil(windowMs / 1000));
        }

        res.set({
          'X-RateLimit-Limit': maxRequests,
          'X-RateLimit-Remaining': Math.max(0, maxRequests - count - 1),
          'X-RateLimit-Reset': now + windowMs
        });

        return next();
      } catch (e) {
        console.error('[RateLimit] Redis error, falling back to memory:', e.message);
      }
    }

    let record = rateLimitStore.get(key);

    if (!record || now - record.windowStart > windowMs) {
      record = {
        windowStart: now,
        count: 1
      };
    } else {
      record.count++;
    }

    rateLimitStore.set(key, record);

    res.set({
      'X-RateLimit-Limit': maxRequests,
      'X-RateLimit-Remaining': Math.max(0, maxRequests - record.count),
      'X-RateLimit-Reset': record.windowStart + windowMs
    });

    if (record.count > maxRequests) {
      const retryAfter = Math.ceil((record.windowStart + windowMs - now) / 1000);

      console.warn(`[RateLimit] IP ${getClientIP(req)} exceeded rate limit: ${record.count}/${maxRequests}`);

      return res.status(429).json({
        success: false,
        error: 'Too many requests',
        code: 'RATE_LIMIT_EXCEEDED',
        retryAfter: retryAfter
      });
    }

    next();
  };
};

/**
 * Auth-specific rate limiter (stricter limits for login)
 */
const authRateLimiter = createRateLimiter(RATE_LIMIT_CONFIG.auth);

/**
 * API rate limiter
 */
const apiRateLimiter = createRateLimiter(RATE_LIMIT_CONFIG.api);

/**
 * Strict rate limiter for sensitive operations
 */
const strictRateLimiter = createRateLimiter(RATE_LIMIT_CONFIG.strict);

/**
 * Get client IP address
 */
const getClientIP = (req) => {
  const forwarded = req.headers['x-forwarded-for'];
  if (forwarded) {
    return forwarded.split(',')[0].trim();
  }
  return req.ip || req.connection.remoteAddress;
};

/**
 * Clean up expired rate limit records periodically
 */
setInterval(() => {
  if (redisClient && USE_REDIS) return;

  const now = Date.now();
  const windowMs = RATE_LIMIT_CONFIG.windowMs;

  for (const [key, record] of rateLimitStore.entries()) {
    if (now - record.windowStart > windowMs) {
      rateLimitStore.delete(key);
    }
  }
}, 60000);

if (redisClient && USE_REDIS) {
  redisClient.connect().catch(e => {
    console.warn('[RateLimit] Redis connection failed:', e.message);
  });
}

module.exports = {
  createRateLimiter,
  authRateLimiter,
  apiRateLimiter,
  strictRateLimiter,
  RATE_LIMIT_CONFIG
};