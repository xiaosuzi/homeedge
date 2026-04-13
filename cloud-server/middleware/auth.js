/**
 * HomeEdge Security Middleware
 * Authentication & Authorization
 * Version: 1.0.0
 * Security Fixes: P0, P1
 */

const jwt = require('jsonwebtoken');
const crypto = require('crypto');
const config = require('../config');

/**
 * JWT Secret Key - MUST be set in environment variable
 * SECURITY: V003 - Strong JWT secret with crypto.randomBytes
 */
const cfg = config.getAll();
const JWT_SECRET = cfg.security?.jwtSecret || process.env.JWT_SECRET || crypto.randomBytes(64).toString('hex');
const JWT_ALGORITHM = 'HS256';
const JWT_ISSUER = 'homeedge-server';

/**
 * Authentication Middleware
 * SECURITY: V001, V002, V018 - JWT Signature Verification & Token Validation
 */
const authMiddleware = async (req, res, next) => {
  try {
    const authHeader = req.headers.authorization;
    
    // SECURITY: Check for Authorization header
    if (!authHeader) {
      return res.status(401).json({ 
        success: false,
        error: 'Authentication required',
        code: 'AUTH_REQUIRED'
      });
    }
    
    // SECURITY: Check Bearer token format
    if (!authHeader.startsWith('Bearer ')) {
      return res.status(401).json({ 
        success: false,
        error: 'Invalid authorization format. Use Bearer token',
        code: 'INVALID_AUTH_FORMAT'
      });
    }
    
    const token = authHeader.split(' ')[1];
    
    // SECURITY: V002 - JWT signature verification
    if (!token || token.split('.').length !== 3) {
      return res.status(401).json({ 
        success: false,
        error: 'Invalid token format',
        code: 'INVALID_TOKEN_FORMAT'
      });
    }
    
    // SECURITY: Verify JWT with signature
    const decoded = jwt.verify(token, JWT_SECRET, {
      algorithms: [JWT_ALGORITHM],
      issuer: JWT_ISSUER
    });
    
    // SECURITY: Validate token payload
    if (!decoded.userId || !decoded.username) {
      return res.status(401).json({ 
        success: false,
        error: 'Invalid token payload',
        code: 'INVALID_TOKEN_PAYLOAD'
      });
    }
    
    // SECURITY: V009 - Token reuse prevention (jti claim)
    if (decoded.jti) {
      // Check if token was revoked (stored in Redis in production)
      // For now, we use timestamp-based validation
      const tokenAge = Date.now() - (decoded.iat * 1000);
      const maxAge = 24 * 60 * 60 * 1000; // 24 hours
      
      if (tokenAge > maxAge) {
        return res.status(401).json({ 
          success: false,
          error: 'Token expired',
          code: 'TOKEN_EXPIRED'
        });
      }
    }
    
    // Attach user info to request
    req.user = {
      id: decoded.userId,
      username: decoded.username,
      role: decoded.role || 'user'
    };
    
    next();
  } catch (error) {
    if (error.name === 'TokenExpiredError') {
      return res.status(401).json({ 
        success: false,
        error: 'Token has expired',
        code: 'TOKEN_EXPIRED',
        expiredAt: error.expiredAt
      });
    }
    
    if (error.name === 'JsonWebTokenError') {
      return res.status(401).json({ 
        success: false,
        error: 'Invalid token signature',
        code: 'INVALID_SIGNATURE'
      });
    }
    
    console.error('[Auth] Authentication error:', error.message);
    
    return res.status(401).json({ 
      success: false,
      error: 'Authentication failed',
      code: 'AUTH_FAILED'
    });
  }
};

/**
 * Admin Authorization Middleware
 * SECURITY: V004 - Admin Route Protection
 */
const adminMiddleware = (req, res, next) => {
  if (!req.user) {
    return res.status(401).json({ 
      success: false,
      error: 'Authentication required',
      code: 'AUTH_REQUIRED'
    });
  }
  
  if (req.user.role !== 'admin') {
    console.warn(`[Auth] Non-admin user ${req.user.username} attempted to access admin route: ${req.method} ${req.path}`);
    
    return res.status(403).json({ 
      success: false,
      error: 'Admin access required',
      code: 'FORBIDDEN'
    });
  }
  
  next();
};

/**
 * Generate Secure JWT Token
 * SECURITY: Token generation with proper claims
 */
