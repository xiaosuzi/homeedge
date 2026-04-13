const express = require('express');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const database = require('./database');
const config = require('./config');

const router = express.Router();

// Authentication middleware
const authMiddleware = async (req, res, next) => {
  try {
    const token = req.headers.authorization?.split(' ')[1];
    
    if (!token) {
      return res.status(401).json({ error: 'No token provided' });
    }

    const decoded = jwt.verify(token, config.config.security.jwtSecret);
    const user = await database.getUserById(decoded.userId);
    
    if (!user) {
      return res.status(401).json({ error: 'User not found' });
    }

    req.user = user;
    next();
  } catch (error) {
    return res.status(401).json({ error: 'Invalid token' });
  }
};

// Admin middleware
const adminMiddleware = (req, res, next) => {
  if (req.user.role !== 'admin') {
    return res.status(403).json({ error: 'Admin access required' });
  }
  next();
};

// ============ User Management ============

// Register new user
// SECURITY: P0 Fixed - Removed role parameter to prevent privilege escalation
router.post('/auth/register', async (req, res) => {
  try {
    // SECURITY: P0 - Do NOT accept role from client, force to 'user'
    const { username, email, password } = req.body;

    if (!username || !email || !password) {
      return res.status(400).json({ error: 'Username, email and password are required' });
    }

    const existingUser = await database.getUserByUsername(username);
    if (existingUser) {
      return res.status(400).json({ error: 'Username already exists' });
    }

    const passwordHash = await bcrypt.hash(password, config.config.security.bcryptRounds);
    // SECURITY: P0 - Force role to 'user', ignore any client-provided role
    const user = await database.createUser({ 
      username, 
      email, 
      passwordHash, 
      role: 'user'  // SECURITY: P0 - Hardcoded, not from input
    });

    await database.createAuditLog({
      userId: user.id,
      action: 'user.register',
      resourceType: 'user',
      resourceId: user.id,
      details: { username },
      ipAddress: req.ip,
      userAgent: req.headers['user-agent']
    });

    res.status(201).json({ success: true, user: { id: user.id, username, email, role: user.role } });
  } catch (error) {
    console.error('[AdminRoutes] Register error:', error);
    res.status(500).json({ error: 'Registration failed' });
  }
});

// Login
router.post('/auth/login', async (req, res) => {
  try {
    const { username, password } = req.body;

    if (!username || !password) {
      return res.status(400).json({ error: 'Username and password are required' });
    }

    const user = await database.getUserByUsername(username);
    if (!user) {
      return res.status(401).json({ error: 'Invalid credentials' });
    }

    const validPassword = await bcrypt.compare(password, user.password_hash);
    if (!validPassword) {
      return res.status(401).json({ error: 'Invalid credentials' });
    }

    await database.updateUserLastLogin(user.id);

    const token = jwt.sign(
      { userId: user.id, username: user.username, role: user.role },
      config.config.security.jwtSecret,
      { expiresIn: config.config.security.jwtExpiresIn }
    );

    await database.createAuditLog({
      userId: user.id,
      action: 'user.login',
      resourceType: 'session',
      ipAddress: req.ip,
      userAgent: req.headers['user-agent']
    });

    res.json({
      success: true,
      token,
      user: {
        id: user.id,
        username: user.username,
        email: user.email,
        role: user.role
      }
    });
  } catch (error) {
    console.error('[AdminRoutes] Login error:', error);
    res.status(500).json({ error: 'Login failed' });
  }
});

// Get current user
router.get('/auth/me', authMiddleware, async (req, res) => {
  res.json({
    success: true,
    user: {
      id: req.user.id,
      username: req.user.username,
      email: req.user.email,
      role: req.user.role,
      lastLogin: req.user.last_login,
      createdAt: req.user.created_at
    }
  });
});

// ============ User CRUD (Admin Only) ============

// Get all users (Admin only)
router.get('/users', authMiddleware, adminMiddleware, async (req, res) => {
  try {
    const result = await database.query('SELECT id, username, email, role, status, last_login, created_at FROM users ORDER BY created_at DESC');
    
    res.json({ success: true, users: result.rows });
  } catch (error) {
    console.error('[AdminRoutes] Get users error:', error);
    res.status(500).json({ error: 'Failed to get users' });
  }
});

// Update user
router.put('/users/:id', authMiddleware, adminMiddleware, async (req, res) => {
  try {
    const { id } = req.params;
    const { username, email, role, status } = req.body;

    const result = await database.query(
      `UPDATE users SET username = COALESCE($1, username), 
                        email = COALESCE($2, email),
                        role = COALESCE($3, role),
                        status = COALESCE($4, status)
       WHERE id = $5
       RETURNING id, username, email, role, status`,
      [username, email, role, status, id]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ error: 'User not found' });
    }

    await database.createAuditLog({
      userId: req.user.id,
      action: 'user.update',
      resourceType: 'user',
      resourceId: id,
      details: { username, email, role, status },
      ipAddress: req.ip
    });

    res.json({ success: true, user: result.rows[0] });
  } catch (error) {
    console.error('[AdminRoutes] Update user error:', error);
    res.status(500).json({ error: 'Failed to update user' });
  }
});

