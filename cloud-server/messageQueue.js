/**
 * HomeEdge Message Queue Manager with Prometheus Metrics
 * Version: 1.1.0
 * Features: RabbitMQ integration, monitoring, alerting
 */

const amqp = require('amqplib');
const config = require('./config');
const metrics = require('./prometheusMetrics');

class MessageQueueManager {
  constructor() {
    this.connection = null;
    this.channel = null;
    this.isConnected = false;
    this.isInitializing = false;
    this.reconnectAttempts = 0;
    this.maxReconnectAttempts = 10;
    this.reconnectDelay = 5000;
    this.consumers = new Map();
    this.queueStats = new Map();
    this.messageCount = 0;
    this.errorCount = 0;
    this.lastStatsUpdate = Date.now();
  }

  async initialize() {
    if (this.isInitializing) {
      return false;
    }

    this.isInitializing = true;
    const mqConfig = config.get('messageQueue');

    if (!mqConfig || !mqConfig.host) {
      console.log('[MQ] Message queue not configured, running in synchronous mode');
      console.log('[MQ] To enable RabbitMQ, add messageQueue configuration to config.js');
      this.isInitializing = false;
      return false;
    }

    try {
      const connectionUrl = mqConfig.password
        ? `amqp://${mqConfig.user}:${mqConfig.password}@${mqConfig.host}:${mqConfig.port}${mqConfig.vhost}`
        : `amqp://${mqConfig.user || 'guest'}:${mqConfig.password || 'guest'}@${mqConfig.host}:${mqConfig.port}${mqConfig.vhost}`;

      this.connection = await amqp.connect(connectionUrl);

      this.connection.on('error', (err) => {
        console.error('[MQ] Connection error:', err.message);
        this.isConnected = false;
        this.errorCount++;
      });

      this.connection.on('close', () => {
        console.log('[MQ] Connection closed');
        this.isConnected = false;
        this.scheduleReconnect();
      });

      this.channel = await this.connection.createChannel();

      this.channel.on('error', (err) => {
        console.error('[MQ] Channel error:', err.message);
        this.errorCount++;
      });

      this.channel.on('return', (msg) => {
        console.warn('[MQ] Message returned:', msg.fields.routingKey);
        this.errorCount++;
      });

      await this.setupExchangesAndQueues();
      await this.startMonitoring();

      this.isConnected = true;
      this.reconnectAttempts = 0;
      this.isInitializing = false;

      console.log(`[MQ] Connected to RabbitMQ at ${mqConfig.host}:${mqConfig.port}`);
      console.log(`[MQ] Queues: homeedge.usage.stats, homeedge.audit.logs, homeedge.notifications.*, homeedge.device.commands`);
      return true;
    } catch (error) {
      console.error('[MQ] Failed to connect:', error.message);
      this.errorCount++;
      this.isInitializing = false;
      this.scheduleReconnect();
      return false;
    }
  }

  async setupExchangesAndQueues() {
    const mqConfig = config.get('messageQueue');

    this.channel.assertExchange('homeedge.events', 'topic', { durable: true });
    this.channel.assertExchange('homeedge.commands', 'topic', { durable: true });
    this.channel.assertExchange('homeedge.notifications', 'fanout', { durable: true });

    const queues = [
      { name: 'homeedge.usage.stats', bindingKey: 'device.stats.#' },
      { name: 'homeedge.audit.logs', bindingKey: 'audit.#' },
      { name: 'homeedge.notifications.email', bindingKey: 'notification.email.#' },
      { name: 'homeedge.notifications.push', bindingKey: 'notification.push.#' },
      { name: 'homeedge.device.commands', bindingKey: 'command.#' },
      { name: 'homeedge.usage.processing', bindingKey: 'stats.processing.#' }
    ];

    for (const queue of queues) {
      await this.channel.assertQueue(queue.name, {
        durable: true,
        arguments: {
          'x-message-ttl': mqConfig.queueTtl || 86400000,
          'x-max-length': mqConfig.maxQueueLength || 100000
        }
      });
      await this.channel.bindQueue(queue.name, 'homeedge.events', queue.bindingKey);
      this.queueStats.set(queue.name, { messageCount: 0, consumerCount: 0 });
    }

    await this.channel.assertQueue('homeedge.commands.device', {
      durable: true,
      arguments: {
        'x-message-ttl': 300000
      }
    });
    await this.channel.bindQueue('homeedge.commands.device', 'homeedge.commands', 'device.#');
    this.queueStats.set('homeedge.commands.device', { messageCount: 0, consumerCount: 0 });
  }

  scheduleReconnect() {
    if (this.reconnectAttempts >= this.maxReconnectAttempts) {
      console.error('[MQ] Max reconnection attempts reached');
      return;
    }

    if (this.isInitializing) {
      return;
    }

    this.reconnectAttempts++;
    const delay = this.reconnectDelay * Math.min(this.reconnectAttempts, 5);
    console.log(`[MQ] Scheduling reconnect attempt ${this.reconnectAttempts}/${this.maxReconnectAttempts} in ${delay}ms`);

    setTimeout(() => {
      this.initialize();
    }, delay);
  }

  async startMonitoring() {
    setInterval(async () => {
      await this.collectQueueStats();
      this.updateMetrics();
    }, 30000);
  }

  async collectQueueStats() {
    if (!this.isConnected) return;

    try {
      for (const queueName of this.queueStats.keys()) {
        const result = await this.channel.checkQueue(queueName);
        this.queueStats.set(queueName, {
          messageCount: result.messageCount,
          consumerCount: result.consumerCount
        });
      }
      this.lastStatsUpdate = Date.now();
    } catch (error) {
      console.warn('[MQ] Failed to collect queue stats:', error.message);
    }
  }

