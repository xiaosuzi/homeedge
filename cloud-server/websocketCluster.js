/**
 * HomeEdge WebSocket Cluster Manager
 * Version: 1.0.0
 * Purpose: Enable horizontal scaling of WebSocket connections using Redis Pub/Sub
 */

const config = require('../config');
const { createClient } = require('redis');

class WebSocketClusterManager {
  constructor() {
    this.isMaster = false;
    this.instanceId = this.generateInstanceId();
    this.redisClient = null;
    this.subscriber = null;
    this.publisher = null;
    this.localConnections = new Map();
    this.channel = 'homeedge:websocket:cluster';
    this.heartbeatInterval = null;
    this.instanceTimeout = 30000;
  }

  generateInstanceId() {
    return `instance_${process.pid}_${Date.now()}_${Math.random().toString(36).substr(2, 9)}`;
  }

  async initialize() {
    const redisConfig = config.get('redis');

    if (!redisConfig.host) {
      console.log('[Cluster] Redis not configured, running in single-instance mode');
      this.isMaster = true;
      return false;
    }

    try {
      const redisUrl = redisConfig.password
        ? `redis://:${redisConfig.password}@${redisConfig.host}:${redisConfig.port}`
        : `redis://${redisConfig.host}:${redisConfig.port}`;

      this.redisClient = createClient({ url: redisUrl });
      this.subscriber = this.redisClient.duplicate();
      this.publisher = this.redisClient.duplicate();

      this.redisClient.on('error', (err) => console.error('[Cluster] Redis client error:', err));
      this.subscriber.on('error', (err) => console.error('[Cluster] Subscriber error:', err));
      this.publisher.on('error', (err) => console.error('[Cluster] Publisher error:', err));

      await Promise.all([
        this.redisClient.connect(),
        this.subscriber.connect(),
        this.publisher.connect()
      ]);

      console.log(`[Cluster] Connected to Redis at ${redisConfig.host}:${redisConfig.port}`);

      await this.subscribeToClusterEvents();
      await this.registerInstance();
      await this.startHeartbeat();

      this.isMaster = true;
      return true;
    } catch (error) {
      console.error('[Cluster] Failed to connect to Redis:', error.message);
      this.isMaster = true;
      return false;
    }
  }

  async registerInstance() {
    const instanceKey = `homeedge:cluster:instance:${this.instanceId}`;
    await this.redisClient.set(instanceKey, JSON.stringify({
      id: this.instanceId,
      pid: process.pid,
      startedAt: Date.now(),
      connectionCount: 0,
      lastHeartbeat: Date.now()
    }), { EX: 60 });

    console.log(`[Cluster] Registered instance: ${this.instanceId}`);
  }

  async startHeartbeat() {
    this.heartbeatInterval = setInterval(async () => {
      try {
        const instanceKey = `homeedge:cluster:instance:${this.instanceId}`;
        await this.redisClient.set(instanceKey, JSON.stringify({
          id: this.instanceId,
          pid: process.pid,
          startedAt: Date.now(),
          connectionCount: this.localConnections.size,
          lastHeartbeat: Date.now()
        }), { EX: 60 });

        await this.cleanupStaleInstances();
      } catch (error) {
        console.error('[Cluster] Heartbeat error:', error.message);
      }
    }, 10000);
  }

  async cleanupStaleInstances() {
    const pattern = 'homeedge:cluster:instance:*';
    const keys = await this.redisClient.keys(pattern);

    for (const key of keys) {
      const data = await this.redisClient.get(key);
      if (data) {
        const instance = JSON.parse(data);
        if (Date.now() - instance.lastHeartbeat > this.instanceTimeout) {
          await this.redisClient.del(key);
          console.log(`[Cluster] Removed stale instance: ${instance.id}`);
        }
      }
    }
  }

  async subscribeToClusterEvents() {
    await this.subscriber.subscribe(this.channel, (message) => {
      this.handleClusterMessage(JSON.parse(message));
    });
  }