// Delete user
router.delete('/users/:id', authMiddleware, adminMiddleware, async (req, res) => {
  try {
    const { id } = req.params;

    if (id === req.user.id) {
      return res.status(400).json({ error: 'Cannot delete yourself' });
    }

    await database.deleteUserData(id);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'user.delete',
      resourceType: 'user',
      resourceId: id,
      ipAddress: req.ip
    });

    res.json({ success: true, message: 'User deleted' });
  } catch (error) {
    console.error('[AdminRoutes] Delete user error:', error);
    res.status(500).json({ error: 'Failed to delete user' });
  }
});

// ============ Device Management ============

// Get all devices
router.get('/devices', authMiddleware, async (req, res) => {
  try {
    const devices = req.user.role === 'admin' 
      ? await database.query('SELECT * FROM devices ORDER BY created_at DESC')
      : await database.getDevicesByUserId(req.user.id);
    
    const devicesData = req.user.role === 'admin' ? devices.rows : devices;
    
    res.json({ success: true, devices: devicesData });
  } catch (error) {
    console.error('[AdminRoutes] Get devices error:', error);
    res.status(500).json({ error: 'Failed to get devices' });
  }
});

// Get device by ID
router.get('/devices/:deviceId', authMiddleware, async (req, res) => {
  try {
    const { deviceId } = req.params;
    const device = await database.getDeviceByDeviceId(deviceId);

    if (!device) {
      return res.status(404).json({ error: 'Device not found' });
    }

    if (req.user.role !== 'admin' && device.user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    res.json({ success: true, device });
  } catch (error) {
    console.error('[AdminRoutes] Get device error:', error);
    res.status(500).json({ error: 'Failed to get device' });
  }
});

// Update device
router.put('/devices/:deviceId', authMiddleware, async (req, res) => {
  try {
    const { deviceId } = req.params;
    const { name } = req.body;

    const device = await database.getDeviceByDeviceId(deviceId);
    if (!device) {
      return res.status(404).json({ error: 'Device not found' });
    }

    if (req.user.role !== 'admin' && device.user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    const result = await database.query(
      `UPDATE devices SET name = COALESCE($1, name) WHERE device_id = $2 RETURNING *`,
      [name, deviceId]
    );

    await database.createAuditLog({
      userId: req.user.id,
      action: 'device.update',
      resourceType: 'device',
      resourceId: deviceId,
      details: { name },
      ipAddress: req.ip
    });

    res.json({ success: true, device: result.rows[0] });
  } catch (error) {
    console.error('[AdminRoutes] Update device error:', error);
    res.status(500).json({ error: 'Failed to update device' });
  }
});

// Delete device
router.delete('/devices/:deviceId', authMiddleware, async (req, res) => {
  try {
    const { deviceId } = req.params;

    const device = await database.getDeviceByDeviceId(deviceId);
    if (!device) {
      return res.status(404).json({ error: 'Device not found' });
    }

    if (req.user.role !== 'admin' && device.user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    await database.query('DELETE FROM devices WHERE device_id = $1', [deviceId]);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'device.delete',
      resourceType: 'device',
      resourceId: deviceId,
      ipAddress: req.ip
    });

    res.json({ success: true, message: 'Device deleted' });
  } catch (error) {
    console.error('[AdminRoutes] Delete device error:', error);
    res.status(500).json({ error: 'Failed to delete device' });
  }
});

// ============ Device Groups ============

// Get all groups
router.get('/groups', authMiddleware, async (req, res) => {
  try {
    const groups = req.user.role === 'admin'
      ? await database.query(`
          SELECT dg.*, COUNT(dgm.device_id) as device_count
          FROM device_groups dg
          LEFT JOIN device_group_mapping dgm ON dg.id = dgm.group_id
          GROUP BY dg.id
          ORDER BY dg.created_at DESC`)
      : await database.getDeviceGroupsByUserId(req.user.id);
    
    const groupsData = req.user.role === 'admin' ? groups.rows : groups;
    
    res.json({ success: true, groups: groupsData });
  } catch (error) {
    console.error('[AdminRoutes] Get groups error:', error);
    res.status(500).json({ error: 'Failed to get groups' });
  }
});

// Create group
router.post('/groups', authMiddleware, async (req, res) => {
  try {
    const { name, description } = req.body;

    if (!name) {
      return res.status(400).json({ error: 'Group name is required' });
    }

    const group = await database.createDeviceGroup(req.user.id, name, description);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'group.create',
      resourceType: 'group',
      resourceId: group.id,
      details: { name },
      ipAddress: req.ip
    });

    res.status(201).json({ success: true, group });
  } catch (error) {
    console.error('[AdminRoutes] Create group error:', error);
    res.status(500).json({ error: 'Failed to create group' });
  }
});

