/**
 * HomeEdge Message Queue Worker
 * Version: 1.0.0
 * Purpose: Process async tasks from RabbitMQ
 */

const messageQueue = require('./messageQueue');
const database = require('./database');
const config = require('./config');
const logger = require('./logger');

class MessageWorker {
  constructor() {
    this.isRunning = false;
    this.processedCount = 0;
  }

  async start() {
    console.log('[Worker] Starting message queue worker...');

    const connected = await messageQueue.initialize();
    if (!connected) {
      console.error('[Worker] Failed to connect to message queue');
      process.exit(1);
    }

    await this.startConsumers();
    this.isRunning = true;

    console.log('[Worker] Message queue worker started');
    this.startStatsReporting();
  }

  async startConsumers() {
    await messageQueue.consume('homeedge.usage.processing', async (msg) => {
      await this.processUsageStats(msg);
    });

    await messageQueue.consume('homeedge.audit.logs', async (msg) => {
      await this.processAuditLog(msg);
    });

    await messageQueue.consume('homeedge.notifications.email', async (msg) => {
      await this.processEmailNotification(msg);
    });

    await messageQueue.consume('homeedge.notifications.push', async (msg) => {
      await this.processPushNotification(msg);
    });

    await messageQueue.consume('homeedge.device.commands', async (msg) => {
      await this.processDeviceCommand(msg);
    });

    console.log('[Worker] All consumers started');
  }

  async processUsageStats(msg) {
    try {
      const { deviceId, connections = 1, messages = 0, bytesTransferred = 0 } = msg;

      await database.recordUsage(deviceId, {
        connections,
        messages,
        bytesTransferred
      });

      this.processedCount++;
      console.log(`[Worker] Processed usage stats for device: ${deviceId}`);
    } catch (error) {
      console.error('[Worker] Error processing usage stats:', error.message);
      throw error;
    }
  }

  async processAuditLog(msg) {
    try {
      const { userId, action, resourceType, resourceId, details, timestamp } = msg;

      await database.createAuditLog({
        userId,
        action,
        resourceType,
        resourceId,
        details,
        ipAddress: details?.ipAddress || 'system',
        userAgent: details?.userAgent || 'worker'
      });

      this.processedCount++;
      console.log(`[Worker] Processed audit log: ${action}`);
    } catch (error) {
      console.error('[Worker] Error processing audit log:', error.message);
      throw error;
    }
  }

  async processEmailNotification(msg) {
    try {
      const { userId, notificationType, content } = msg;
      console.log(`[Worker] Processing email notification for user: ${userId}, type: ${notificationType}`);
      this.processedCount++;
    } catch (error) {
      console.error('[Worker] Error processing email notification:', error.message);
      throw error;
    }
  }

  async processPushNotification(msg) {
    try {
      const { userId, notificationType, content } = msg;
      console.log(`[Worker] Processing push notification for user: ${userId}, type: ${notificationType}`);
      this.processedCount++;
    } catch (error) {
      console.error('[Worker] Error processing push notification:', error.message);
      throw error;
    }
  }

  async processDeviceCommand(msg) {
    try {
      const { deviceId, command, params } = msg;
      console.log(`[Worker] Processing device command: ${command} for device: ${deviceId}`);
      this.processedCount++;
    } catch (error) {
      console.error('[Worker] Error processing device command:', error.message);
      throw error;
    }
  }

  startStatsReporting() {
    setInterval(() => {
      if (this.processedCount > 0) {
        console.log(`[Worker] Processed ${this.processedCount} messages in last interval`);
        this.processedCount = 0;
      }
    }, 60000);
  }

  async shutdown() {
    console.log('[Worker] Shutting down...');
    this.isRunning = false;
    await messageQueue.shutdown();
    await database.disconnect();
    console.log('[Worker] Shutdown complete');
  }
}

const worker = new MessageWorker();

process.on('SIGTERM', async () => {
  await worker.shutdown();
  process.exit(0);
});

process.on('SIGINT', async () => {
  await worker.shutdown();
  process.exit(0);
});

if (require.main === module) {
  worker.start().catch(error => {
    console.error('[Worker] Failed to start:', error);
    process.exit(1);
  });
}

module.exports = worker;