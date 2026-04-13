const fs = require('fs');
const path = require('path');

class Config {
  constructor() {
    this.env = process.env.NODE_ENV || 'development';
    this.config = this.loadConfig();
  }

  loadConfig() {
    const defaults = {
      nodeEnv: 'development',
      port: 3001,
      httpsPort: 3002,
      enableHttps: false,
      corsOrigin: '*',
      corsCredentials: true,
      logLevel: 'info',
      deviceTokenExpiryDays: 7,
      maxDevicesPerUser: 100,
      maxGroupsPerUser: 50,
      rateLimitWindowMs: 900000,
      rateLimitMaxRequests: 100,
      jwtSecret: 'default-secret-change-in-production',
      jwtExpiresIn: '7d',
      enableMetrics: true,
      metricsPort: 9090,
      stunServer: 'stun:stun.l.google.com:19302',
      enableBackup: true,
      backupIntervalHours: 24,
      poolSize: 50,
      poolMin: 10,
      redisCacheTTL: 3600,
      enableClusterMode: false,
      instanceId: 'single',
      isLeader: true
    };

    const envConfig = {};

    if (fs.existsSync('.env')) {
      const envFile = fs.readFileSync('.env', 'utf8');
      envFile.split('\n').forEach(line => {
        const [key, value] = line.split('=').map(s => s.trim());
        if (key && value) {
          envConfig[key] = this.parseEnvValue(value);
        }
      });
    }

    return {
      ...defaults,
      ...envConfig,
      nodeEnv: envConfig.NODE_ENV || defaults.nodeEnv,
      port: parseInt(envConfig.PORT) || defaults.port,
      httpsPort: parseInt(envConfig.HTTPS_PORT) || defaults.httpsPort,
      enableHttps: envConfig.ENABLE_HTTPS === 'true',
      sslKeyPath: envConfig.SSL_KEY_PATH,
      sslCertPath: envConfig.SSL_CERT_PATH,
      db: {
        host: envConfig.DB_HOST || 'localhost',
        port: parseInt(envConfig.DB_PORT) || 5432,
        database: envConfig.DB_NAME || 'homeedge',
        user: envConfig.DB_USER || 'homeedge',
        password: envConfig.DB_PASSWORD || '',
        dialect: 'postgres',
        logging: false,
        poolSize: parseInt(envConfig.DB_POOL_SIZE) || defaults.poolSize,
        poolMin: parseInt(envConfig.DB_POOL_MIN) || defaults.poolMin,
        replicaHost: envConfig.DB_REPLICA_HOST || null,
        replicaPort: parseInt(envConfig.DB_REPLICA_PORT) || 5432,
        logQueries: envConfig.DB_LOG_QUERIES === 'true'
      },
      redis: {
        host: envConfig.REDIS_HOST || 'localhost',
        port: parseInt(envConfig.REDIS_PORT) || 6379,
        password: envConfig.REDIS_PASSWORD || null,
        db: parseInt(envConfig.REDIS_DB) || 0,
        cacheTTL: parseInt(envConfig.REDIS_CACHE_TTL) || defaults.redisCacheTTL,
        retryDelayMs: parseInt(envConfig.REDIS_RETRY_DELAY_MS) || 100,
        maxRetries: parseInt(envConfig.REDIS_MAX_RETRIES) || 3
      },
      security: {
        jwtSecret: envConfig.JWT_SECRET || defaults.jwtSecret,
        jwtExpiresIn: envConfig.JWT_EXPIRES_IN || defaults.jwtExpiresIn,
        apiKeyHeader: envConfig.API_KEY_HEADER || 'x-api-key',
        bcryptRounds: parseInt(envConfig.BCRYPT_ROUNDS) || 12
      },
      cors: {
        origin: envConfig.CORS_ORIGIN || defaults.corsOrigin,
        credentials: envConfig.CORS_CREDENTIALS !== 'false'
      },
      rateLimit: {
        windowMs: parseInt(envConfig.RATE_LIMIT_WINDOW_MS) || defaults.rateLimitWindowMs,
        maxRequests: parseInt(envConfig.RATE_LIMIT_MAX_REQUESTS) || defaults.rateLimitMaxRequests
      },
      logging: {
        level: envConfig.LOG_LEVEL || defaults.logLevel,
        logFilePath: envConfig.LOG_FILE_PATH || defaults.logFilePath,
        errorLogFilePath: envConfig.ERROR_LOG_FILE_PATH || defaults.errorLogFilePath
      },
      monitoring: {
        enable: envConfig.ENABLE_METRICS !== 'false',
        port: parseInt(envConfig.METRICS_PORT) || defaults.metricsPort
      },
      devices: {
        tokenExpiryDays: parseInt(envConfig.DEVICE_TOKEN_EXPIRY_DAYS) || defaults.deviceTokenExpiryDays,
        maxPerUser: parseInt(envConfig.MAX_DEVICES_PER_USER) || defaults.maxDevicesPerUser,
        maxGroups: parseInt(envConfig.MAX_GROUPS_PER_USER) || defaults.maxGroupsPerUser
      },
      webrtc: {
        stunServer: envConfig.STUN_SERVER || defaults.stunServer,
        turnServer: envConfig.TURN_SERVER || null,
        turnUsername: envConfig.TURN_USERNAME || null,
        turnPassword: envConfig.TURN_PASSWORD || null
      },
      backup: {
        enable: envConfig.ENABLE_BACKUP !== 'false',
        intervalHours: parseInt(envConfig.BACKUP_INTERVAL_HOURS) || defaults.backupIntervalHours,
        path: envConfig.BACKUP_PATH || defaults.backupPath
      },
      cluster: {
        enabled: envConfig.ENABLE_CLUSTER_MODE === 'true',
        instanceId: envConfig.INSTANCE_ID || defaults.instanceId,
        isLeader: envConfig.IS_LEADER === 'true',
        sessionTimeout: parseInt(envConfig.CLUSTER_SESSION_TIMEOUT) || 30000,
        heartbeatInterval: parseInt(envConfig.CLUSTER_HEARTBEAT_INTERVAL) || 10000
      }
    };
  }

  parseEnvValue(value) {
    if (value === 'true') return true;
    if (value === 'false') return false;
    if (!isNaN(value) && value !== '') return Number(value);
    return value;
  }

  isProduction() {
    return this.config.nodeEnv === 'production';
  }

  isDevelopment() {
    return this.config.nodeEnv === 'development';
  }

  isClusterMode() {
    return this.config.cluster.enabled;
  }

  isLeader() {
    return this.config.cluster.isLeader;
  }

  get(key) {
    const keys = key.split('.');
    let value = this.config;
    for (const k of keys) {
      value = value?.[k];
    }
    return value;
  }

  getAll() {
    return { ...this.config };
  }

  validate() {
    const errors = [];

    if (this.isProduction()) {
      if (!this.config.db.password) {
        errors.push('DB_PASSWORD is required in production');
      }
      if (!this.config.security.jwtSecret || this.config.security.jwtSecret === 'default-secret-change-in-production') {
        errors.push('JWT_SECRET must be set in production');
      }
      if (!this.config.cors.origin || this.config.cors.origin === '*') {
        errors.push('CORS_ORIGIN must be set in production');
      }

      if (this.isClusterMode()) {
        if (!this.config.redis.host) {
          errors.push('REDIS_HOST is required in cluster mode');
        }
        if (this.config.db.poolSize < 20) {
          errors.push('DB_POOL_SIZE should be at least 20 for production');
        }
      }
    }

    return {
      valid: errors.length === 0,
      errors
    };
  }
}

const config = new Config();

module.exports = config;