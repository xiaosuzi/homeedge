/**
 * HomeEdge Input Validation Middleware
 * SECURITY: V005, V015 - Input Validation & Sanitization
 */

const crypto = require('crypto');

/**
 * SQL Injection Detection Patterns
 * SECURITY: V005 - Prevent SQL Injection
 */
const SQL_INJECTION_PATTERNS = [
  /(\b(SELECT|INSERT|UPDATE|DELETE|DROP|UNION|ALTER|CREATE|TRUNCATE)\b)/i,
  /('|--|#|\/\*|\*\/|;|xp_|sp_|exec|execute|script|javascript|vbscript)/i,
  /(<|>|'|"|;|\*|%|!|=)/,
  /\b(OR|AND)\b.*(=|<|>)/
];

/**
 * XSS Patterns
 * SECURITY: V015 - Prevent XSS Attacks
 */
const XSS_PATTERNS = [
  /<script/i,
  /javascript:/i,
  /on\w+\s*=/i,
  /<iframe/i,
  /<object/i,
  /<embed/i,
  /<link/i,
  /<style/i,
  /@import/i,
  /expression\s*\(/i,
  /url\s*\(/i,
  /data:/i
];

/**
 * Command Injection Patterns
 */
const CMD_INJECTION_PATTERNS = [
  /[;&|`$]/,
  /\b(cat|ls|dir|cd|mkdir|rm|cp|mv|touch|chmod|chown)/i,
  /\b(wget|curl|nc|netcat|telnet|ssh|scp)/i,
  /\b(nmap|ping|traceroute|tracert)/i,
  /[<>|&$(){}[\]\\]/,
  /\$\{.*\}/,
  /`.*`/
];

/**
 * UUID/ID Validation Pattern
 */
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const DEVICE_ID_PATTERN = /^android_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * Validate and Sanitize Input
 * SECURITY: V005, V015 - Comprehensive Input Validation
 */
const validateInput = (req, res, next) => {
  const startTime = Date.now();
  const ip = req.ip || req.connection.remoteAddress;
  
  try {
    // Validate body
    if (req.body) {
      const bodyErrors = validateObject(req.body, 'body');
      if (bodyErrors.length > 0) {
        console.warn(`[Validation] Body validation failed from ${ip}:`, bodyErrors);
        return res.status(400).json({
          success: false,
          error: 'Invalid input detected',
          code: 'INVALID_INPUT'
        });
      }
      req.body = sanitizeObject(req.body);
    }
    
    // Validate params
    if (req.params) {
      const paramErrors = validateObject(req.params, 'params');
      if (paramErrors.length > 0) {
        console.warn(`[Validation] Params validation failed from ${ip}:`, paramErrors);
        return res.status(400).json({
          success: false,
          error: 'Invalid parameter detected',
          code: 'INVALID_PARAM'
        });
      }
      req.params = sanitizeObject(req.params);
    }
    
    // Validate query
    if (req.query) {
      req.query = sanitizeObject(req.query);
    }
    
    next();
  } catch (error) {
    console.error(`[Validation] Error:`, error);
    
    return res.status(500).json({
      success: false,
      error: 'Validation error',
      code: 'VALIDATION_ERROR'
    });
  }
};

/**
 * Validate object recursively
 */
const validateObject = (obj, prefix = '') => {
  const errors = [];
  
  for (const [key, value] of Object.entries(obj)) {
    const fieldPath = prefix ? `${prefix}.${key}` : key;
    
    if (typeof value === 'string') {
      // Check for SQL injection
      for (const pattern of SQL_INJECTION_PATTERNS) {
        if (pattern.test(value)) {
          errors.push({
            field: fieldPath,
            value: value.substring(0, 50) + '...',
            threat: 'SQL_INJECTION',
            pattern: pattern.toString()
          });
        }
      }
      
      // Check for XSS
      for (const pattern of XSS_PATTERNS) {
        if (pattern.test(value)) {
          errors.push({
            field: fieldPath,
            value: value.substring(0, 50) + '...',
            threat: 'XSS',
            pattern: pattern.toString()
          });
        }
      }
      
      // Check for command injection
      for (const pattern of CMD_INJECTION_PATTERNS) {
        if (pattern.test(value)) {
          errors.push({
            field: fieldPath,
            value: value.substring(0, 50) + '...',
            threat: 'CMD_INJECTION',
            pattern: pattern.toString()
          });
        }
      }
    } else if (typeof value === 'object' && value !== null) {
      errors.push(...validateObject(value, fieldPath));
    }
  }
  
  return errors;
};

/**
 * Sanitize object recursively
 */
const sanitizeObject = (obj) => {
  if (obj === null || obj === undefined) {
    return obj;
  }
  
  if (typeof obj === 'string') {
    return sanitizeString(obj);
  }
  
  if (Array.isArray(obj)) {
    return obj.map(sanitizeObject);
  }
  
  if (typeof obj === 'object') {
    const sanitized = {};
    for (const [key, value] of Object.entries(obj)) {
      sanitized[sanitizeString(key)] = sanitizeObject(value);
    }
    return sanitized;
  }
  
  return obj;
};

/**
 * Sanitize string
 */
const sanitizeString = (str) => {
  if (typeof str !== 'string') return str;
  
  return str
    .replace(/[<>]/g, '') // Remove < and >
    .replace(/['"]/g, '') // Remove quotes
    .trim();
};

/**
 * Validate Device ID
 * SECURITY: V003 - Device ID format validation
 */
const validateDeviceId = (deviceId) => {
  if (!deviceId) {
    return { valid: false, error: 'Device ID is required' };
  }
  
  if (!DEVICE_ID_PATTERN.test(deviceId)) {
    return { valid: false, error: 'Invalid device ID format' };
  }
  
  return { valid: true };
};

/**
 * Validate UUID
 */
const validateUUID = (uuid) => {
  if (!uuid) {
    return { valid: false, error: 'UUID is required' };
  }
  
  if (!UUID_PATTERN.test(uuid)) {
    return { valid: false, error: 'Invalid UUID format' };
  }
  
  return { valid: true };
};

/**
 * Validate Email Format
 */
const validateEmail = (email) => {
  const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
  
  if (!email || !emailPattern.test(email)) {
    return { valid: false, error: 'Invalid email format' };
  }
  
  return { valid: true };
};

/**
 * Validate Username
 */
const validateUsername = (username) => {
  const usernamePattern = /^[a-zA-Z0-9_-]{3,32}$/;
  
  if (!username || !usernamePattern.test(username)) {
    return { 
      valid: false, 
      error: 'Username must be 3-32 characters, alphanumeric with _ and -' 
    };
  }
  
  return { valid: true };
};

module.exports = {
  validateInput,
  validateDeviceId,
  validateUUID,
  validateEmail,
  validateUsername,
  sanitizeObject,
  sanitizeString,
  SQL_INJECTION_PATTERNS,
  XSS_PATTERNS
};
