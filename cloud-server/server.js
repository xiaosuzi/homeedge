/**
 * HomeEdge Server - Security Enhanced Version
 * SECURITY: P0 & P1 Fixes Applied
 * Version: 2.1.0
 */

const express = require('express');
const { WebSocketServer } = require('ws');
const http = require('http');
const path = require('path');
const crypto = require('crypto');
const fs = require('fs');

const config = require('./config');

if (config.isProduction()) {
  const validation = config.validate();
  if (!validation.valid) {
    console.error('[SECURITY] Production configuration errors:');
    validation.errors.forEach(e => console.error('  -', e));
    console.error('[SECURITY] Server cannot start in production mode without fixing configuration.');
    process.exit(1);
  }
}

// Security Middlewares
const { 
  authMiddleware, 
  adminMiddleware,
  generateToken,
  generateRefreshToken,
  verifyRefreshToken,
  markRefreshTokenUsed,
  hashPassword,
  comparePassword,
  verifyPasswordStrength
} = require('./middleware/auth');

const { createRateLimiter, authRateLimiter, apiRateLimiter } = require('./middleware/rateLimit');

const { 
  validateInput,
  validateDeviceId,
  validateUUID
} = require('./middleware/validation');

const { 
  corsOptions, 
  securityHeaders,
  errorHandler,
  notFoundHandler,
  requestId
} = require('./middleware/security');

// Logger
const Logger = require('./logger');
const logger = new Logger('Server');

// Database
const database = require('./database');

// Prometheus Metrics
const metrics = require('./prometheusMetrics');
const cacheService = require('./cacheService');
const databaseMonitor = require('./databaseMonitor');
const batchOperationManager = require('./batchOperationManager');
const ReadWriteRouter = require('./readWriteRouter');

// Express App
const app = express();
const server = http.createServer(app);

// WebSocket
const wss = new WebSocketServer({ server });

// Data Stores
const devices = new Map();              // deviceId -> {ws, userId, name, ...}
const controllers = new Map();          // controllerId -> {ws, userId, ...}
const deviceConnections = new Map();   // deviceId -> ws
const controllerConnections = new Map(); // controllerId -> ws
// WebRTC Signaling - Map controller to its associated device
const controllerToDevice = new Map(); // controllerId -> deviceId
const deviceSessions = new Map();      // deviceId -> {offer, answer, candidates}
// SECURITY: P2 Fixed - Add expiry to device tokens
const deviceTokens = new Map();        // deviceId -> {token, expiresAt}
const deviceKeys = new Map();          // deviceId -> key

// Configuration
const PORT = process.env.PORT || 3001;
const PING_INTERVAL = 30000;
const PING_TIMEOUT = 10000;

// SECURITY: P2 Fixed - Device token management with expiry
function setDeviceToken(deviceId, token, expiryDays = 7) {
  const expiresAt = Date.now() + (expiryDays * 24 * 60 * 60 * 1000);
  deviceTokens.set(deviceId, { token, expiresAt });
}

function clearExpiredTokens() {
  const now = Date.now();
  for (const [deviceId, data] of deviceTokens.entries()) {
    if (data.expiresAt < now) {
      deviceTokens.delete(deviceId);
      console.log(`[Server] Expired device token cleaned for: ${deviceId}`);
    }
  }
}

// Clean expired tokens every hour
setInterval(clearExpiredTokens, 60 * 60 * 1000);

// ============================================
// SECURITY: Apply Middlewares (Order matters!)
// ============================================

// 1. Request ID and Logging
app.use(requestId);

// 2. Security Headers
app.use(securityHeaders);

// 3. CORS (after security headers, before routes)
const cors = require('cors');
app.use(cors(corsOptions));

// 4. Body Parser with size limit
app.use(express.json({ limit: '1mb' }));

// 5. Static files (after CORS and body parser)
app.use(express.static(path.join(__dirname, '../web-ui')));