  handleClusterMessage(message) {
    const { type, fromInstance, data } = message;

    if (fromInstance === this.instanceId) return;

    switch (type) {
      case 'device_connected':
        this.notifyDeviceConnected(data);
        break;
      case 'device_disconnected':
        this.notifyDeviceDisconnected(data);
        break;
      case 'controller_connected':
        this.notifyControllerConnected(data);
        break;
      case 'controller_disconnected':
        this.notifyControllerDisconnected(data);
        break;
      case 'command':
        this.handleRemoteCommand(data);
        break;
      case 'broadcast':
        this.handleBroadcast(data);
        break;
    }
  }

  notifyDeviceConnected(data) {
    console.log(`[Cluster] Device connected on another instance: ${data.deviceId}`);
  }

  notifyDeviceDisconnected(data) {
    console.log(`[Cluster] Device disconnected on another instance: ${data.deviceId}`);
  }

  notifyControllerConnected(data) {
    console.log(`[Cluster] Controller connected on another instance: ${data.controllerId}`);
  }

  notifyControllerDisconnected(data) {
    console.log(`[Cluster] Controller disconnected on another instance: ${data.controllerId}`);
  }

  handleRemoteCommand(data) {
    console.log(`[Cluster] Received remote command for device: ${data.deviceId}`);
  }

  handleBroadcast(data) {
    console.log(`[Cluster] Received broadcast: ${data.type}`);
  }

  async broadcastToCluster(type, data) {
    if (!this.publisher) return;

    const message = {
      type,
      fromInstance: this.instanceId,
      data,
      timestamp: Date.now()
    };

    await this.publisher.publish(this.channel, JSON.stringify(message));
  }

  async registerDevice(deviceId, ws, userData) {
    this.localConnections.set(deviceId, {
      ws,
      type: 'device',
      userId: userData.userId,
      connectedAt: Date.now(),
      instanceId: this.instanceId
    });

    await this.storeConnectionInRedis(deviceId, 'device', userData);
    await this.broadcastToCluster('device_connected', { deviceId, userId: userData.userId });

    await this.updateConnectionCount();
    return true;
  }

  async registerController(controllerId, ws, userData) {
    this.localConnections.set(controllerId, {
      ws,
      type: 'controller',
      userId: userData.userId,
      connectedAt: Date.now(),
      instanceId: this.instanceId
    });

    await this.storeConnectionInRedis(controllerId, 'controller', userData);
    await this.broadcastToCluster('controller_connected', { controllerId, userId: userData.userId });

    await this.updateConnectionCount();
    return true;
  }

  async unregisterDevice(deviceId) {
    const conn = this.localConnections.get(deviceId);
    if (conn) {
      this.localConnections.delete(deviceId);
      await this.removeConnectionFromRedis(deviceId);
      await this.broadcastToCluster('device_disconnected', { deviceId });
      await this.updateConnectionCount();
    }
  }

  async unregisterController(controllerId) {
    const conn = this.localConnections.get(controllerId);
    if (conn) {
      this.localConnections.delete(controllerId);
      await this.removeConnectionFromRedis(controllerId);
      await this.broadcastToCluster('controller_disconnected', { controllerId });
      await this.updateConnectionCount();
    }
  }

  async storeConnectionInRedis(connectionId, type, userData) {
    const key = `homeedge:connection:${type}:${connectionId}`;
    const data = {
      instanceId: this.instanceId,
      type,
      userId: userData.userId,
      connectedAt: Date.now(),
      lastActivity: Date.now()
    };

    await this.redisClient.set(key, JSON.stringify(data), { EX: 86400 });
  }

  async removeConnectionFromRedis(connectionId) {
    const patterns = [
      `homeedge:connection:device:${connectionId}`,
      `homeedge:connection:controller:${connectionId}`
    ];

    for (const pattern of patterns) {
      await this.redisClient.del(pattern);
    }
  }

  async getConnectionFromRedis(connectionId) {
    const patterns = [
      `homeedge:connection:device:${connectionId}`,
      `homeedge:connection:controller:${connectionId}`
    ];

    for (const pattern of patterns) {
      const data = await this.redisClient.get(pattern);
      if (data) return JSON.parse(data);
    }
    return null;
  }

