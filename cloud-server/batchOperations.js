const crypto = require('crypto');

class BatchOperationManager {
  constructor(deviceConnections, sendToDevice) {
    this.deviceConnections = deviceConnections;
    this.sendToDevice = sendToDevice;
    this.operations = new Map();
    this.userOperations = new Map();
  }

  executeBatchOperation(type, deviceIds, params = {}, userId = null) {
    const operationId = 'op_' + crypto.randomBytes(8).toString('hex');

    const operation = {
      id: operationId,
      type,
      deviceIds,
      params,
      userId,
      status: 'pending',
      progress: 0,
      results: [],
      startedAt: Date.now(),
      completedAt: null
    };

    this.operations.set(operationId, operation);

    if (userId) {
      if (!this.userOperations.has(userId)) {
        this.userOperations.set(userId, new Set());
      }
      this.userOperations.get(userId).add(operationId);
    }

    setImmediate(() => this.processOperation(operationId));

    console.log(`[BatchOperationManager] Operation started: ${type} (${operationId}) to ${deviceIds.length} devices by user ${userId || 'system'}`);

    return operationId;
  }

  validateUserDeviceAccess(userId, deviceId, globalDevices) {
    if (!userId) return true;

    const device = globalDevices.get(deviceId);
    if (!device) return false;

    return device.userId === userId;
  }

  async processOperation(operationId) {
    const operation = this.operations.get(operationId);
    if (!operation) return;

    const { type, deviceIds, params, userId } = operation;
    const total = deviceIds.length;
    let completed = 0;
    const results = [];

    const globalDevices = require('./server').getDevicesMap?.() || new Map();

    for (const deviceId of deviceIds) {
      try {
        if (userId && !this.validateUserDeviceAccess(userId, deviceId, globalDevices)) {
          results.push({
            deviceId,
            success: false,
            error: 'Access denied: device does not belong to user'
          });
          completed++;
          continue;
        }

        const ws = this.deviceConnections.get(deviceId);

        if (ws && ws.readyState === 1) {
          const message = { type, ...params };
          ws.send(JSON.stringify(message));

          results.push({
            deviceId,
            success: true,
            timestamp: new Date().toISOString()
          });

          console.log(`[BatchOperationManager] Command sent to ${deviceId}`);
        } else {
          results.push({
            deviceId,
            success: false,
            error: 'Device offline'
          });
        }
      } catch (error) {
        results.push({
          deviceId,
          success: false,
          error: error.message
        });
      }

      completed++;
      operation.progress = Math.round((completed / total) * 100);
      operation.results = results;

      this.broadcastProgress(operation);
    }

    operation.status = 'completed';
    operation.completedAt = new Date().toISOString();

    console.log(`[BatchOperationManager] Operation ${operationId} completed: ${completed}/${total} devices`);

    if (userId && this.userOperations.has(userId)) {
      this.userOperations.get(userId).delete(operationId);
    }
  }

  broadcastProgress(operation) {
    if (operation.callback) {
      operation.callback(operation);
    }
  }

  getOperation(operationId) {
    return this.operations.get(operationId);
  }

  getOperationForUser(userId, operationId) {
    const operation = this.operations.get(operationId);
    if (!operation) return null;

    if (operation.userId !== userId) {
      return null;
    }

    return operation;
  }

  getAllOperations() {
    return Array.from(this.operations.values());
  }

  getUserOperations(userId) {
    const operationIds = this.userOperations.get(userId);
    if (!operationIds) return [];

    return Array.from(operationIds)
      .map(id => this.operations.get(id))
      .filter(Boolean);
  }

  cancelOperation(operationId, userId = null) {
    const operation = this.operations.get(operationId);
    if (!operation) {
      return { success: false, error: 'Operation not found' };
    }

    if (userId && operation.userId !== userId) {
      return { success: false, error: 'Access denied: operation belongs to different user' };
    }

    if (operation.status === 'pending') {
      operation.status = 'cancelled';
      operation.completedAt = new Date().toISOString();
      console.log(`[BatchOperationManager] Operation cancelled: ${operationId}`);
      return { success: true };
    }
    return { success: false, error: 'Operation not in pending status' };
  }
}

module.exports = BatchOperationManager;