// 6. Web Vitals Endpoint (receives browser performance metrics)
app.post('/api/monitor/web-vitals', express.json({ limit: '1mb' }), async (req, res) => {
  try {
    const { metrics: webVitals, url, userAgent, timestamp } = req.body;

    if (!webVitals || !Array.isArray(webVitals)) {
      return res.status(400).json({ success: false, error: 'Invalid metrics data' });
    }

    for (const metric of webVitals) {
      if (metric.name === 'FCP' || metric.name === 'LCP' || metric.name === 'CLS' ||
          metric.name === 'FID' || metric.name === 'INP') {
        console.log(`[WebVitals] ${metric.name}: ${metric.value} [${metric.rating || 'N/A'}]`);
      }
    }

    console.log(`[WebVitals] Received ${webVitals.length} metrics from ${url}`);

    res.json({ success: true, received: webVitals.length });
  } catch (error) {
    console.error('[WebVitals] Error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

// 7. Prometheus Metrics Middleware
app.use((req, res, next) => {
  const startTime = Date.now();

  res.on('finish', () => {
    const duration = (Date.now() - startTime) / 1000;
    let route = req.route?.path || req.path;

    if (route === undefined || route === '') {
      route = 'unknown';
    }

    if (route.includes('/:')) {
      route = route.replace(/\/[^\/]+/g, '/:param');
    }

    metrics.recordHttpRequest(req.method, route, res.statusCode, duration);
  });

  next();
});

// 7. Prometheus Metrics Endpoint
app.get('/api/metrics', async (req, res) => {
  try {
    res.set('Content-Type', metrics.getContentType());
    res.send(await metrics.getMetrics());
  } catch (error) {
    console.error('[Metrics] Error:', error.message);
    res.status(500).send('Error collecting metrics');
  }
});

// 8. Performance Monitoring Endpoints
app.get('/api/monitor/db/stats', authMiddleware, async (req, res) => {
  try {
    const stats = await databaseMonitor.getQueryStatistics(20);
    const slowQueries = await databaseMonitor.getSlowQueries(10);
    const tableStats = await databaseMonitor.getTableStatistics();
    const indexStats = await databaseMonitor.getIndexStatistics();

    res.json({
      success: true,
      timestamp: new Date().toISOString(),
      topQueries: stats,
      slowQueries: slowQueries,
      tableStats: tableStats,
      indexStats: indexStats
    });
  } catch (error) {
    console.error('[Monitor] DB stats error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

app.get('/api/monitor/db/health', authMiddleware, async (req, res) => {
  try {
    const health = await databaseMonitor.healthCheck();
    res.json({
      success: true,
      timestamp: new Date().toISOString(),
      ...health
    });
  } catch (error) {
    console.error('[Monitor] DB health error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

app.post('/api/monitor/db/reset', adminMiddleware, async (req, res) => {
  try {
    await databaseMonitor.resetStatistics();
    res.json({ success: true, message: 'Statistics reset' });
  } catch (error) {
    console.error('[Monitor] DB reset error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

app.get('/api/monitor/cache/stats', authMiddleware, async (req, res) => {
  try {
    const stats = await cacheService.getStats();
    res.json({
      success: true,
      timestamp: new Date().toISOString(),
      cache: stats
    });
  } catch (error) {
    console.error('[Monitor] Cache stats error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

app.get('/api/monitor/cache/health', async (req, res) => {
  try {
    const health = await cacheService.healthCheck();
    res.json({
      success: true,
      timestamp: new Date().toISOString(),
      cache: health
    });
  } catch (error) {
    console.error('[Monitor] Cache health error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

app.get('/api/monitor/performance', authMiddleware, async (req, res) => {
  try {
    const poolStatus = database.getPoolStatus();
    const cacheStats = await cacheService.getStats();
    const dbHealth = await databaseMonitor.healthCheck();

    res.json({
      success: true,
      timestamp: new Date().toISOString(),
      database: {
        pool: poolStatus,
        health: dbHealth
      },
      cache: cacheStats,
      nodejs: {
        uptime: process.uptime(),
        memoryUsage: process.memoryUsage(),
        cpuUsage: process.cpuUsage()
      }
    });
  } catch (error) {
    console.error('[Monitor] Performance error:', error.message);
    res.status(500).json({ success: false, error: error.message });
  }
});

// ============================================
// PUBLIC ROUTES (No Auth Required)
// ============================================

// Health Check - Rate Limited
// SECURITY: P1 Fixed - Removed sensitive information
app.get('/api/health',
  apiRateLimiter,
  (req, res) => {
    res.json({
      success: true,
      status: 'healthy'
    });
  }
);

// Stats endpoint (simple version without crypto.randomBytes)
app.get('/api/stats', (req, res) => {
  res.json({
    success: true,
    stats: {
      devices: devices.size,
      controllers: controllers.size,
      uptime: process.uptime()
    }
  });
});

// ABR Monitoring Endpoints
app.get('/api/monitor/abr', authMiddleware, (req, res) => {
  const abrStats = {
    totalDevices: devices.size,
    qualityDistribution: {
      ULTRA: 0,
      HIGH: 0,
      MEDIUM: 0,
      LOW: 0
    },
    regionDistribution: {},
    averageRtt: 0,
    averageLossRate: 0,
    totalQualityChanges: 0
  };

  let totalRtt = 0;
  let totalLoss = 0;
  let deviceCount = 0;

  devices.forEach((device, deviceId) => {
    if (device.abrStats) {
      if (device.abrStats.currentQuality) {
        abrStats.qualityDistribution[device.abrStats.currentQuality]++;
      }
      if (device.abrStats.region) {
        abrStats.regionDistribution[device.abrStats.region] =
          (abrStats.regionDistribution[device.abrStats.region] || 0) + 1;
      }
      totalRtt += device.abrStats.rtt || 0;
      totalLoss += device.abrStats.lossRate || 0;
      deviceCount++;
    }
    abrStats.totalQualityChanges += device.abrStats.qualityChanges || 0;
  });

  if (deviceCount > 0) {
    abrStats.averageRtt = Math.round(totalRtt / deviceCount);
    abrStats.averageLossRate = (totalLoss / deviceCount * 100).toFixed(2) + '%';
  }

  res.json({
    success: true,
    timestamp: new Date().toISOString(),
    abrStats
  });
});

app.get('/api/monitor/quality', authMiddleware, (req, res) => {
  const qualityHistory = [];

  devices.forEach((device, deviceId) => {
    if (device.abrStats && device.abrStats.history) {
      qualityHistory.push({
        deviceId,
        history: device.abrStats.history.slice(-10),
        currentQuality: device.abrStats.currentQuality,
        region: device.abrStats.region
      });
    }
  });

  res.json({
    success: true,
    timestamp: new Date().toISOString(),
    qualityHistory
  });
});

app.get('/api/monitor/network', authMiddleware, (req, res) => {
  const networkStats = [];

  devices.forEach((device, deviceId) => {
    if (device.abrStats) {
      networkStats.push({
        deviceId,
        rtt: device.abrStats.rtt || 0,
        lossRate: device.abrStats.lossRate || 0,
        bandwidth: device.abrStats.bandwidth || 0,
        fps: device.abrStats.fps || 0,
        region: device.abrStats.region || 'UNKNOWN'
      });
    }
  });

  const summary = {
    totalDevices: networkStats.length,
    avgRtt: 0,
    avgLossRate: 0,
    avgBandwidth: 0,
    goodQualityRatio: 0
  };

  if (networkStats.length > 0) {
    const totals = networkStats.reduce((acc, stat) => ({
      rtt: acc.rtt + stat.rtt,
      loss: acc.loss + stat.lossRate,
      bw: acc.bw + stat.bandwidth,
      good: acc.good + (stat.lossRate < 0.05 ? 1 : 0)
    }), { rtt: 0, loss: 0, bw: 0, good: 0 });

    summary.avgRtt = Math.round(totals.rtt / networkStats.length);
    summary.avgLossRate = (totals.loss / networkStats.length * 100).toFixed(2) + '%';
    summary.avgBandwidth = Math.round(totals.bw / networkStats.length);
    summary.goodQualityRatio = ((totals.good / networkStats.length) * 100).toFixed(1) + '%';
  }

  res.json({
    success: true,
    timestamp: new Date().toISOString(),
    summary,
    devices: networkStats
  });
});

// Register (Rate Limited, with validation)
app.post('/api/auth/register',
  authRateLimiter,
  validateInput,
  async (req, res) => {
    try {
      const { username, password, email } = req.body;
      
      // Validate password strength
      const passwordCheck = verifyPasswordStrength(password);
      if (!passwordCheck.valid) {
        return res.status(400).json({
          success: false,
          error: 'Password does not meet requirements',
          details: passwordCheck.errors
        });
      }
      
      // Check if user already exists
      const existingUser = await database.getUserByUsername(username);
      if (existingUser) {
        return res.status(400).json({
          success: false,
          error: 'Username already exists'
        });
      }
      
      // Hash password
      const passwordHash = await hashPassword(password);
      
      // Create user in database - SECURITY: P0 Fixed - Role is hardcoded to 'user'
      const user = await database.createUser({
        username,
        email,
        passwordHash,
        role: 'user'  // SECURITY: P0 - Force role to 'user', not from input
      });
      
      res.status(201).json({
        success: true,
        user: { 
          id: user.id, 
          username: user.username, 
          email: user.email, 
          role: user.role 
        }
      });
    } catch (error) {
      console.error('[Auth] Registration error:', error);
      res.status(500).json({
        success: false,
        error: 'Registration failed'
      });
    }
  }
);

// Login (Rate Limited, with validation)
app.post('/api/auth/login',
  authRateLimiter,
  validateInput,
  async (req, res) => {
    try {
      const { username, password } = req.body;
      
      // SECURITY: P0 Fixed - Implement real database authentication
      // 1. Get user from database
      const user = await database.getUserByUsername(username);
      
      if (!user) {
        return res.status(401).json({
          success: false,
          error: 'Invalid credentials'
        });
      }
      
      // 2. Verify password
      const isValidPassword = await comparePassword(password, user.password_hash);
      if (!isValidPassword) {
        return res.status(401).json({
          success: false,
          error: 'Invalid credentials'
        });
      }
      
      // 3. Update last login
      await database.updateUserLastLogin(user.id);
      
      // 4. Generate token with role from database (not from input)
      const token = generateToken({
        id: user.id,
        username: user.username,
        role: user.role
      });
      
      // SECURITY: P2 - Generate both access and refresh tokens
      const refreshToken = generateRefreshToken(user);
      
      res.json({
        success: true,
        token,
        refreshToken,
        expiresIn: '1h',
        refreshExpiresIn: '7d',
        user: { 
          id: user.id, 
          username: user.username, 
          email: user.email,
          role: user.role 
        }
      });
    } catch (error) {
      console.error('[Auth] Login error:', error);
      res.status(401).json({
        success: false,
        error: 'Invalid credentials'
      });
    }
  }
);

// Refresh Token Endpoint
// SECURITY: P2 - Refresh access token using refresh token
app.post('/api/auth/refresh',
  authRateLimiter,
  async (req, res) => {
    try {
      const { refreshToken } = req.body;

      if (!refreshToken) {
        return res.status(400).json({
          success: false,
          error: 'Refresh token required'
        });
      }

      // Verify refresh token (check for reuse)
      const decoded = verifyRefreshToken(refreshToken);
      if (!decoded) {
        return res.status(401).json({
          success: false,
          error: 'Invalid or expired refresh token'
        });
      }

      // SECURITY: P2 Fixed - Mark token as used before issuing new one (token rotation)
      markRefreshTokenUsed(decoded);

      // Get user from database
      const user = await database.getUserById(decoded.userId);
      if (!user) {
        return res.status(401).json({
          success: false,
          error: 'User not found'
        });
      }

      // Generate new access token
      const newToken = generateToken({
        id: user.id,
        username: user.username,
        role: user.role
      });

      // Generate new refresh token (token rotation)
      const newRefreshToken = generateRefreshToken(user);
      
      res.json({
        success: true,
        token: newToken,
        refreshToken: newRefreshToken,
        expiresIn: '1h',
        refreshExpiresIn: '7d'
      });
    } catch (error) {
      console.error('[Auth] Refresh token error:', error);
      res.status(401).json({
        success: false,
        error: 'Invalid refresh token'
      });
    }
  }
);

// ============================================
// PROTECTED ROUTES (Auth Required)
// ============================================

// All /api/device* routes require authentication
app.use('/api/devices', authMiddleware);

// Get Devices (with ownership check)
app.get('/api/devices', (req, res) => {
  // SECURITY: V003 - Filter by user ID
  const userId = req.user.id;
  
  const deviceList = Array.from(devices.values())
    .filter(d => d.userId === userId) // SECURITY: Filter by user
    .map(d => ({
      id: d.id,
      name: d.name,
      model: d.model,
      osVersion: d.osVersion,
      status: d.status,
      lastSeen: d.lastSeen
    }));
  
  res.json({ success: true, devices: deviceList });
});

// Get Single Device (with validation and ownership)
app.get('/api/devices/:deviceId',
  validateInput,
  (req, res) => {
    const { deviceId } = req.params;
    const userId = req.user.id;
    
    // Validate device ID format
    const validation = validateDeviceId(deviceId);
    if (!validation.valid) {
      return res.status(400).json({
        success: false,
        error: validation.error
      });
    }
    
    const device = devices.get(deviceId);
    
    // SECURITY: V003 - Ownership check
    if (!device || device.userId !== userId) {
      return res.status(404).json({
        success: false,
        error: 'Device not found'
      });
    }
    
    res.json({ success: true, device });
  }
);

// Device Control (with validation)
app.post('/api/devices/:deviceId/control',
  authMiddleware,
  validateInput,
  (req, res) => {
    const { deviceId } = req.params;
    const userId = req.user.id;
    
    // Validate device ID
    const validation = validateDeviceId(deviceId);
    if (!validation.valid) {
      return res.status(400).json({
        success: false,
        error: validation.error
      });
    }
    
    const device = devices.get(deviceId);
    
    // Ownership check
    if (!device || device.userId !== userId) {
      return res.status(404).json({
        success: false,
        error: 'Device not found'
      });
    }
    
    if (device.status !== 'online') {
      return res.status(503).json({
        success: false,
        error: 'Device not online'
      });
    }
    
    res.json({ success: true, message: 'Control session initiated' });
  }
);

// Batch Device Registration (Optimized)
app.post('/api/devices/batch',
  authMiddleware,
  validateInput,
  async (req, res) => {
    const userId = req.user.id;
    const { devices } = req.body;

    if (!Array.isArray(devices) || devices.length === 0) {
      return res.status(400).json({
        success: false,
        error: 'Devices array is required'
      });
    }

    if (devices.length > 100) {
      return res.status(400).json({
        success: false,
        error: 'Maximum 100 devices per batch'
      });
    }

    const operationId = await batchOperationManager.submitOperation(
      'DEVICE_BATCH_REGISTER',
      devices.map(d => ({ ...d, userId })),
      { concurrency: 20, timeout: 60000 }
    );

    res.status(202).json({
      success: true,
      operationId,
      message: `Batch registration of ${devices.length} devices started`,
      statusUrl: `/api/devices/batch/${operationId}`
    });
  }
);

// Get Batch Operation Status
app.get('/api/devices/batch/:operationId',
  authMiddleware,
  (req, res) => {
    const { operationId } = req.params;
    const operation = batchOperationManager.getOperation(operationId);

    if (!operation) {
      return res.status(404).json({
        success: false,
        error: 'Operation not found'
      });
    }

    res.json({
      success: true,
      operation: {
        id: operation.id,
        type: operation.type,
        status: operation.status,
        progress: operation.progress,
        total: operation.total,
        processed: operation.processed,
        failed: operation.failed,
        startedAt: operation.startedAt,
        completedAt: operation.completedAt
      }
    });
  }
);

// Optimized Get Devices with Caching
app.get('/api/devices', async (req, res) => {
  const userId = req.user.id;

  const cachedDevices = await cacheService.getDeviceList(userId);
  if (cachedDevices) {
    return res.json({
      success: true,
      devices: cachedDevices,
      cached: true
    });
  }

  const deviceList = Array.from(devices.values())
    .filter(d => d.userId === userId)
    .map(d => ({
      id: d.id,
      name: d.name,
      model: d.model,
      osVersion: d.osVersion,
      status: d.status,
      lastSeen: d.lastSeen
    }));

  await cacheService.setDeviceList(userId, deviceList, 60);

  res.json({ success: true, devices: deviceList, cached: false });
});

// Optimized Get Single Device with Caching
app.get('/api/devices/:deviceId',
  validateInput,
  async (req, res) => {
    const { deviceId } = req.params;
    const userId = req.user.id;

    const validation = validateDeviceId(deviceId);
    if (!validation.valid) {
      return res.status(400).json({
        success: false,
        error: validation.error
      });
    }

    const cachedDevice = await cacheService.getDeviceState(deviceId);
    if (cachedDevice && cachedDevice.userId === userId) {
      return res.json({
        success: true,
        device: cachedDevice,
        cached: true
      });
    }

    const device = devices.get(deviceId);

    if (!device || device.userId !== userId) {
      return res.status(404).json({
        success: false,
        error: 'Device not found'
      });
    }

    await cacheService.setDeviceState(deviceId, device, 300);

    res.json({ success: true, device, cached: false });
  }
);

// ============================================
// ADMIN ROUTES (Auth + Admin Role Required)
// ============================================

app.use('/api/admin', authMiddleware, adminMiddleware);

// Admin: Get All Users (admin only)
app.get('/api/admin/users', async (req, res) => {
  // Implement with database
  res.json({ success: true, users: [] });
});

// Admin: Get All Devices (admin only)
app.get('/api/admin/devices', (req, res) => {
  const deviceList = Array.from(devices.values()).map(d => ({
    id: d.id,
    name: d.name,
    model: d.model,
    status: d.status,
    userId: d.userId
  }));
  res.json({ success: true, devices: deviceList });
});

// Admin: Get Stats (admin only)
app.get('/api/admin/stats', (req, res) => {
  res.json({
    success: true,
    stats: {
      totalDevices: devices.size,
      onlineDevices: Array.from(devices.values()).filter(d => d.status === 'online').length,
      timestamp: new Date().toISOString()
    }
  });
});

// ============================================
// WEBSOCKET HANDLERS (Security Enhanced)
// ============================================

// SECURITY: P0 Fixed - Device Registration with Authentication
function handleDeviceRegister(ws, message) {
  const { deviceId, deviceName, deviceToken } = message;
  
  // SECURITY: P0 - Validate all required fields
  if (!deviceId || !deviceToken) {
    ws.send(JSON.stringify({ 
      type: 'error', 
      error: 'Missing deviceId or deviceToken' 
    }));
    return;
  }
  
  // SECURITY: P0 - Verify device token against stored tokens
  // SECURITY: P2 Fixed - Check token expiry
  const tokenData = deviceTokens.get(deviceId);
  if (!tokenData || tokenData.expiresAt < Date.now()) {
    console.warn(`[WebSocket] Device token expired or not found for device: ${deviceId}`);
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Device token expired or invalid'
    }));
    ws.close();
    return;
  }

  if (tokenData.token !== deviceToken) {
    console.warn(`[WebSocket] Invalid device token for device: ${deviceId}`);
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Invalid device token'
    }));
    ws.close();
    return;
  }
  
  // Register device connection
  devices.set(deviceId, {
    ws,
    name: deviceName || deviceId,
    lastSeen: new Date()
  });
  
  deviceConnections.set(deviceId, ws);
  
  console.log(`[WebSocket] Device registered: ${deviceId}`);
  ws.send(JSON.stringify({ 
    type: 'registered', 
    deviceId,
    status: 'connected'
  }));
}

// SECURITY: P0 Fixed - Controller Connection with Authentication
function handleControllerConnect(ws, message) {
  const { controllerId, controllerToken } = message;
  
  // SECURITY: P0 - Validate all required fields
  if (!controllerId || !controllerToken) {
    ws.send(JSON.stringify({ 
      type: 'error', 
      error: 'Missing controllerId or controllerToken' 
    }));
    return;
  }
  
  // SECURITY: P0 - Verify controller token
  // SECURITY: P2 Fixed - Check token expiry for controllers too
  const controllerTokenData = deviceTokens.get(controllerId);
  if (!controllerTokenData || controllerTokenData.expiresAt < Date.now()) {
    console.warn(`[WebSocket] Controller token expired or invalid: ${controllerId}`);
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Controller token expired or invalid'
    }));
    ws.close();
    return;
  }

  if (controllerTokenData.token !== controllerToken) {
    console.warn(`[WebSocket] Invalid controller token: ${controllerId}`);
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Invalid controller token'
    }));
    ws.close();
    return;
  }
  
  // Register controller connection
  controllers.set(controllerId, {
    ws,
    lastSeen: new Date()
  });

  controllerConnections.set(controllerId, ws);

  // Map controller to device if provided
  if (message.targetDeviceId) {
    controllerToDevice.set(controllerId, message.targetDeviceId);
    console.log(`[WebSocket] Controller ${controllerId} mapped to device: ${message.targetDeviceId}`);
  }

  console.log(`[WebSocket] Controller connected: ${controllerId}`);
  ws.send(JSON.stringify({ 
    type: 'connected', 
    controllerId,
    status: 'connected'
  }));
}

// SECURITY: P2 - Message Type Whitelist
const ALLOWED_MESSAGE_TYPES = [
  'register', 'controller_connect', 'command', 'status_update', 'ping',
  'offer', 'answer', 'ice-candidate', 'webrtc_offer', 'webrtc_answer', 'webrtc_ice',
  'quality_change', 'quality_report', 'quality_update', 'bitrate_update', 'network_stats',
  'quality_preference'
];

// WebRTC Signaling Functions
function handleWebRtcOffer(ws, message) {
  const { targetDeviceId, sdp } = message;

  if (!targetDeviceId || !sdp) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Missing targetDeviceId or sdp'
    }));
    return;
  }

  const deviceWs = deviceConnections.get(targetDeviceId);
  if (!deviceWs || deviceWs.readyState !== 1) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Target device not connected'
    }));
    return;
  }

  // Store session info
  const session = deviceSessions.get(targetDeviceId) || {};
  session.offer = sdp;
  deviceSessions.set(targetDeviceId, session);

  // Forward offer to device
  deviceWs.send(JSON.stringify({
    type: 'offer',
    sdp: sdp,
    fromController: message.controllerId
  }));

  console.log(`[WebRTC] Offer forwarded to device: ${targetDeviceId}`);
  ws.send(JSON.stringify({
    type: 'offer_sent',
    targetDeviceId
  }));
}

function handleWebRtcAnswer(ws, message) {
  const { targetDeviceId, sdp } = message;

  if (!targetDeviceId || !sdp) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Missing targetDeviceId or sdp'
    }));
    return;
  }

  const deviceWs = deviceConnections.get(targetDeviceId);
  if (!deviceWs || deviceWs.readyState !== 1) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Target device not connected'
    }));
    return;
  }

  // Store session info
  const session = deviceSessions.get(targetDeviceId) || {};
  session.answer = sdp;
  deviceSessions.set(targetDeviceId, session);

  // Forward answer to device
  deviceWs.send(JSON.stringify({
    type: 'answer',
    sdp: sdp
  }));

  console.log(`[WebRTC] Answer forwarded to device: ${targetDeviceId}`);
  ws.send(JSON.stringify({
    type: 'answer_sent',
    targetDeviceId
  }));
}

