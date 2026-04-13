const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

class UsageStats {
  constructor() {
    this.statsFile = path.join(__dirname, '../data/usage_stats.json');
    this.loadStats();
  }

  loadStats() {
    try {
      if (fs.existsSync(this.statsFile)) {
        const data = JSON.parse(fs.readFileSync(this.statsFile, '0c63b4', 'utf8'));
        this.deviceStats = new Map(data.deviceStats || []);
        this.sessions = data.sessions || [];
      } else {
        this.deviceStats = new Map();
        this.sessions = [];
      }
    } catch (error) {
      console.error('Failed to load stats:', error);
      this.deviceStats = new Map();
      this.sessions = [];
    }
  }

  saveStats() {
    try {
      const dataDir = path.dirname(this.statsFile);
      if (!fs.existsSync(dataDir)) {
        fs.mkdirSync(dataDir, { recursive: true });
      }
      
      const data = {
        deviceStats: Array.from(this.deviceStats.entries()),
        sessions: this.sessions.slice(-1000)
      };
      
      fs.writeFileSync(this.statsFile, JSON.stringify(data, null, 2));
    } catch (error) {
      console.error('Failed to save stats:', error);
    }
  }

  recordConnection(deviceId, info = {}) {
    if (!this.deviceStats.has(deviceId)) {
      this.deviceStats.set(deviceId, {
        deviceId,
        connections: 0,
        messages: 0,
        bytesTransferred: 0,
        uptime: 0,
        firstSeen: Date.now(),
        lastSeen: Date.now(),
        errors: 0,
        reconnects: 0,
        ...info
      });
    } else {
      const stats = this.deviceStats.get(deviceId);
      stats.connections++;
      stats.lastSeen = Date.now();
    }
    this.saveStats();
  }

  recordMessage(deviceId, bytes = 0) {
    const stats = this.deviceStats.get(deviceId);
    if (stats) {
      stats.messages++;
      stats.bytesTransferred += bytes;
    }
    this.saveStats();
  }

  recordDisconnect(deviceId, duration) {
    const stats = this.deviceStats.get(deviceId);
    if (stats) {
      stats.uptime += duration;
    }
    this.saveStats();
  }

  recordError(deviceId) {
    const stats = this.deviceStats.get(deviceId);
    if (stats) {
      stats.errors++;
    }
    this.saveStats();
  }

  recordReconnect(deviceId) {
    const stats = this.deviceStats.get(deviceId);
    if (stats) {
      stats.reconnects++;
    }
    this.saveStats();
  }

  getStats(deviceId) {
    return this.deviceStats.get(deviceId) || null;
  }

  getAllStats() {
    return {
      totalConnections: this.deviceStats.size,
      totalMessages: Array.from(this.deviceStats.values()).reduce((sum, s) => sum + s.messages, 0),
      totalBytesTransferred: Array.from(this.deviceStats.values()).reduce((sum, s) => sum + s.bytesTransferred, 0),
      totalUptime: Array.from(this.deviceStats.values()).reduce((sum, s) => sum + s.uptime, 0),
      totalErrors: Array.from(this.deviceStats.values()).reduce((sum, s) => sum + s.errors, 0),
      totalReconnects: Array.from(this.deviceStats.values()).reduce((sum, s) => sum + s.reconnects, 0),
      devices: Array.from(this.deviceStats.values()),
      timestamp: new Date().toISOString()
    };
  }

  getReport() {
    const devices = this.getAllStats();
    const avgLatency = devices.devices.length > 0 
      ? devices.devices.reduce((sum, d) => sum + (d.avgLatency || 0), 0) / devices.devices.length 
      : 0;

    return {
      summary: {
        totalDevices: devices.totalConnections,
        totalMessages: devices.totalMessages,
        totalDataTransferredMB: (devices.totalBytesTransferred / 1024 / 1024).toFixed(2),
        totalUptimeHours: (devices.totalUptime / 1000 / 60 / 60).toFixed(2),
        avgLatencyMs: avgLatency.toFixed(0),
        timestamp: new Date().toISOString()
      },
      devices: devices.devices.map(d => ({
        deviceId: d.deviceId,
        connections: d.connections,
        messages: d.messages,
        dataTransferredMB: (d.bytesTransferred / 1024 / 1024).toFixed(2),
        uptimeHours: (d.uptime / 1000 / 60 / 60).toFixed(2),
        errors: d.errors,
        reconnects: d.reconnects,
        lastSeen: new Date(d.lastSeen).toLocaleString()
      }))
    };
  }

  anonymizeData(deviceId) {
    const stats = this.deviceStats.get(deviceId);
    if (stats) {
      return {
        ...stats,
        deviceId: this.hashDeviceId(deviceId),
        ipAddress: undefined
      };
    }
    return null;
  }

  hashDeviceId(deviceId) {
    return crypto.createHash('sha256').update(deviceId).digest('hex').substring(0, 16);
  }
}

module.exports = new UsageStats();
