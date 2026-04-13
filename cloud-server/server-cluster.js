/**
 * HomeEdge Server - Cluster Mode Integration
 * Version: 5.0.0
 * Purpose: Integrate WebSocket clustering and caching into main server
 */

const express = require('express');
const { WebSocketServer } = require('ws');
const http = require('http');
const path = require('path');
const crypto = require('crypto');
const fs = require('fs');
const config = require('./config');

const clusterManager = require('./websocketCluster');
const cacheManager = require('./cacheManager');

if (config.isProduction()) {
  const validation = config.validate();
  if (!validation.valid) {
    console.error('[SECURITY] Production configuration errors:');
    validation.errors.forEach(e => console.error('  -', e));
    console.error('[SECURITY] Server cannot start in production mode without fixing configuration.');
    process.exit(1);
  }
}

const { authMiddleware, adminMiddleware, generateToken, generateRefreshToken,
  verifyRefreshToken, markRefreshTokenUsed, hashPassword, comparePassword,
  verifyPasswordStrength } = require('./middleware/auth');

const { createRateLimiter, authRateLimiter, apiRateLimiter } = require('./middleware/rateLimit');

const { validateInput, validateDeviceId, validateUUID } = require('./middleware/validation');

const { corsOptions, securityHeaders, errorHandler, notFoundHandler, requestId } = require('./middleware/security');

const Logger = require('./logger');
const logger = new Logger('Server');

const database = require('./database');

const app = express();
const server = http.createServer(app);
const wss = new WebSocketServer({ server });

const devices = new Map();
const controllers = new Map();
const deviceConnections = new Map();
const controllerConnections = new Map();
const deviceTokens = new Map();
const deviceKeys = new Map();

const PORT = process.env.PORT || 3001;
const PING_INTERVAL = 30000;
const PING_TIMEOUT = 10000;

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

setInterval(clearExpiredTokens, 60 * 60 * 1000);

async function initializeCluster() {
  if (config.isClusterMode()) {
    console.log('[Server] Initializing cluster mode...');

    await cacheManager.initialize();
    console.log('[Server] Cache manager initialized');

    await clusterManager.initialize();
    console.log('[Server] Cluster manager initialized');
  }
}

async function initializeDatabase() {
  const connected = await database.connect();
  if (!connected) {
    console.error('[Server] Failed to connect to database');
    if (config.isProduction()) {
      process.exit(1);
    }
  }
}

app.use(requestId);
app.use(securityHeaders);
app.use(require('cors')(corsOptions));
app.use(express.json({ limit: '1mb' }));
app.use(express.static(path.join(__dirname, '../web-ui')));

app.get('/api/health',
  apiRateLimiter,
  (req, res) => {
    const health = {
      success: true,
      status: 'healthy',
      timestamp: new Date().toISOString(),
      version: '5.0.0',
      clusterMode: config.isClusterMode()
    };

    if (config.isClusterMode()) {
      health.cluster = {
        instanceId: config.get('cluster.instanceId'),
        isLeader: config.isLeader()
      };
      health.cache = {
        connected: cacheManager.cacheManager.isConnected
      };
      health.database = database.isConnected;
    }

    res.json(health);
  }
);