function handleWebRtcIceCandidate(ws, message) {
  const { targetDeviceId, candidate } = message;

  if (!targetDeviceId || !candidate) {
    return;
  }

  const deviceWs = deviceConnections.get(targetDeviceId);
  if (!deviceWs || deviceWs.readyState !== 1) {
    return;
  }

  // Forward ICE candidate to device
  deviceWs.send(JSON.stringify({
    type: 'ice-candidate',
    candidate: candidate
  }));
}

function handleSignalingMessage(ws, message) {
  const { type } = message;

  // SECURITY: P2 - Validate message type against whitelist
  if (!type || !ALLOWED_MESSAGE_TYPES.includes(type)) {
    console.warn(`[WebSocket] Blocked unknown message type: ${type}`);
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Unknown message type'
    }));
    return;
  }

  // Handle WebRTC signaling messages
  switch (type) {
    case 'webrtc_offer':
      handleWebRtcOffer(ws, message);
      break;
    case 'webrtc_answer':
      handleWebRtcAnswer(ws, message);
      break;
    case 'webrtc_ice':
      handleWebRtcIceCandidate(ws, message);
      break;
    case 'offer':
      // Legacy offer handling - forward to device
      if (message.sdp) {
        const deviceWs = deviceConnections.get(message.targetDeviceId || message.deviceId);
        if (deviceWs) {
          deviceWs.send(JSON.stringify({
            type: 'offer',
            sdp: message.sdp
          }));
        }
      }
      break;
    case 'answer':
      if (message.sdp) {
        const deviceWs = deviceConnections.get(message.targetDeviceId || message.deviceId);
        if (deviceWs) {
          deviceWs.send(JSON.stringify({
            type: 'answer',
            sdp: message.sdp
          }));
        }
      }
      break;
    case 'ice-candidate':
      if (message.candidate) {
        const deviceWs = deviceConnections.get(message.targetDeviceId || message.deviceId);
        if (deviceWs) {
          deviceWs.send(JSON.stringify({
            type: 'ice-candidate',
            candidate: message.candidate
          }));
        }
      }
      break;
    case 'command':
      handleCommand(ws, message);
      break;
    case 'status_update':
      handleStatusUpdate(ws, message);
      break;
    case 'ping':
      ws.send(JSON.stringify({ type: 'pong' }));
      break;
    case 'quality_report':
      handleQualityReport(ws, message);
      break;
    case 'network_stats':
      handleNetworkStats(ws, message);
      break;
    case 'bitrate_update':
      handleBitrateUpdate(ws, message);
      break;
    case 'quality_change':
      handleQualityChange(ws, message);
      break;
    case 'quality_preference':
      handleQualityPreference(ws, message);
      break;
    default:
      console.warn(`[WebSocket] Unhandled message type: ${type}`);
  }
}

