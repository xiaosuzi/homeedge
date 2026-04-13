/**
 * HomeEdge Load Testing Suite
 * Version: 1.0.0
 * Tools: k6 (https://k6.io/docs/)
 * Usage: k6 run load-tests/scenarios.js
 */

import http from 'k6/http';
import ws from 'k6/ws';
import { check, sleep, group } from 'k6';
import { Rate, Trend, Counter, Gauge } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:3001';
const WS_URL = __ENV.WS_URL || 'ws://localhost:3001';

const errorRate = new Rate('errors');
const httpRequestDuration = new Trend('http_request_duration');
const wsMessageLatency = new Trend('ws_message_latency');

const authToken = { value: null };
const userId = { value: null };
const deviceIds = { value: [] };

export const options = {
  stages: [
    { duration: '2m', target: 10 },
    { duration: '5m', target: 50 },
    { duration: '5m', target: 100 },
    { duration: '5m', target: 200 },
    { duration: '5m', target: 500 },
    { duration: '5m', target: 1000 },
    { duration: '5m', target: 0 },
  ],
  thresholds: {
    'http_request_duration': ['p(95)<500', 'p(99)<1000'],
    'errors': ['rate<0.01'],
    'http_req_failed': ['rate<0.01'],
  },
  ext: {
    loadtest: {
      project: 'HomeEdge',
      scenario: 'full_load_test'
    }
  }
};

function login() {
  const credentials = {
    username: `loadtest_user_${Date.now()}`,
    email: `loadtest_${Date.now()}@example.com`,
    password: 'TestPassword123!'
  };

  const registerRes = http.post(`${BASE_URL}/api/auth/register`, JSON.stringify(credentials), {
    headers: { 'Content-Type': 'application/json' },
  });

  if (registerRes.status !== 201) {
    const loginRes = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({
      username: 'loadtest_user',
      password: 'TestPassword123!'
    }), {
      headers: { 'Content-Type': 'application/json' },
    });

    if (loginRes.status === 200) {
      const data = JSON.parse(loginRes.body);
      authToken.value = data.token;
      userId.value = data.user?.id;
      return loginRes.status === 200;
    }
    return false;
  }

  const loginRes = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({
    username: credentials.username,
    password: credentials.password
  }), {
    headers: { 'Content-Type': 'application/json' },
  });

  if (loginRes.status === 200) {
    const data = JSON.parse(loginRes.body);
    authToken.value = data.token;
    userId.value = data.user?.id;
    return true;
  }

  return false;
}

function getHeaders() {
  return {
    'Content-Type': 'application/json',
    'Authorization': `Bearer ${authToken.value}`,
  };
}

export function setup() {
  console.log('[Setup] Starting load test setup...');
  login();
  console.log('[Setup] Authentication completed');
  return { token: authToken.value, userId: userId.value };
}

export function handleSummary(data) {
  return {
    'stdout': textSummary(data, { indent: ' ', enableColors: true }),
    'summary.json': JSON.stringify(data, null, 2),
  };
}

function textSummary(data, options) {
  const indent = options.indent || '';
  let summary = '\n' + indent + '='.repeat(60) + '\n';
  summary += indent + 'HomeEdge Load Test Summary\n';
  summary += indent + '='.repeat(60) + '\n\n';

  summary += indent + 'HTTP Statistics:\n';
  summary += indent + '-----------------\n';
  const httpMetrics = data.metrics.http_req_duration;
  if (httpMetrics) {
    summary += indent + `  Average:     ${(httpMetrics.values.avg / 1000).toFixed(2)}s\n`;
    summary += indent + `  P95:         ${(httpMetrics.values['p(95)'] / 1000).toFixed(2)}s\n`;
    summary += indent + `  P99:         ${(httpMetrics.values['p(99)'] / 1000).toFixed(2)}s\n`;
    summary += indent + `  Max:         ${(httpMetrics.values.max / 1000).toFixed(2)}s\n`;
  }

  summary += '\n' + indent + 'Throughput:\n';
  summary += indent + '------------\n';
  const requests = data.metrics.http_reqs;
  if (requests) {
    summary += indent + `  Total:       ${requests.values.count} requests\n`;
    summary += indent + `  Rate:        ${requests.values.rate.toFixed(2)} req/s\n`;
  }

  summary += '\n' + indent + 'Error Rate:\n';
  summary += indent + '------------\n';
  const errors = data.metrics.errors;
  if (errors) {
    summary += indent + `  Rate:        ${(errors.values.rate * 100).toFixed(2)}%\n`;
  }

  summary += '\n' + indent + '='.repeat(60) + '\n';
  return summary;
}

export default function(data) {
  const scenario = Math.floor(Math.random() * 100);

  if (scenario < 30) {
    testDeviceList();
  } else if (scenario < 50) {
    testDeviceRegistration();
  } else if (scenario < 70) {
    testDeviceState();
  } else if (scenario < 85) {
    testSearch();
  } else if (scenario < 95) {
    testBatchOperations();
  } else {
    testWebSocket();
  }

  sleep(Math.random() * 2 + 0.5);
}