  async findConnectionLocation(connectionId) {
    const connectionData = await this.getConnectionFromRedis(connectionId);
    if (!connectionData) return null;

    const instanceKey = `homeedge:cluster:instance:${connectionData.instanceId}`;
    const instanceData = await this.redisClient.get(instanceKey);

    if (!instanceData) return null;

    return JSON.parse(instanceData);
  }

  async sendCommandToDevice(deviceId, command) {
    const location = await this.findConnectionLocation(deviceId);

    if (!location) {
      return { success: false, error: 'Device not connected' };
    }

    if (location.id === this.instanceId) {
      const conn = this.localConnections.get(deviceId);
      if (conn && conn.ws.readyState === 1) {
        conn.ws.send(JSON.stringify(command));
        return { success: true };
      }
      return { success: false, error: 'Device connection lost' };
    }

    await this.broadcastToCluster('command', {
      targetDeviceId: deviceId,
      command
    });

    return { success: true, message: 'Command forwarded to cluster' };
  }

  async broadcastToDevices(filter, message) {
    const localRecipients = [];

    for (const [id, conn] of this.localConnections) {
      if (conn.type === 'device' && filter(conn)) {
        if (conn.ws.readyState === 1) {
          conn.ws.send(JSON.stringify(message));
          localRecipients.push(id);
        }
      }
    }

    await this.broadcastToCluster('broadcast', {
      filter: { type: 'device' },
      message,
      sentFrom: this.instanceId,
      localCount: localRecipients.length
    });

    return {
      localCount: localRecipients.length,
      totalSent: localRecipients.length
    };
  }

  async updateConnectionCount() {
    const instanceKey = `homeedge:cluster:instance:${this.instanceId}`;
    const data = await this.redisClient.get(instanceKey);

    if (data) {
      const instance = JSON.parse(data);
      instance.connectionCount = this.localConnections.size;
      instance.lastHeartbeat = Date.now();
      await this.redisClient.set(instanceKey, JSON.stringify(instance), { EX: 60 });
    }
  }

  async getClusterStats() {
    const pattern = 'homeedge:cluster:instance:*';
    const keys = await this.redisClient.keys(pattern);
    const instances = [];

    for (const key of keys) {
      const data = await this.redisClient.get(key);
      if (data) {
        instances.push(JSON.parse(data));
      }
    }

    const totalConnections = instances.reduce((sum, inst) => sum + inst.connectionCount, 0);

    return {
      totalInstances: instances.length,
      totalConnections,
      instances,
      currentInstance: {
        id: this.instanceId,
        connections: this.localConnections.size
      }
    };
  }

  isDeviceConnectedLocally(deviceId) {
    const conn = this.localConnections.get(deviceId);
    return conn && conn.ws.readyState === 1;
  }

  isControllerConnectedLocally(controllerId) {
    const conn = this.localConnections.get(controllerId);
    return conn && conn.ws.readyState === 1;
  }

  getLocalConnectionCount() {
    return this.localConnections.size;
  }

  getLocalDeviceCount() {
    let count = 0;
    for (const conn of this.localConnections.values()) {
      if (conn.type === 'device') count++;
    }
    return count;
  }

  getLocalControllerCount() {
    let count = 0;
    for (const conn of this.localConnections.values()) {
      if (conn.type === 'controller') count++;
    }
    return count;
  }

  async shutdown() {
    console.log(`[Cluster] Shutting down instance: ${this.instanceId}`);

    if (this.heartbeatInterval) {
      clearInterval(this.heartbeatInterval);
    }

    for (const [id] of this.localConnections) {
      await this.unregisterDevice(id);
      await this.unregisterController(id);
    }

    const instanceKey = `homeedge:cluster:instance:${this.instanceId}`;
    await this.redisClient.del(instanceKey);

    if (this.subscriber) await this.subscriber.quit();
    if (this.publisher) await this.publisher.quit();
    if (this.redisClient) await this.redisClient.quit();

    console.log('[Cluster] Shutdown complete');
  }
}

const clusterManager = new WebSocketClusterManager();

module.exports = clusterManager;