function handleCommand(ws, message) {
  // SECURITY: Validate command structure
  if (!message.deviceId || !message.command) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Invalid command format'
    }));
    return;
  }
  // Forward command to device
  const deviceWs = deviceConnections.get(message.deviceId);
  if (deviceWs && deviceWs.readyState === 1) {
    deviceWs.send(JSON.stringify({
      type: 'command',
      command: message.command,
      params: message.params || {}
    }));
    ws.send(JSON.stringify({
      type: 'command_sent',
      deviceId: message.deviceId
    }));
  } else {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Device not connected'
    }));
  }
}

function handleQualityReport(ws, message) {
  const { deviceId, quality, bitrate, resolution, rtt, lossRate } = message;
  console.log(`[ABR] Quality report from ${deviceId}: quality=${quality}, bitrate=${bitrate}, rtt=${rtt}ms, loss=${lossRate}%`);

  const device = devices.get(deviceId);
  if (device) {
    if (!device.abrStats) {
      device.abrStats = {
        currentQuality: quality,
        rtt: rtt,
        lossRate: lossRate,
        bandwidth: bitrate,
        fps: 0,
        region: 'UNKNOWN',
        qualityChanges: 0,
        history: []
      };
    } else {
      if (device.abrStats.currentQuality !== quality) {
        device.abrStats.qualityChanges++;
      }
      device.abrStats.currentQuality = quality;
      device.abrStats.rtt = rtt;
      device.abrStats.lossRate = lossRate;
      device.abrStats.bandwidth = bitrate;
    }

    device.abrStats.history.push({
      quality,
      rtt,
      lossRate,
      bitrate,
      timestamp: Date.now()
    });

    if (device.abrStats.history.length > 100) {
      device.abrStats.history = device.abrStats.history.slice(-100);
    }
  }

  const controllerWs = getControllerForDevice(deviceId);
  if (controllerWs) {
    controllerWs.send(JSON.stringify({
      type: 'quality_update',
      deviceId,
      quality,
      bitrate,
      resolution,
      rtt,
      lossRate,
      timestamp: Date.now()
    }));
  }
}