  updateMetrics() {
    for (const [queueName, stats] of this.queueStats.entries()) {
      const queueLabel = queueName.replace('.', '_');
    }
  }

  async publishMessage(exchange, routingKey, message, options = {}) {
    this.messageCount++;

    if (!this.isConnected) {
      console.warn('[MQ] Not connected, message dropped:', routingKey);
      metrics.recordMqPublished(exchange, routingKey);
      return false;
    }

    try {
      const messageBuffer = Buffer.from(JSON.stringify(message));
      const publishOptions = {
        persistent: true,
        contentType: 'application/json',
        timestamp: Date.now(),
        ...options
      };

      this.channel.publish(exchange, routingKey, messageBuffer, publishOptions);
      metrics.recordMqPublished(exchange, routingKey);
      return true;
    } catch (error) {
      console.error('[MQ] Publish error:', error.message);
      this.errorCount++;
      return false;
    }
  }

  async sendToQueue(queueName, message, options = {}) {
    this.messageCount++;

    if (!this.isConnected) {
      console.warn('[MQ] Not connected, message dropped:', queueName);
      return false;
    }

    try {
      const messageBuffer = Buffer.from(JSON.stringify(message));
      const sendOptions = {
        persistent: true,
        contentType: 'application/json',
        timestamp: Date.now(),
        ...options
      };

      this.channel.sendToQueue(queueName, messageBuffer, sendOptions);
      return true;
    } catch (error) {
      console.error('[MQ] SendToQueue error:', error.message);
      this.errorCount++;
      return false;
    }
  }

  async consume(queueName, handler, options = {}) {
    if (!this.isConnected) {
      console.error('[MQ] Cannot consume: not connected');
      return false;
    }

    try {
      const consumerTag = await this.channel.consume(queueName, async (msg) => {
        if (!msg) return;

        try {
          const content = JSON.parse(msg.content.toString());
          await handler(content, msg);
          this.channel.ack(msg);
          metrics.recordMqConsumed(queueName);
        } catch (error) {
          console.error(`[MQ] Consumer error for ${queueName}:`, error.message);
          this.errorCount++;
          this.channel.nack(msg, false, options.requeue !== false);
        }
      }, { noAck: false });

      this.consumers.set(queueName, consumerTag.consumerTag);
      console.log(`[MQ] Consumer started for queue: ${queueName}`);
      return true;
    } catch (error) {
      console.error('[MQ] Consume error:', error.message);
      this.errorCount++;
      return false;
    }
  }

  async cancelConsumer(queueName) {
    if (!this.isConnected) return false;

    const consumerTag = this.consumers.get(queueName);
    if (consumerTag) {
      await this.channel.cancel(consumerTag);
      this.consumers.delete(queueName);
      return true;
    }
    return false;
  }

  async publishDeviceCommand(deviceId, command, params = {}) {
    return this.publishMessage('homeedge.commands', `device.${deviceId}`, {
      type: 'command',
      deviceId,
      command,
      params,
      timestamp: Date.now()
    });
  }

  async publishDeviceStats(deviceId, stats) {
    return this.publishMessage('homeedge.events', `device.stats.${deviceId}`, {
      type: 'stats',
      deviceId,
      stats,
      timestamp: Date.now()
    });
  }

  async publishAuditLog(userId, action, resourceType, resourceId, details = {}) {
    return this.publishMessage('homeedge.events', `audit.${action}`, {
      type: 'audit',
      userId,
      action,
      resourceType,
      resourceId,
      details,
      timestamp: Date.now()
    });
  }

  async publishNotification(userId, notificationType, content) {
    return this.publishMessage('homeedge.notifications', '', {
      type: 'notification',
      userId,
      notificationType,
      content,
      timestamp: Date.now()
    });
  }

  async publishUsageStats(deviceId, data) {
    return this.sendToQueue('homeedge.usage.processing', {
      deviceId,
      ...data,
      timestamp: Date.now()
    });
  }

  getQueueStats() {
    if (!this.isConnected) {
      return {
        connected: false,
        messageCount: this.messageCount,
        errorCount: this.errorCount,
        reconnectAttempts: this.reconnectAttempts
      };
    }

    const queueInfo = {};
    for (const [queueName, stats] of this.queueStats.entries()) {
      queueInfo[queueName] = stats;
    }

    return {
      connected: this.isConnected,
      consumers: this.consumers.size,
      reconnectAttempts: this.reconnectAttempts,
      messageCount: this.messageCount,
      errorCount: this.errorCount,
      queues: queueInfo,
      lastStatsUpdate: this.lastStatsUpdate
    };
  }

  async healthCheck() {
    if (!this.isConnected) {
      return {
        healthy: false,
        status: 'Not connected',
        errorCount: this.errorCount,
        reconnectAttempts: this.reconnectAttempts
      };
    }

    try {
      const result = await this.channel.checkQueue('homeedge.usage.stats');
      return {
        healthy: true,
        status: 'Connected',
        queue: 'homeedge.usage.stats',
        messageCount: result.messageCount,
        consumerCount: result.consumerCount,
        errorCount: this.errorCount
      };
    } catch (error) {
      return {
        healthy: false,
        status: error.message,
        errorCount: this.errorCount
      };
    }
  }

  async shutdown() {
    console.log('[MQ] Shutting down...');

    for (const [queueName] of this.consumers) {
      await this.cancelConsumer(queueName);
    }

    if (this.channel) {
      await this.channel.close();
    }

    if (this.connection) {
      await this.connection.close();
    }

    this.isConnected = false;
    console.log('[MQ] Shutdown complete');
  }
}

const messageQueueManager = new MessageQueueManager();

module.exports = messageQueueManager;
