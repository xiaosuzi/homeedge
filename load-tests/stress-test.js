/**
 * HomeEdge Stress Test Suite
 * Version: 1.0.0
 * Purpose: High-load stress testing with specific scenarios
 */

import http from 'k6/http';
import { check, sleep, group } from 'k6';
import { Counter, Trend, Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:3001';

const failures = new Counter('stress_test_failures');
const apiLatency = new Trend('api_latency');
const authLatency = new Trend('auth_latency');

const SCRIPT_VUS = parseInt(__ENV.VUS) || 100;
const DURATION = __ENV.DURATION || '30m';

export const options = {
  vus: SCRIPT_VUS,
  duration: DURATION,
  thresholds: {
    'api_latency': ['p(95)<1000', 'p(99)<2000'],
    'auth_latency': ['p(95)<500'],
    'stress_test_failures': ['count<100'],
  },
};

const registeredUsers = [];

function generateUser(index) {
  return {
    username: `stress_user_${index}_${Date.now()}`,
    email: `stress_${index}_${Date.now()}@test.com`,
    password: 'StressTest123!'
  };
}

function generateDevice(index) {
  return {
    name: `StressDevice_${index}_${Math.random().toString(36).substr(2, 6)}`,
    type: ['sensor', 'camera', 'switch', 'thermostat', 'lock'][index % 5],
    location: `Location_${index % 20}`,
  };
}

export default function() {
  const vuId = __VU;

  if (!registeredUsers[vuId]) {
    registerUser(vuId);
    sleep(1);
  }

  const token = registeredUsers[vuId];
  const headers = {
    'Content-Type': 'application/json',
    'Authorization': `Bearer ${token}`,
  };

  const action = Math.random();

  if (action < 0.4) {
    stressDeviceOperations(headers);
  } else if (action < 0.6) {
    stressBatchOperations(headers);
  } else if (action < 0.8) {
    stressSearchOperations(headers);
  } else {
    stressHealthCheck();
  }

  sleep(Math.random() * 3 + 1);
}

function registerUser(vuId) {
  const user = generateUser(vuId);

  const start = Date.now();
  const res = http.post(`${BASE_URL}/api/auth/register`, JSON.stringify(user), {
    headers: { 'Content-Type': 'application/json' },
  });
  authLatency.add(Date.now() - start);

  if (res.status === 201) {
    const loginRes = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({
      username: user.username,
      password: user.password,
    }), {
      headers: { 'Content-Type': 'application/json' },
    });

    if (loginRes.status === 200) {
      try {
        const data = JSON.parse(loginRes.body);
        registeredUsers[vuId] = data.token;
      } catch {}
    }
  }
}

function stressDeviceOperations(headers) {
  group('Stress - Device CRUD', () => {
    const deviceData = generateDevice(Math.floor(Math.random() * 10000));

    const createStart = Date.now();
    const createRes = http.post(`${BASE_URL}/api/devices`, JSON.stringify(deviceData), {
      headers,
    });
    apiLatency.add(Date.now() - createStart);

    if (createRes.status === 201) {
      try {
        const device = JSON.parse(createRes.body);
        const deviceId = device.device?.id || device.id;

        if (deviceId) {
          sleep(0.5);

          const getStart = Date.now();
          http.get(`${BASE_URL}/api/devices/${deviceId}`, { headers });
          apiLatency.add(Date.now() - getStart);

          sleep(0.5);

          const updateStart = Date.now();
          http.put(`${BASE_URL}/api/devices/${deviceId}`, JSON.stringify({
            status: 'online',
            value: Math.floor(Math.random() * 100)
          }), { headers });
          apiLatency.add(Date.now() - updateStart);
        }
      } catch {}
    } else {
      failures.add(1);
    }
  });
}

function stressBatchOperations(headers) {
  group('Stress - Batch Operations', () => {
    const devices = [];
    for (let i = 0; i < 20; i++) {
      devices.push(generateDevice(i));
    }

    const start = Date.now();
    const res = http.post(`${BASE_URL}/api/devices/batch`, JSON.stringify({ devices }), {
      headers,
      timeout: '60s',
    });
    apiLatency.add(Date.now() - start);

    if (res.status !== 200 && res.status !== 201) {
      failures.add(1);
    }
  });
}

function stressSearchOperations(headers) {
  group('Stress - Search', () => {
    const queries = ['device', 'sensor', 'camera', 'test', 'location'];

    for (let i = 0; i < 5; i++) {
      const query = queries[Math.floor(Math.random() * queries.length)];

      const start = Date.now();
      const res = http.get(`${BASE_URL}/api/search?q=${query}`, { headers });
      apiLatency.add(Date.now() - start);

      if (res.status !== 200) {
        failures.add(1);
      }

      sleep(0.2);
    }
  });
}

function stressHealthCheck() {
  group('Stress - Health Checks', () => {
    const start = Date.now();
    const res = http.get(`${BASE_URL}/api/health`);
    apiLatency.add(Date.now() - start);

    if (res.status !== 200) {
      failures.add(1);
    }

    sleep(0.5);

    const metricsStart = Date.now();
    http.get(`${BASE_URL}/api/metrics`);
    apiLatency.add(Date.now() - metricsStart);
  });
}