function handleNetworkStats(ws, message) {
  const { deviceId, stats } = message;
  console.log(`[ABR] Network stats from ${deviceId}:`, JSON.stringify(stats));

  const controllerWs = getControllerForDevice(deviceId);
  if (controllerWs) {
    controllerWs.send(JSON.stringify({
      type: 'network_stats',
      deviceId,
      stats,
      timestamp: Date.now()
    }));
  }
}

function handleBitrateUpdate(ws, message) {
  const { deviceId, bitrate, quality } = message;
  console.log(`[ABR] Bitrate update for ${deviceId}: ${bitrate}bps (quality: ${quality})`);

  const controllerWs = getControllerForDevice(deviceId);
  if (controllerWs) {
    controllerWs.send(JSON.stringify({
      type: 'bitrate_update',
      deviceId,
      bitrate,
      quality,
      timestamp: Date.now()
    }));
  }
}

function handleQualityChange(ws, message) {
  const { deviceId, fromQuality, toQuality, reason } = message;
  console.log(`[ABR] Quality change for ${deviceId}: ${fromQuality} -> ${toQuality} (${reason})`);

  const controllerWs = getControllerForDevice(deviceId);
  if (controllerWs) {
    controllerWs.send(JSON.stringify({
      type: 'quality_change',
      deviceId,
      fromQuality,
      toQuality,
      reason,
      timestamp: Date.now()
    }));
  }
}

