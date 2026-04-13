/**
 * HomeEdge Server v4.1.0-secure
 * 数据库集成完成版
 */

const express = require('express');
const { WebSocketServer } = require('ws');
const http = require('http');
const path = require('path');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { Pool } = require('pg');
const Redis = require('ioredis');
const crypto = require('crypto');

// 安全中间件
const { authMiddleware, adminMiddleware, generateToken, hashPassword, comparePassword, verifyPasswordStrength, JWT_SECRET } = require('./middleware/auth');
const { createRateLimiter, authRateLimiter, apiRateLimiter } = require('./middleware/rateLimit');
const { validateInput, validateDeviceId } = require('./middleware/validation');
const { corsOptions, securityHeaders, errorHandler, notFoundHandler } = require('./middleware/security');

// 日志
const logger = require('./logger');

// Express应用
const app = express();
const server = http.createServer(app);

// PostgreSQL连接池
const pool = new Pool({
  host: process.env.DB_HOST || 'localhost',
  port: process.env.DB_PORT || 5432,
  database: process.env.DB_NAME || 'homeedge',
  user: process.env.DB_USER || 'homeedge',
  password: process.env.DB_PASSWORD,
  max: 20,
  idleTimeoutMillis: 30000
});

// Redis客户端 (速率限制)
const redis = new Redis({
  host: process.env.REDIS_HOST || 'localhost',
  port: process.env.REDIS_PORT || 6379,
  password: process.env.REDIS_PASSWORD,
  maxRetriesPerRequest: 3
});

// WebSocket服务器
const wss = new WebSocketServer({ server });

