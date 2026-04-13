const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

class ApiKeyManager {
  constructor() {
    this.keysFile = path.join(__dirname, '../data/api_keys.json');
    this.apiKeys = new Map();
    this.validKeys = new Map();
    this.loadKeys();
  }

  hashKey(key) {
    return crypto.createHash('sha256').update(key).digest('hex');
  }

  loadKeys() {
    try {
      if (fs.existsSync(this.keysFile)) {
        const data = JSON.parse(fs.readFileSync(this.keysFile, 'utf8'));
        this.apiKeys = new Map(data.apiKeys || []);
        this.validKeys = new Map(data.validKeys || []);
      }
    } catch (error) {
      console.error('Failed to load API keys:', error);
    }
  }

  saveKeys() {
    try {
      const dataDir = path.dirname(this.keysFile);
      if (!fs.existsSync(dataDir)) {
        fs.mkdirSync(dataDir, { recursive: true });
      }

      const data = {
        apiKeys: Array.from(this.apiKeys.entries()),
        validKeys: Array.from(this.validKeys.entries())
      };

      fs.writeFileSync(this.keysFile, JSON.stringify(data, null, 2));
    } catch (error) {
      console.error('Failed to save API keys:', error);
    }
  }

  generateKey(name, permissions = ['read']) {
    const keyId = 'key_' + crypto.randomBytes(8).toString('hex');
    const key = crypto.randomBytes(32).toString('hex');
    const keyHash = this.hashKey(key);

    const keyData = {
      id: keyId,
      name,
      permissions,
      createdAt: new Date().toISOString(),
      expiresAt: new Date(Date.now() + 365 * 24 * 60 * 60 * 1000).toISOString(),
      lastUsed: null,
      usageCount: 0
    };

    this.apiKeys.set(keyId, keyData);
    this.validKeys.set(keyHash, keyId);
    this.saveKeys();

    console.log(`[ApiKeyManager] API key generated for ${name}`);

    return { keyId, key, name, permissions };
  }

  validateKey(key) {
    const keyHash = this.hashKey(key);
    const keyId = this.validKeys.get(keyHash);
    if (!keyId) {
      return null;
    }

    const keyData = this.apiKeys.get(keyId);
    if (!keyData) {
      return null;
    }

    if (new Date() > new Date(keyData.expiresAt)) {
      this.validKeys.delete(keyHash);
      this.apiKeys.delete(keyId);
      this.saveKeys();
      console.log(`[ApiKeyManager] API key expired: ${keyId}`);
      return null;
    }

    keyData.lastUsed = new Date().toISOString();
    keyData.usageCount++;
    this.saveKeys();

    return keyData;
  }

  revokeKey(keyId) {
    const keyData = this.apiKeys.get(keyId);
    if (keyData) {
      const keyHash = Object.entries(this.validKeys).find(([hash, id]) => id === keyId)?.[0];
      if (keyHash) {
        this.validKeys.delete(keyHash);
      }
      this.apiKeys.delete(keyId);
      this.saveKeys();
      console.log(`[ApiKeyManager] API key revoked: ${keyId}`);
      return { success: true };
    }
    return { success: false, error: 'Key not found' };
  }

  getKey(keyId) {
    return this.apiKeys.get(keyId);
  }

  getAllKeys() {
    return Array.from(this.apiKeys.values()).map(k => ({
      id: k.id,
      name: k.name,
      permissions: k.permissions,
      createdAt: k.createdAt,
      expiresAt: k.expiresAt,
      lastUsed: k.lastUsed,
      usageCount: k.usageCount
    }));
  }

  middleware(req, res, next) {
    const apiKey = req.headers['x-api-key'];

    if (!apiKey) {
      return res.status(401).json({ error: 'API key required' });
    }

    const keyData = this.validateKey(apiKey);
    if (!keyData) {
      return res.status(403).json({ error: 'Invalid or expired API key' });
    }

    req.apiKeyData = keyData;
    next();
  }
}

module.exports = new ApiKeyManager();