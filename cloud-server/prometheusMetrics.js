/**
 * HomeEdge Prometheus Metrics
 * Version: 1.0.0
 * Purpose: Expose Prometheus metrics for monitoring
 */

const client = require('prom-client');
const config = require('./config');

const register = new client.Registry();

client.collectDefaultMetrics({ register });

const httpRequestDuration = new client.Histogram({
  name: 'http_request_duration_seconds',
  help: 'Duration of HTTP requests in seconds',
  labelNames: ['method', 'route', 'status_code'],
  buckets: [0.01, 0.05, 0.1, 0.25, 0.5, 1, 2.5, 5, 10]
});
register.registerMetric(httpRequestDuration);

const httpRequestsTotal = new client.Counter({
  name: 'http_requests_total',
  help: 'Total number of HTTP requests',
  labelNames: ['method', 'route', 'status_code']
});
register.registerMetric(httpRequestsTotal);

const activeWebsocketConnections = new client.Gauge({
  name: 'homeedge_websocket_connections',
  help: 'Number of active WebSocket connections',
  labelNames: ['type']
});
register.registerMetric(activeWebsocketConnections);

const devicesConnected = new client.Gauge({
  name: 'homeedge_devices_connected',
  help: 'Number of connected devices'
});
register.registerMetric(devicesConnected);

const controllersConnected = new client.Gauge({
  name: 'homeedge_controllers_connected',
  help: 'Number of connected controllers'
});
register.registerMetric(controllersConnected);

const bytesTransferred = new client.Counter({
  name: 'homeedge_bytes_transferred_total',
  help: 'Total bytes transferred through WebSocket',
  labelNames: ['direction']
});
register.registerMetric(bytesTransferred);

const cacheHits = new client.Counter({
  name: 'homeedge_cache_hits_total',
  help: 'Total number of cache hits',
  labelNames: ['cache_type']
});
register.registerMetric(cacheHits);

const cacheMisses = new client.Counter({
  name: 'homeedge_cache_misses_total',
  help: 'Total number of cache misses',
  labelNames: ['cache_type']
});
register.registerMetric(cacheMisses);

const databaseQueryDuration = new client.Histogram({
  name: 'homeedge_db_query_duration_seconds',
  help: 'Duration of database queries in seconds',
  labelNames: ['operation', 'table'],
  buckets: [0.001, 0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1]
});
register.registerMetric(databaseQueryDuration);

const databaseConnections = new client.Gauge({
  name: 'homeedge_db_connections',
  help: 'Number of database connections',
  labelNames: ['pool', 'state']
});
register.registerMetric(databaseConnections);

const mqMessagesPublished = new client.Counter({
  name: 'homeedge_mq_messages_published_total',
  help: 'Total messages published to message queue',
  labelNames: ['exchange', 'routing_key']
});
register.registerMetric(mqMessagesPublished);

const mqMessagesConsumed = new client.Counter({
  name: 'homeedge_mq_messages_consumed_total',
  help: 'Total messages consumed from message queue',
  labelNames: ['queue']
});
register.registerMetric(mqMessagesConsumed);

const authAttempts = new client.Counter({
  name: 'homeedge_auth_attempts_total',
  help: 'Total authentication attempts',
  labelNames: ['result']
});
register.registerMetric(authAttempts);

const sessionActive = new client.Gauge({
  name: 'homeedge_active_sessions',
  help: 'Number of active user sessions'
});
register.registerMetric(sessionActive);

const batchOperationsActive = new client.Gauge({
  name: 'homeedge_batch_operations_active',
  help: 'Number of active batch operations'
});
register.registerMetric(batchOperationsActive);

const batchOperationsDuration = new client.Histogram({
  name: 'homeedge_batch_operations_duration_seconds',
  help: 'Duration of batch operations in seconds',
  labelNames: ['operation_type'],
  buckets: [0.1, 0.5, 1, 2.5, 5, 10, 30, 60]
});
register.registerMetric(batchOperationsDuration);

function recordHttpRequest(method, route, statusCode, durationSeconds) {
  httpRequestDuration.labels(method, route, statusCode.toString()).observe(durationSeconds);
  httpRequestsTotal.labels(method, route, statusCode.toString()).inc();
}

function setWebsocketConnections(type, count) {
  activeWebsocketConnections.labels(type).set(count);
}

function setDevicesConnected(count) {
  devicesConnected.set(count);
}

function setControllersConnected(count) {
  controllersConnected.set(count);
}

function recordBytesTransferred(direction, bytes) {
  bytesTransferred.labels(direction).inc(bytes);
}

function recordCacheHit(cacheType) {
  cacheHits.labels(cacheType).inc();
}

function recordCacheMiss(cacheType) {
  cacheMisses.labels(cacheType).inc();
}

function recordDbQuery(operation, table, durationSeconds) {
  databaseQueryDuration.labels(operation, table).observe(durationSeconds);
}

function setDbConnections(pool, state, count) {
  databaseConnections.labels(pool, state).set(count);
}

function recordMqPublished(exchange, routingKey) {
  mqMessagesPublished.labels(exchange, routingKey).inc();
}

function recordMqConsumed(queue) {
  mqMessagesConsumed.labels(queue).inc();
}

function recordAuthAttempt(success) {
  authAttempts.labels(success ? 'success' : 'failure').inc();
}

function setActiveSessions(count) {
  sessionActive.set(count);
}

function setActiveBatchOperations(count) {
  batchOperationsActive.set(count);
}

function recordBatchOperationDuration(operationType, durationSeconds) {
  batchOperationsDuration.labels(operationType).observe(durationSeconds);
}

function getMetrics() {
  return register.metrics();
}

function getContentType() {
  return register.contentType;
}

module.exports = {
  register,
  recordHttpRequest,
  setWebsocketConnections,
  setDevicesConnected,
  setControllersConnected,
  recordBytesTransferred,
  recordCacheHit,
  recordCacheMiss,
  recordDbQuery,
  setDbConnections,
  recordMqPublished,
  recordMqConsumed,
  recordAuthAttempt,
  setActiveSessions,
  setActiveBatchOperations,
  recordBatchOperationDuration,
  getMetrics,
  getContentType
};