// Update group
// SECURITY: P1 Fixed - Added ownership validation
router.put('/groups/:id', authMiddleware, async (req, res) => {
  try {
    const { id } = req.params;
    const { name, description } = req.body;

    const group = await database.query(
      'SELECT * FROM device_groups WHERE id = $1',
      [id]
    );

    if (group.rows.length === 0) {
      return res.status(404).json({ error: 'Group not found' });
    }

    if (req.user.role !== 'admin' && group.rows[0].user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    const result = await database.query(
      `UPDATE device_groups SET
         name = COALESCE($1, name),
         description = COALESCE($2, description)
       WHERE id = $3
       RETURNING *`,
      [name, description, id]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ error: 'Group not found' });
    }

    await database.createAuditLog({
      userId: req.user.id,
      action: 'group.update',
      resourceType: 'group',
      resourceId: id,
      details: { name, description },
      ipAddress: req.ip
    });

    res.json({ success: true, group: result.rows[0] });
  } catch (error) {
    console.error('[AdminRoutes] Update group error:', error);
    res.status(500).json({ error: 'Failed to update group' });
  }
});

// Delete group
// SECURITY: P0 Fixed - Added ownership validation
router.delete('/groups/:id', authMiddleware, async (req, res) => {
  try {
    const { id } = req.params;

    // SECURITY: P0 - Check group ownership before deletion
    const group = await database.query(
      'SELECT * FROM device_groups WHERE id = $1',
      [id]
    );

    if (group.rows.length === 0) {
      return res.status(404).json({ error: 'Group not found' });
    }

    // SECURITY: P0 - Only owner or admin can delete the group
    if (req.user.role !== 'admin' && group.rows[0].user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    await database.query('DELETE FROM device_groups WHERE id = $1', [id]);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'group.delete',
      resourceType: 'group',
      resourceId: id,
      ipAddress: req.ip
    });

    res.json({ success: true, message: 'Group deleted' });
  } catch (error) {
    console.error('[AdminRoutes] Delete group error:', error);
    res.status(500).json({ error: 'Failed to delete group' });
  }
});

// Add device to group
// SECURITY: P1 Fixed - Added ownership validation
router.post('/groups/:id/devices', authMiddleware, async (req, res) => {
  try {
    const { id } = req.params;
    const { deviceId } = req.body;

    // SECURITY: P1 - Verify group ownership
    const group = await database.query(
      'SELECT * FROM device_groups WHERE id = $1',
      [id]
    );

    if (group.rows.length === 0) {
      return res.status(404).json({ error: 'Group not found' });
    }

    // SECURITY: P1 - Only owner or admin can add devices to group
    if (req.user.role !== 'admin' && group.rows[0].user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    // SECURITY: P1 - Verify device belongs to user
    const device = await database.getDeviceByDeviceId(deviceId);
    if (!device) {
      return res.status(404).json({ error: 'Device not found' });
    }

    if (req.user.role !== 'admin' && device.user_id !== req.user.id) {
      return res.status(403).json({ error: 'Cannot add devices you do not own' });
    }

    await database.addDeviceToGroup(deviceId, id);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'group.addDevice',
      resourceType: 'group',
      resourceId: id,
      details: { deviceId },
      ipAddress: req.ip
    });

    res.json({ success: true, message: 'Device added to group' });
  } catch (error) {
    console.error('[AdminRoutes] Add device to group error:', error);
    res.status(500).json({ error: 'Failed to add device to group' });
  }
});

// Remove device from group
// SECURITY: P1 Fixed - Added ownership validation
router.delete('/groups/:id/devices/:deviceId', authMiddleware, async (req, res) => {
  try {
    const { id, deviceId } = req.params;

    const group = await database.query(
      'SELECT * FROM device_groups WHERE id = $1',
      [id]
    );

    if (group.rows.length === 0) {
      return res.status(404).json({ error: 'Group not found' });
    }

    if (req.user.role !== 'admin' && group.rows[0].user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    await database.removeDeviceFromGroup(deviceId, id);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'group.removeDevice',
      resourceType: 'group',
      resourceId: id,
      details: { deviceId },
      ipAddress: req.ip
    });

    res.json({ success: true, message: 'Device removed from group' });
  } catch (error) {
    console.error('[AdminRoutes] Remove device from group error:', error);
    res.status(500).json({ error: 'Failed to remove device from group' });
  }
});

// ============ Statistics ============