function testDeviceList() {
  group('Device List', () => {
    const start = Date.now();
    const res = http.get(`${BASE_URL}/api/devices`, { headers: getHeaders() });
    httpRequestDuration.add(Date.now() - start);

    check(res, {
      'device list status 200': (r) => r.status === 200,
      'device list has data': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body.success && Array.isArray(body.devices);
        } catch {
          return false;
        }
      },
    });

    if (res.status !== 200) {
      errorRate.add(1);
    } else {
      errorRate.add(0);
    }
  });
}

function testDeviceRegistration() {
  group('Device Registration', () => {
    const deviceData = {
      name: `LoadTestDevice_${Date.now()}_${Math.random().toString(36).substr(2, 6)}`,
      type: ['sensor', 'camera', 'switch', 'thermostat'][Math.floor(Math.random() * 4)],
      location: `Location_${Math.floor(Math.random() * 10)}`,
    };

    const start = Date.now();
    const res = http.post(`${BASE_URL}/api/devices`, JSON.stringify(deviceData), {
      headers: getHeaders(),
    });
    httpRequestDuration.add(Date.now() - start);

    check(res, {
      'device registration status 201': (r) => r.status === 201,
      'device has id': (r) => {
        try {
          const body = JSON.parse(r.body);
          return body.success && body.device?.id;
        } catch {
          return false;
        }
      },
    });

    if (res.status === 201) {
      try {
        const body = JSON.parse(res.body);
        if (body.device?.id) {
          deviceIds.value.push(body.device.id);
        }
      } catch {}
      errorRate.add(0);
    } else {
      errorRate.add(1);
    }
  });
}

function testDeviceState() {
  group('Device State Update', () => {
    if (deviceIds.value.length === 0) {
      return;
    }

    const deviceId = deviceIds.value[Math.floor(Math.random() * deviceIds.value.length)];
    const stateData = {
      power: Math.random() > 0.5 ? 'on' : 'off',
      value: Math.floor(Math.random() * 100),
    };

    const start = Date.now();
    const res = http.put(`${BASE_URL}/api/devices/${deviceId}/state`, JSON.stringify(stateData), {
      headers: getHeaders(),
    });
    httpRequestDuration.add(Date.now() - start);

    check(res, {
      'device state update status 200': (r) => r.status === 200,
    });

    errorRate.add(res.status !== 200 ? 1 : 0);
  });
}

function testSearch() {
  group('Search', () => {
    const query = ['device', 'sensor', 'camera', 'location', 'test'][Math.floor(Math.random() * 5)];

    const start = Date.now();
    const res = http.get(`${BASE_URL}/api/search?q=${query}`, { headers: getHeaders() });
    httpRequestDuration.add(Date.now() - start);

    check(res, {
      'search status 200': (r) => r.status === 200,
    });

    errorRate.add(res.status !== 200 ? 1 : 0);
  });
}

function testBatchOperations() {
  group('Batch Device Registration', () => {
    const devices = [];
    for (let i = 0; i < 10; i++) {
      devices.push({
        name: `BatchDevice_${Date.now()}_${Math.random().toString(36).substr(2, 6)}`,
        type: 'sensor',
        location: 'BatchTest',
      });
    }

    const start = Date.now();
    const res = http.post(`${BASE_URL}/api/devices/batch`, JSON.stringify({ devices }), {
      headers: getHeaders(),
    });
    httpRequestDuration.add(Date.now() - start);

    check(res, {
      'batch registration status 200': (r) => r.status === 200 || r.status === 201,
    });

    errorRate.add((res.status !== 200 && res.status !== 201) ? 1 : 0);
  });
}

function testWebSocket() {
  const url = `${WS_URL}/ws`;
  const params = { cookie: `token=${authToken.value}` };

  ws.connect(url, params, function(socket) {
    socket.on('open', function() {
      socket.send(JSON.stringify({
        type: 'auth',
        token: authToken.value
      }));
    });

    socket.on('message', function(data) {
      const msg = JSON.parse(data);
      if (msg.type === 'auth_success') {
        socket.setInterval(function() {
          socket.send(JSON.stringify({
            type: 'ping',
            timestamp: Date.now()
          }));
        }, 10000);

        socket.setTimeout(function() {
          socket.send(JSON.stringify({
            type: 'get_devices'
          }));
        }, 1000);
      }
    });

    socket.on('error', function(e) {
      errorRate.add(1);
    });

    socket.setTimeout(function() {
      socket.close();
    }, 30000);
  });

  check(socket, {
    'websocket connected': (s) => s !== null,
  });
}

export function teardown(data) {
  console.log('[Teardown] Cleaning up test data...');

  if (deviceIds.value.length > 0) {
    for (const deviceId of deviceIds.value) {
      http.del(`${BASE_URL}/api/devices/${deviceId}`, null, { headers: getHeaders() });
    }
  }

  console.log('[Teardown] Cleanup complete');
}