function handleQualityPreference(ws, message) {
  const { preference, maxQuality } = message;
  console.log(`[ABR] Quality preference: ${preference} (max: ${maxQuality})`);

  for (const [deviceId, mapping] of controllerToDevice.entries()) {
    if (mapping.controllerId === ws.controllerId) {
      const deviceWs = deviceConnections.get(deviceId);
      if (deviceWs) {
        deviceWs.send(JSON.stringify({
          type: 'quality_preference',
          preference,
          maxQuality,
          timestamp: Date.now()
        }));
        console.log(`[ABR] Forwarded quality preference to device ${deviceId}`);
      }
      break;
    }
  }
}

function getControllerForDevice(deviceId) {
  for (const [controllerId, mapping] of controllerToDevice.entries()) {
    if (mapping.deviceId === deviceId) {
      return controllerConnections.get(controllerId);
    }
  }
  return null;
}

function handleStatusUpdate(ws, message) {
  // Update device status
  if (message.deviceId) {
    const device = devices.get(message.deviceId);
    if (device) {
      device.lastSeen = new Date();
      device.status = message.status;
    }
  }
}

wss.on('connection', (ws, req) => {
  const clientIP = req.socket.remoteAddress;
  console.log(`[WebSocket] Connection from ${clientIP}`);
  
  let clientType = null;
  let clientId = null;
  let pingInterval = null;
  
  ws.on('message', (data) => {
    try {
      const message = JSON.parse(data.toString());
      
      // Validate message structure
      if (!message.type) {
        console.warn('[WebSocket] Invalid message format');
        ws.send(JSON.stringify({ type: 'error', error: 'Invalid message format' }));
        return;
      }
      
      // Route message based on type
      switch (message.type) {
        case 'register':
          handleDeviceRegister(ws, message);
          clientType = 'device';
          clientId = message.deviceId;
          break;
          
        case 'controller_connect':
          handleControllerConnect(ws, message);
          clientType = 'controller';
          clientId = message.controllerId;
          break;
          
        default:
          // Relay to appropriate handler
          handleSignalingMessage(ws, message);
      }
      
    } catch (error) {
      console.error('[WebSocket] Message error:', error);
      ws.send(JSON.stringify({ type: 'error', error: 'Invalid message' }));
    }
  });
  
  ws.on('close', () => {
    console.log(`[WebSocket] Disconnection: ${clientId}`);
    if (pingInterval) clearInterval(pingInterval);
    
    // Clean up connections
    if (clientId) {
      devices.delete(clientId);
      controllers.delete(clientId);
      deviceConnections.delete(clientId);
      controllerConnections.delete(clientId);
    }
  });
  
  // Ping-Pong heartbeat
  pingInterval = setInterval(() => {
    if (ws.readyState === 1) {
      ws.ping();
    }
  }, PING_INTERVAL);
  
  ws.on('pong', () => {
    console.log(`[WebSocket] Pong from ${clientId}`);
  });
});