// 中间件
app.use(securityHeaders);
app.use(cors(corsOptions));
app.use(express.json({ limit: '1mb' });
app.use(express.static(path.join(__dirname, '../web-ui'));

// =====================
// 认证路由 (公开)
app.post('/api/auth/register', async (req, res) => {
  try {
    const { username, password, email } = req.body;
    
    // 验证密码强度
    const passwordCheck = verifyPasswordStrength(password);
    if (!passwordCheck.valid) {
      return res.status(400).json({ 
        success: false, 
        error: '密码不符合要求',
        details: passwordCheck.errors 
      });
    }
    
    // 检查用户存在
    const userExists = await pool.query(
      'SELECT id FROM users WHERE username = $1',
      [username]
    );
    if (userExists.rows.length > 0) {
      return res.status(400).json({ 
        success: false, 
        error: '用户名已存在' 
      });
    }
    
    // 哈希密码
    const passwordHash = await bcrypt.hash(password, 12);
    
    // 创建用户
    const result = await pool.query(
      `INSERT INTO users (username, email, password_hash) 
       VALUES ($1, $2, $3) 
       RETURNING id, username, email, role, status, created_at`,
      [username, email || `${username}@local`, passwordHash]
    );
    
    const user = result.rows[0];
    
    // 生成JWT
    const token = generateToken(user);
    
    logger.info(`User registered: ${username}`);
    
    res.status(201).json({
      success: true,
      token,
      user: {
        id: user.id,
        username: user.username,
        role: user.role
      }
    });
  } catch (error) {
    logger.error('Registration failed', error);
    res.status(500).json({ 
      success: false, 
      error: '注册失败' 
    });
  }
});

app.post('/api/auth/login', async (req, res) => {
  try {
    const { username, password } = req.body;
    
    // 查找用户
    const result = await pool.query(
      'SELECT * FROM users WHERE username = $1',
      [username]
    );
    
    if (result.rows.length === 0) {
      return res.status(401).json({ 
        success: false, 
        error: '用户名或密码错误' 
      });
    }
    
    const user = result.rows[0];
    
    // 验证密码
    const valid = await bcrypt.compare(password, user.password_hash);
    if (!valid) {
      return res.status(401).json({ 
        success: false, 
        error: '用户名或密码错误' 
      });
    }
    
    // 生成JWT
    const token = generateToken(user);
    
    // 更新最后登录时间
    await pool.query(
      'UPDATE users SET last_login = NOW() WHERE id = $1',
      [user.id]
    );
    
    logger.info(`User logged in: ${username}`);
    
    res.json({
      success: true,
      token,
      user: {
        id: user.id,
        username: user.username,
        role: user.role
      }
    });
  } catch (error) {
    logger.error('Login failed', error);
    res.status(500).json({ success: false, error: '登录失败' });
  }
});

// 需要认证的路由
app.use('/api/devices', authMiddleware);

// 设备管理
app.get('/api/devices', async (req, res) => {
  try {
    const result = await pool.query(
      'SELECT * FROM devices WHERE user_id = $1 ORDER BY created_at DESC',
      [req.user.id]
    );
    
    res.json({ 
      success: true, 
      devices: result.rows 
    });
  } catch (error) {
    logger.error('Get devices failed', error);
    res.status(500).json({ success: false, error: '获取设备列表失败' });
  }
});

app.post('/api/devices', async (req, res) => {
  try {
    const { name, model } = req.body;
    const deviceId = crypto.randomBytes(8).toString('hex');
    
    await pool.query(
      `INSERT INTO devices (device_id, user_id, name, model, status)
       VALUES ($1, $2, $3, $4, 'offline')`,
      [deviceId, req.user.id, name, model]
    );
    
    logger.info(`Device created: ${deviceId} by ${req.user.username}`);
    
    res.status(201).json({ 
      success: true, 
      deviceId 
    });
  } catch (error) {
    logger.error('Create device failed', error);
    res.status(500).json({ success: false, error: '创建设备失败' });
  }
});

// 管理员路由
app.use('/api/admin', authMiddleware, adminMiddleware);

app.get('/api/admin/users', async (req, res) => {
  try {
    const result = await pool.query(
      'SELECT id, username, email, role, status, last_login, created_at FROM users ORDER BY created_at DESC'
    );
    res.json({ success: true, users: result.rows });
  } catch (error) {
    logger.error('Get users failed', error);
    res.status(500).json({ success: false, error: '获取用户列表失败' });
  }
});

app.get('/api/admin/stats', async (req, res) => {
  try {
    const devices = await pool.query('SELECT COUNT(*) FROM devices');
    const users = await pool.query('SELECT COUNT(*) FROM users');
    const online = await pool.query("SELECT COUNT(*) FROM devices WHERE status = 'online'");
    
    res.json({
      success: true,
      stats: {
        totalDevices: parseInt(devices.rows[0].count),
        totalUsers: parseInt(users.rows[0].count),
        onlineDevices: parseInt(online.rows[0].count)
      }
    });
  } catch (error) {
    logger.error('Get stats failed', error);
    res.status(500).json({ success: false, error: '获取统计失败' });
  }
});

// WebSocket处理
wss.on('connection', (ws, req) => {
  logger.info('WebSocket connection from', req.socket.remoteAddress);
  
  ws.on('message', async (data) => {
    const message = JSON.parse(data);
    
    switch (message.type) {
      case 'register':
        // 设备注册
        const result = await pool.query(
          `INSERT INTO devices (device_id, user_id, name, status) 
           VALUES ($1, $2, $3, 'online')
           ON CONFLICT (device_id) DO UPDATE SET status = 'online', last_seen = NOW()
           RETURNING *`,
          [message.deviceId, message.userId, message.name]
        );
        ws.send(JSON.stringify({ type: 'registered', device: result.rows[0] });
        break;
        
      case 'pong':
        // 心跳响应
        ws.isAlive = true;
        break;
    }
  });
  
  // Ping-Pong心跳
  const pingInterval = setInterval(() => {
    if (ws.readyState === 1) {
      ws.ping();
      setTimeout(() => {
        if (!ws.isAlive) {
          ws.terminate();
        }
      }, 5000);
    }
  }, 30000);
  
  ws.on('close', () => {
    clearInterval(pingInterval);
    logger.info('WebSocket closed');
  });
});

// 健康检查
app.get('/api/health', (req, res) => {
  res.json({ 
    success: true, 
    status: 'healthy',
    timestamp: new Date().toISOString()
  });
});

// 错误处理
app.use(notFoundHandler);
app.use(errorHandler);

const PORT = process.env.PORT || 3001;

server.listen(PORT, () => {
  logger.info(`Server running on port ${PORT}`);
  console.log(`Server v4.1.0-secure started on port ${PORT}`);
});

module.exports = { app, server, wss };
