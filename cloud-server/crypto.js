const crypto = require('crypto');

const ALGORITHM = 'aes-256-gcm';
const IV_LENGTH = 16;
const AUTH_TAG_LENGTH = 16;

function deriveKey(token) {
  return crypto.createHash('sha256').update(token).digest();
}

function encryptPayload(data, key) {
  try {
    const iv = crypto.randomBytes(IV_LENGTH);
    const cipher = crypto.createCipheriv(ALGORITHM, Buffer.from(key, 'hex'), iv);
    
    let encrypted = cipher.update(JSON.stringify(data), 'utf8', 'hex');
    encrypted += cipher.final('hex');
    
    const authTag = cipher.getAuthTag();
    
    return {
      iv: iv.toString('hex'),
      data: encrypted,
      tag: authTag.toString('hex')
    };
  } catch (error) {
    console.error('Encryption error:', error);
    return null;
  }
}

function decryptPayload(payload, key) {
  try {
    const decipher = crypto.createDecipheriv(
      ALGORITHM, 
      Buffer.from(key, 'hex'), 
      Buffer.from(payload.iv, 'hex')
    );
    
    decipher.setAuthTag(Buffer.from(payload.tag, 'hex'));
    
    let decrypted = decipher.update(payload.data, 'hex', 'utf8');
    decrypted += decipher.final('utf8');
    
    return JSON.parse(decrypted);
  } catch (error) {
    console.error('Decryption error:', error);
    return null;
  }
}

function generateToken() {
  return crypto.randomBytes(32).toString('hex');
}

function generateDeviceId() {
  const { v4: uuidv4 } = require('uuid');
  return 'android_' + uuidv4();
}

module.exports = {
  encryptPayload,
  decryptPayload,
  deriveKey,
  generateToken,
  generateDeviceId,
  ALGORITHM
};
