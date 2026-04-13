/**
 * TURN Credentials Generator
 * Version: 1.0.0
 * Purpose: Generate time-limited credentials for TURN server
 */

const crypto = require('crypto');

class TurnCredentialGenerator {
  constructor(options = {}) {
    this.secret = options.secret || process.env.TURN_STATIC_AUTH_SECRET || 'default-secret';
    this.defaultTtl = options.ttl || 86400;
  }

  generateUsername(expiresInSeconds = null) {
    const expirationTime = Math.floor(Date.now() / 1000) + (expiresInSeconds || this.defaultTtl);
    return `${expirationTime}:${this.generateRandomString(16)}`;
  }

  generatePassword(username) {
    const hmac = crypto.createHmac('sha1', this.secret);
    hmac.update(username);
    return hmac.digest('base64');
  }

  generateCredentials(expiresInSeconds = null) {
    const username = this.generateUsername(expiresInSeconds);
    const password = this.generatePassword(username);

    return {
      username,
      password,
      expiresIn: expiresInSeconds || this.defaultTtl
    };
  }

  generateRandomString(length) {
    const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789';
    let result = '';
    const randomBytes = crypto.randomBytes(length);

    for (let i = 0; i < length; i++) {
      result += chars[randomBytes[i] % chars.length];
    }

    return result;
  }

  validateCredentials(username, password) {
    const parts = username.split(':');
    if (parts.length !== 2) {
      return { valid: false, error: 'Invalid username format' };
    }

    const [expirationTimeStr, randomStr] = parts;
    const expirationTime = parseInt(expirationTimeStr, 10);

    if (isNaN(expirationTime)) {
      return { valid: false, error: 'Invalid expiration time' };
    }

    const currentTime = Math.floor(Date.now() / 1000);
    if (currentTime > expirationTime) {
      return { valid: false, error: 'Credentials expired' };
    }

    const expectedPassword = this.generatePassword(username);
    if (password !== expectedPassword) {
      return { valid: false, error: 'Invalid password' };
    }

    return { valid: true, expiresAt: expirationTime };
  }

  getIceServers() {
    const credentials = this.generateCredentials();

    return [
      {
        urls: 'stun:stun.l.google.com:19302'
      },
      {
        urls: `turn:${process.env.TURN_SERVER_HOST || 'localhost'}:3478`,
        username: credentials.username,
        credential: credentials.password
      }
    ];
  }
}

const credentialGenerator = new TurnCredentialGenerator();

module.exports = credentialGenerator;