app.post('/api/auth/register',
  authRateLimiter,
  validateInput,
  async (req, res) => {
    try {
      const { username, password, email } = req.body;

      const passwordCheck = verifyPasswordStrength(password);
      if (!passwordCheck.valid) {
        return res.status(400).json({
          success: false,
          error: 'Password does not meet requirements',
          details: passwordCheck.errors
        });
      }

      const existingUser = await database.getUserByUsername(username);
      if (existingUser) {
        return res.status(400).json({
          success: false,
          error: 'Username already exists'
        });
      }

      const passwordHash = await hashPassword(password);
      const user = await database.createUser({
        username,
        email,
        passwordHash,
        role: 'user'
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

app.post('/api/auth/login',
  authRateLimiter,
  validateInput,
  async (req, res) => {
    try {
      const { username, password } = req.body;

      const user = await database.getUserByUsername(username);

      if (!user) {
        return res.status(401).json({
          success: false,
          error: 'Invalid credentials'
        });
      }

      const isValidPassword = await comparePassword(password, user.password_hash);
      if (!isValidPassword) {
        return res.status(401).json({
          success: false,
          error: 'Invalid credentials'
        });
      }

      await database.updateUserLastLogin(user.id);

      const token = generateToken({
        id: user.id,
        username: user.username,
        role: user.role
      });

      const refreshToken = generateRefreshToken(user);

      if (config.isClusterMode() && cacheManager.session) {
        await cacheManager.session.set(`user:${user.id}`, {
          id: user.id,
          username: user.username,
          role: user.role,
          lastLogin: Date.now()
        });
      }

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

      const decoded = verifyRefreshToken(refreshToken);
      if (!decoded) {
        return res.status(401).json({
          success: false,
          error: 'Invalid or expired refresh token'
        });
      }

      markRefreshTokenUsed(decoded);

      const user = await database.getUserById(decoded.userId);
      if (!user) {
        return res.status(401).json({
          success: false,
          error: 'User not found'
        });
      }

      const newToken = generateToken({
        id: user.id,
        username: user.username,
        role: user.role
      });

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

app.use('/api/devices', authMiddleware);

app.get('/api/devices', async (req, res) => {
  const userId = req.user.id;

  let deviceList;
  if (config.isClusterMode() && cacheManager.deviceState) {
    const cachedDevices = await cacheManager.deviceState.getMultiple(
      Array.from(devices.keys())
    );
    if (cachedDevices.length === devices.size) {
      deviceList = cachedDevices.map((state, index) => ({
        id: Array.from(devices.keys())[index],
        ...state
      })).filter(d => d.userId === userId);
    }
  }

  if (!deviceList) {
    deviceList = Array.from(devices.values())
      .filter(d => d.userId === userId)
      .map(d => ({
        id: d.id,
        name: d.name,
        model: d.model,
        osVersion: d.osVersion,
        status: d.status,
        lastSeen: d.lastSeen
      }));

    if (config.isClusterMode() && cacheManager.deviceState) {
      for (const device of deviceList) {
        await cacheManager.deviceState.set(device.id, device);
      }
    }
  }

  res.json({ success: true, devices: deviceList });
});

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

    let device = devices.get(deviceId);

    if (device && cacheManager.deviceState && config.isClusterMode()) {
      const cached = await cacheManager.deviceState.get(deviceId);
      if (cached) {
        device = { ...device, ...cached };
      }
    }

    if (!device || device.userId !== userId) {
      return res.status(404).json({
        success: false,
        error: 'Device not found'
      });
    }

    res.json({ success: true, device });
  }
);

app.post('/api/devices/:deviceId/control',
  authMiddleware,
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

    const device = devices.get(deviceId);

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

app.use('/api/admin', authMiddleware, adminMiddleware);

app.get('/api/admin/users', async (req, res) => {
  res.json({ success: true, users: [] });
});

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

app.get('/api/admin/stats', async (req, res) => {
  let stats = {
    totalDevices: devices.size,
    onlineDevices: Array.from(devices.values()).filter(d => d.status === 'online').length,
    timestamp: new Date().toISOString()
  };

  if (config.isClusterMode()) {
    const clusterStats = await clusterManager.getClusterStats();
    stats.cluster = clusterStats;
  }

  if (database.isConnected) {
    const poolStatus = database.getPoolStatus();
    stats.database = poolStatus;
  }

  res.json({ success: true, stats });
});

function handleDeviceRegister(ws, message) {
  const { deviceId, deviceName, deviceToken } = message;

  if (!deviceId || !deviceToken) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Missing deviceId or deviceToken'
    }));
    return;
  }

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

  devices.set(deviceId, {
    ws,
    name: deviceName || deviceId,
    lastSeen: new Date()
  });

  deviceConnections.set(deviceId, ws);

  if (config.isClusterMode()) {
    clusterManager.registerDevice(deviceId, ws, { userId: 'system' });

    if (cacheManager.deviceState) {
      cacheManager.deviceState.set(deviceId, {
        name: deviceName || deviceId,
        status: 'online',
        lastSeen: Date.now()
      });
    }
  }

  console.log(`[WebSocket] Device registered: ${deviceId}`);
  ws.send(JSON.stringify({
    type: 'registered',
    deviceId,
    status: 'connected'
  }));
}

function handleControllerConnect(ws, message) {
  const { controllerId, controllerToken } = message;

  if (!controllerId || !controllerToken) {
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Missing controllerId or controllerToken'
    }));
    return;
  }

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

  controllers.set(controllerId, {
    ws,
    lastSeen: new Date()
  });

  controllerConnections.set(controllerId, ws);

  if (config.isClusterMode()) {
    clusterManager.registerController(controllerId, ws, { userId: 'system' });
  }

  console.log(`[WebSocket] Controller connected: ${controllerId}`);
  ws.send(JSON.stringify({
    type: 'connected',
    controllerId,
    status: 'connected'
  }));
}

const ALLOWED_MESSAGE_TYPES = ['register', 'controller_connect', 'command', 'status_update', 'ping'];

