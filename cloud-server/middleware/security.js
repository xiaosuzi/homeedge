/**
 * HomeEdge Security Headers Middleware
 * SECURITY: CORS, Security Headers, HTTPS Enforcement
 */

const crypto = require('crypto');
const config = require('../config');
const cfg = config.getAll();

/**
 * CORS Configuration
 * SECURITY: P1 Fixed - Stricter CORS configuration
 */
const cfg = config.getAll();
const corsOptions = {
  origin: (origin, callback) => {
    // SECURITY: P1 - Get allowed origins from config
    let allowedOrigins = cfg.cors?.origin;
    
    // Handle wildcard in production
    if (allowedOrigins === '*') {
      // In production, wildcard should not be allowed
      if (config.isProduction()) {
        return callback(new Error('Wildcard origin not allowed in production'));
      }
      // In development, allow all
      return callback(null, true);
    }
    
    // No origin provided (same-origin request or curl)
    if (!origin) {
      // SECURITY: P1 - Allow same-origin requests only
      // Block requests without origin in production
      if (config.isProduction()) {
        return callback(new Error('Origin header required'));
      }
      // Allow in development
      return callback(null, true);
    }
    
    // Check if origin is in whitelist
    if (allowedOrigins) {
      // Handle both string and array formats
      const originList = Array.isArray(allowedOrigins) 
        ? allowedOrigins 
        : [allowedOrigins];
      
      if (originList.includes(origin)) {
        return callback(null, true);
      }
    }
    
    // Development mode allows all
    if (config.isDevelopment()) {
      return callback(null, true);
    }
    
    console.warn(`[CORS] Blocked request from origin: ${origin}`);
    callback(new Error('Not allowed by CORS'));
  },
  credentials: cfg.cors?.credentials || true,
  methods: ['GET', 'POST', 'PUT', 'DELETE', 'OPTIONS', 'PATCH'],
  allowedHeaders: [
    'Content-Type',
    'Authorization',
    'X-Requested-With',
    'X-API-Key',
    'Accept',
    'Origin'
  ],
  exposedHeaders: [
    'X-RateLimit-Limit',
    'X-RateLimit-Remaining',
    'X-RateLimit-Reset'
  ],
  maxAge: 86400 // 24 hours
};

/**
 * Security Headers
 * SECURITY: V013 - Security Headers
 */
const securityHeaders = (req, res, next) => {
  // Prevent XSS
  res.setHeader('X-XSS-Protection', '1; mode=block');
  
  // Prevent MIME type sniffing
  res.setHeader('X-Content-Type-Options', 'nosniff');
  
  // Enable Strict Transport Security (HTTPS only)
  if (config.isProduction()) {
    res.setHeader('Strict-Transport-Security', 'max-age=31536000; includeSubDomains; preload');
  }
  
  // Content Security Policy
  // SECURITY: P3 - Note: 'unsafe-inline' is required for inline event handlers (onclick, etc.)
  // and inline styles. In production, consider using nonces for better security.
  res.setHeader('Content-Security-Policy',
    "default-src 'self'; " +
    "script-src 'self' 'unsafe-inline'; " +  // Required for inline onclick handlers
    "style-src 'self' 'unsafe-inline'; " +  // Required for inline styles
    "img-src 'self' data: https:; " +
    "connect-src 'self' wss: https:; " +
    "frame-ancestors 'none';"
  );
  
  // Frame protection
  res.setHeader('X-Frame-Options', 'DENY');
  
  // Referrer Policy
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  
  // Permissions Policy
  res.setHeader('Permissions-Policy', 
    'camera=(), microphone=(), geolocation=()'
  );
  
  next();
};

/**
 * Error Handler Middleware
 * SECURITY: V013, V014 - Error Handling
 */
const errorHandler = (err, req, res, next) => {
  console.error(`[Error] ${err.message}`, {
    stack: config.isDevelopment() ? err.stack : undefined,
    path: req.path,
    method: req.method,
    ip: req.ip
  });
  
  // Don't leak error details in production
  const errorResponse = {
    success: false,
    error: config.isDevelopment() ? err.message : 'Internal server error',
    code: err.code || 'INTERNAL_ERROR'
  };
  
  // Don't expose stack traces in production
  if (config.isDevelopment()) {
    errorResponse.stack = err.stack;
  }
  
  const statusCode = err.statusCode || 500;
  res.status(statusCode).json(errorResponse);
};

/**
 * Not Found Handler
 */
const notFoundHandler = (req, res) => {
  console.warn(`[404] Route not found: ${req.method} ${req.path} from ${req.ip}`);
  
  res.status(404).json({
    success: false,
    error: 'Endpoint not found',
    code: 'NOT_FOUND'
  });
};

/**
 * Request ID Middleware - Add unique ID to each request
 */
const requestId = (req, res, next) => {
  req.id = crypto.randomBytes(8).toString('hex');
  res.setHeader('X-Request-ID', req.id);
  next();
};

/**
 * Request Logging Middleware
 */
const requestLogger = (req, res, next) => {
  const start = Date.now();
  
  res.on('finish', () => {
    const duration = Date.now() - start;
    console.log(`[${req.method}] ${req.path} ${res.statusCode} ${duration}ms`);
  });
  
  next();
};

module.exports = {
  corsOptions,
  securityHeaders,
  errorHandler,
  notFoundHandler,
  requestId,
  requestLogger
};