// ============================================
// ERROR HANDLERS (Must be last)
// ============================================

app.use(notFoundHandler);
app.use(errorHandler);

// ============================================
// GRACEFUL SHUTDOWN
// ============================================

async function gracefulShutdown(signal) {
  console.log(`[Server] ${signal} received, shutting down gracefully`);

  try {
    await database.disconnect();
    await cacheService.shutdown();
    console.log('[Server] Database and cache connections closed');
  } catch (error) {
    console.error('[Server] Error during shutdown:', error.message);
  }

  server.close(() => {
    console.log('[Server] HTTP server closed');
    process.exit(0);
  });

  setTimeout(() => {
    console.error('[Server] Forced shutdown after timeout');
    process.exit(1);
  }, 10000);
}

process.on('unhandledRejection', (reason, promise) => {
  console.error('[UnhandledRejection]', reason);
  if (config.isProduction()) {
    console.error('Unhandled promise rejection in production - shutting down safely');
  }
});

process.on('uncaughtException', (error) => {
  console.error('[UncaughtException]', error.message);
  if (config.isProduction()) {
    console.error('Uncaught exception in production - shutting down safely');
    process.exit(1);
  }
});

process.on('SIGTERM', () => gracefulShutdown('SIGTERM'));
process.on('SIGINT', () => gracefulShutdown('SIGINT'));