function handleSignalingMessage(ws, message) {
  const { type } = message;

  if (!type || !ALLOWED_MESSAGE_TYPES.includes(type)) {
    console.warn(`[WebSocket] Blocked unknown message type: ${type}`);
    ws.send(JSON.stringify({
      type: 'error',
      error: 'Unknown message type'
    }));
    return;
  }

  switch (type) {
    case 'command':
      if (!message.deviceId || !message.command) {
        ws.send(JSON.stringify({
          type: 'error',
          error: 'Invalid command format'
        }));
        return;
      }

      let deviceWs = deviceConnections.get(message.deviceId);

      if (config.isClusterMode() && !deviceWs) {
        const location = clusterManager.isDeviceConnectedLocally(message.deviceId);
        if (!location) {
          console.log(`[WebSocket] Device ${message.deviceId} not on this instance, forwarding...');
        }
      }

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
      break;

    case 'status_update':
      if (message.deviceId) {
        const device = devices.get(message.deviceId);
        if (device) {
          device.lastSeen = new Date();
          device.status = message.status;

          if (config.isClusterMode() && cacheManager.deviceState) {
            cacheManager.deviceState.set(message.deviceId, {
              status: message.status,
              lastSeen: Date.now()
            });
          }
        }
      }
      break;

    case 'ping':
      ws.send(JSON.stringify({ type: 'pong' }));
      break;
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

      if (!message.type) {
        console.warn('[WebSocket] Invalid message format');
        ws.send(JSON.stringify({ type: 'error', error: 'Invalid message format' }));
        return;
      }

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

    if (clientId) {
      devices.delete(clientId);
      controllers.delete(clientId);
      deviceConnections.delete(clientId);
      controllerConnections.delete(clientId);

      if (config.isClusterMode()) {
        clusterManager.unregisterDevice(clientId);
        clusterManager.unregisterController(clientId);

        if (cacheManager.deviceState) {
          cacheManager.deviceState.set(clientId, { status: 'offline', lastSeen: Date.now() });
        }
      }
    }
  });

  pingInterval = setInterval(() => {
    if (ws.readyState === 1) {
      ws.ping();
    }
  }, PING_INTERVAL);

  ws.on('pong', () => {
    console.log(`[WebSocket] Pong from ${clientId}`);
  });
});

app.use(notFoundHandler);
app.use(errorHandler);

process.on('unhandledRejection', (reason, promise) => {
  console.error('[UnhandledRejection]', reason);
  if (config.isProduction()) {
    console.error('Unhandled promise rejection in production - shutting down safely');
  }
});

process.on('uncaughtException', (error) => {
  console.error('[UncaughtException]', error.message);
  if (config.isProduction()) {
    process.exit(1);
  }
});

process.on('SIGTERM', async () => {
  console.log('[Server] SIGTERM received, shutting down gracefully');

  if (config.isClusterMode()) {
    await clusterManager.shutdown();
    await cacheManager.shutdown();
  }

  server.close(() => {
    console.log('[Server] HTTP server closed');
    process.exit(0);
  });
});

process.on('SIGINT', async () => {
  console.log('[Server] SIGINT received, shutting down gracefully');

  if (config.isClusterMode()) {
    await clusterManager.shutdown();
    await cacheManager.shutdown();
  }

  server.close(() => {
    console.log('[Server] HTTP server closed');
    process.exit(0);
  });
});

async function startServer() {
  await initializeDatabase();
  await initializeCluster();

  server.listen(PORT, () => {
    console.log(`
╔════════════════════════════════════════════════════════════╗
║         HomeEdge Server v5.0.0 Cluster Ready      ║
╠════════════════════════════════════════════════════════════╣
║  HTTP Server:     http://localhost:${PORT}                  ║
║  WebSocket:       ws://localhost:${PORT}                    ║
╠════════════════════════════════════════════════════════════╣
║  CLUSTER FEATURES:                                ║
║  ✓ Cluster Mode:    ${config.isClusterMode() ? 'Enabled' : 'Disabled'}                       ║
║  ✓ Instance ID:     ${config.get('cluster.instanceId').padEnd(20)}║
║  ✓ Leader:          ${(config.isLeader() ? 'Yes' : 'No').padEnd(20)}║
║  ✓ Cache Layer:     ${cacheManager.cacheManager?.isConnected ? 'Connected' : 'Disabled'}                     ║
║  ✓ Database Pool:   ${(database.getPoolStatus()?.primary?.total || 'N/A')} connections                    ║
╠════════════════════════════════════════════════════════════╣
║  SECURITY FEATURES:                             ║
║  ✓ JWT Authentication                             ║
║  ✓ Rate Limiting                                  ║
║  ✓ Input Validation                               ║
║  ✓ SQL Injection Prevention                       ║
║  ✓ XSS Prevention                                 ║
║  ✓ CORS Configuration                             ║
║  ✓ Security Headers                               ║
║  ✓ Password Strength Validation                   ║
║  ✓ User/Admin Role Separation                    ║
║  ✓ Data Ownership Validation                      ║
╚════════════════════════════════════════════════════════════╝
    `);
  });
}

startServer().catch(error => {
  console.error('[Server] Failed to start:', error);
  process.exit(1);
});

module.exports = { app, server, wss };