// Get overall stats
// SECURITY: P0 Fixed - Added user isolation
router.get('/stats', authMiddleware, async (req, res) => {
  try {
    const days = parseInt(req.query.days) || 30;
    
    // SECURITY: P0 - Filter stats by user unless admin
    let stats;
    if (req.user.role === 'admin') {
      // Admin can see all stats
      stats = await database.getAllUsageStats(days);
    } else {
      // Regular users only see their own device stats
      const userDevices = await database.getDevicesByUserId(req.user.id);
      const deviceIds = userDevices.map(d => d.device_id);
      
      // Filter stats for user's devices only
      const allStats = await database.getAllUsageStats(days);
      stats = allStats.filter(s => deviceIds.includes(s.device_id));
    }
    
    const summary = {
      totalDevices: stats.length,
      totalConnections: stats.reduce((sum, s) => sum + parseInt(s.total_connections || 0), 0),
      totalMessages: stats.reduce((sum, s) => sum + parseInt(s.total_messages || 0), 0),
      totalDataTransferred: stats.reduce((sum, s) => sum + parseInt(s.total_bytes_transferred || 0), 0),
      totalUptime: stats.reduce((sum, s) => sum + parseInt(s.total_uptime_ms || 0), 0)
    };

    res.json({ success: true, stats, summary });
  } catch (error) {
    console.error('[AdminRoutes] Get stats error:', error);
    res.status(500).json({ error: 'Failed to get stats' });
  }
});

// Get device stats
// SECURITY: P1 Fixed - Added ownership validation
router.get('/devices/:deviceId/stats', authMiddleware, async (req, res) => {
  try {
    const { deviceId } = req.params;
    const days = parseInt(req.query.days) || 30;

    const device = await database.getDeviceByDeviceId(deviceId);

    if (!device) {
      return res.status(404).json({ error: 'Device not found' });
    }

    if (req.user.role !== 'admin' && device.user_id !== req.user.id) {
      return res.status(403).json({ error: 'Access denied' });
    }

    const stats = await database.getUsageStats(deviceId, days);

    res.json({ success: true, stats });
  } catch (error) {
    console.error('[AdminRoutes] Get device stats error:', error);
    res.status(500).json({ error: 'Failed to get device stats' });
  }
});

// ============ API Keys ============

// Get API keys
router.get('/api-keys', authMiddleware, async (req, res) => {
  try {
    const result = await database.query(
      `SELECT id, name, permissions, created_at, expires_at, last_used 
       FROM api_keys WHERE user_id = $1 ORDER BY created_at DESC`,
      [req.user.id]
    );
    
    res.json({ success: true, apiKeys: result.rows });
  } catch (error) {
    console.error('[AdminRoutes] Get API keys error:', error);
    res.status(500).json({ error: 'Failed to get API keys' });
  }
});

// Create API key
// SECURITY: P1 Fixed - Added API key quantity limit
router.post('/api-keys', authMiddleware, async (req, res) => {
  try {
    const { name, permissions = ['read'] } = req.body;
    
    // SECURITY: P1 - Check existing API key count
    const MAX_API_KEYS_PER_USER = 10;
    const existingKeys = await database.query(
      'SELECT COUNT(*) as count FROM api_keys WHERE user_id = $1',
      [req.user.id]
    );
    
    if (parseInt(existingKeys.rows[0].count) >= MAX_API_KEYS_PER_USER) {
      return res.status(400).json({ 
        success: false,
        error: `Maximum API keys limit (${MAX_API_KEYS_PER_USER}) reached. Please delete existing keys before creating new ones.`
      });
    }

    const apiKey = await database.createApiKey(req.user.id, name, permissions);

    await database.createAuditLog({
      userId: req.user.id,
      action: 'apiKey.create',
      resourceType: 'apiKey',
      resourceId: apiKey.id,
      details: { name },
      ipAddress: req.ip
    });

    res.status(201).json({ success: true, apiKey });
  } catch (error) {
    console.error('[AdminRoutes] Create API key error:', error);
    res.status(500).json({ error: 'Failed to create API key' });
  }
});

// ============ Audit Logs ============

// Get audit logs (Admin only)
router.get('/audit-logs', authMiddleware, adminMiddleware, async (req, res) => {
  try {
    const limit = parseInt(req.query.limit) || 100;
    
    const result = await database.query(
      `SELECT al.*, u.username 
       FROM audit_logs al
       LEFT JOIN users u ON al.user_id = u.id
       ORDER BY al.created_at DESC
       LIMIT $1`,
      [limit]
    );
    
    res.json({ success: true, logs: result.rows });
  } catch (error) {
    console.error('[AdminRoutes] Get audit logs error:', error);
    res.status(500).json({ error: 'Failed to get audit logs' });
  }
});

module.exports = router;