// ============================================
// INITIALIZATION & STARTUP
// ============================================

async function initializeServices() {
  console.log('[Server] Initializing services...');

  try {
    await database.ensureConnected();
    console.log('[Server] Database connected');
  } catch (error) {
    console.error('[Server] Database connection failed:', error.message);
  }

  try {
    await cacheService.initialize();
    console.log('[Server] Cache service initialized');
  } catch (error) {
    console.error('[Server] Cache initialization failed:', error.message);
  }

  try {
    databaseMonitor.db = database;
    await databaseMonitor.initialize();
    console.log('[Server] Database monitor initialized');
  } catch (error) {
    console.error('[Server] Database monitor init failed:', error.message);
  }

  try {
    await batchOperationManager.initialize();
    console.log('[Server] Batch operation manager initialized');
  } catch (error) {
    console.error('[Server] Batch operation manager init failed:', error.message);
  }
}

function updateWebSocketMetrics() {
  const deviceCount = devices.size;
  const controllerCount = controllers.size;

  metrics.setDevicesConnected(deviceCount);
  metrics.setControllersConnected(controllerCount);
  metrics.setWebsocketConnections('device', deviceCount);
  metrics.setWebsocketConnections('controller', controllerCount);
}

setInterval(updateWebSocketMetrics, 10000);

initializeServices().then(() => {
  server.listen(PORT, () => {
    console.log(`
╔════════════════════════════════════════════════════════════╗
║         HomeEdge Server v2.1.0                     ║
╠════════════════════════════════════════════════════════════╣
║  HTTP Server:     http://localhost:${PORT}                  ║
║  WebSocket:       ws://localhost:${PORT}                    ║
║  Metrics:         http://localhost:${PORT}/api/metrics      ║
╠════════════════════════════════════════════════════════════╣
║  MONITORING ENABLED:                               ║
║  ✓ Prometheus Metrics (/api/metrics)               ║
║  ✓ Redis Cache Integration                         ║
║  ✓ Database Performance Monitor                    ║
║  ✓ pg_stat_statements (production)                ║
╠════════════════════════════════════════════════════════════╣
║  SECURITY FEATURES ENABLED:                         ║
║  ✓ JWT Authentication                             ║
║  ✓ Rate Limiting (100 req/15min, 5 login/15min)   ║
║  ✓ Input Validation & Sanitization                ║
║  ✓ SQL Injection Prevention                        ║
║  ✓ XSS Prevention                                ║
║  ✓ CORS Configuration                            ║
║  ✓ Security Headers                             ║
║  ✓ Password Strength Validation                   ║
║  ✓ User/Admin Role Separation                    ║
║  ✓ Data Ownership Validation                      ║
╚════════════════════════════════════════════════════════════╝
    `);
  });
});

// 7. SPA Fallback - Serve index.html for non-API routes (MUST be last)
app.get('*', (req, res) => {
  if (!req.path.startsWith('/api')) {
    res.sendFile(path.join(__dirname, '../web-ui/index.html'));
  } else {
    res.status(404).json({ success: false, error: 'Not found', code: 'NOT_FOUND' });
  }
});

// 8. 404 Handler for API routes that weren't matched
app.use((req, res) => {
  res.status(404).json({ success: false, error: 'Endpoint not found', code: 'NOT_FOUND' });
});

module.exports = { app, server, wss };