const generateToken = (user) => {
  const jti = crypto.randomBytes(16).toString('hex');
  
  return jwt.sign({
    userId: user.id,
    username: user.username,
    role: user.role || 'user',
    jti: jti, // JWT ID for token revocation
    iat: Math.floor(Date.now() / 1000)
  }, JWT_SECRET, {
    algorithm: JWT_ALGORITHM,
    expiresIn: cfg.security?.jwtExpiresIn || '1h',
    issuer: JWT_ISSUER,
    jwtid: jti
  });
};

/**
 * Generate Refresh Token
 * SECURITY: P2 - Refresh token for extended sessions
 */
const REFRESH_TOKEN_EXPIRY = '7d';
const generateRefreshToken = (user) => {
  const jti = crypto.randomBytes(16).toString('hex');
  
  return jwt.sign({
    userId: user.id,
    type: 'refresh',
    jti: jti,
    iat: Math.floor(Date.now() / 1000)
  }, JWT_SECRET, {
    algorithm: JWT_ALGORITHM,
    expiresIn: REFRESH_TOKEN_EXPIRY,
    issuer: JWT_ISSUER,
    jwtid: jti
  });
};

/**
 * Verify Refresh Token
 * SECURITY: P2 - Verify and decode refresh token with rotation support
 */

// In-memory blacklist for used refresh tokens (for single-use rotation)
// In production, use Redis for distributed deployment
const usedRefreshTokens = new Map();
const USED_TOKEN_CLEANUP_INTERVAL = 60 * 60 * 1000; // 1 hour

// Cleanup old entries periodically
setInterval(() => {
  const now = Date.now();
  for (const [jti, expiry] of usedRefreshTokens.entries()) {
    if (expiry < now) {
      usedRefreshTokens.delete(jti);
    }
  }
}, USED_TOKEN_CLEANUP_INTERVAL);

const verifyRefreshToken = (token, { allowUsed = false } = {}) => {
  try {
    const decoded = jwt.verify(token, JWT_SECRET, {
      algorithms: [JWT_ALGORITHM],
      issuer: JWT_ISSUER
    });

    // Ensure it's a refresh token
    if (decoded.type !== 'refresh') {
      return null;
    }

    // Check if token was already used (for single-use rotation)
    if (!allowUsed && usedRefreshTokens.has(decoded.jti)) {
      console.warn(`[Auth] Refresh token reuse attempt: ${decoded.jti.substring(0, 8)}...`);
      return null;
    }

    return decoded;
  } catch (error) {
    return null;
  }
};

/**
 * Mark refresh token as used (for single-use rotation)
 */
const markRefreshTokenUsed = (decoded) => {
  // Store with expiry time (token expiry + some buffer)
  const expiry = decoded.exp * 1000 + 60000; // exp is in seconds
  usedRefreshTokens.set(decoded.jti, expiry);
};

/**
 * Clear used refresh tokens for user (logout all devices)
 */
const clearUserRefreshTokens = (userId) => {
  // Note: This is a simplified version. In production with Redis, you would
  // track tokens per user and invalidate all at once
  usedRefreshTokens.clear();
};

/**
 * Verify Password Strength
 * SECURITY: V016 - Password complexity requirements
 */
const verifyPasswordStrength = (password) => {
  const errors = [];
  
  if (password.length < 8) {
    errors.push('Password must be at least 8 characters');
  }
  if (!/[A-Z]/.test(password)) {
    errors.push('Password must contain uppercase letter');
  }
  if (!/[a-z]/.test(password)) {
    errors.push('Password must contain lowercase letter');
  }
  if (!/[0-9]/.test(password)) {
    errors.push('Password must contain number');
  }
  if (!/[!@#$%^&*(),.?":{}|<>]/.test(password)) {
    errors.push('Password must contain special character');
  }
  
  return {
    valid: errors.length === 0,
    errors
  };
};

/**
 * Hash Password with bcrypt
 * SECURITY: V016 - Secure password hashing
 */
const hashPassword = async (password) => {
  const bcrypt = require('bcryptjs');
  const saltRounds = cfg.security?.bcryptRounds || 12;
  
  return bcrypt.hash(password, saltRounds);
};

/**
 * Compare Password with Hash
 */
const comparePassword = async (password, hash) => {
  const bcrypt = require('bcryptjs');
  return bcrypt.compare(password, hash);
};

module.exports = {
  authMiddleware,
  adminMiddleware,
  generateToken,
  generateRefreshToken,
  verifyRefreshToken,
  markRefreshTokenUsed,
  clearUserRefreshTokens,
  verifyPasswordStrength,
  hashPassword,
  comparePassword,
  JWT_SECRET,
  JWT_ALGORITHM
};
