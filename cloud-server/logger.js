const fs = require('fs');
const path = require('path');

class Logger {
  constructor(module) {
    this.module = module;
    this.logFile = path.join(__dirname, '../logs/app.log');
    this.errorFile = path.join(__dirname, '../logs/error.log');
    
    const logsDir = path.dirname(this.logFile);
    if (!fs.existsSync(logsDir)) {
      fs.mkdirSync(logsDir, { recursive: true });
    }
  }

  formatMessage(level, message, meta = {}) {
    return JSON.stringify({
      timestamp: new Date().toISOString(),
      level,
      module: this.module,
      message,
      ...meta
    });
  }

  info(message, meta = {}) {
    const log = this.formatMessage('INFO', message, meta);
    console.log(`[INFO] [${this.module}] ${message}`);
    this.writeToFile(this.logFile, log);
  }

  warn(message, meta = {}) {
    const log = this.formatMessage('WARN', message, meta);
    console.warn(`[WARN] [${this.module}] ${message}`);
    this.writeToFile(this.logFile, log);
  }

  error(message, meta = {}) {
    const log = this.formatMessage('ERROR', message, meta);
    console.error(`[ERROR] [${this.module}] ${message}`);
    this.writeToFile(this.errorFile, log);
  }

  debug(message, meta = {}) {
    if (process.env.DEBUG) {
      const log = this.formatMessage('DEBUG', message, meta);
      console.log(`[DEBUG] [${this.module}] ${message}`);
    }
  }

  writeToFile(file, message) {
    try {
      fs.appendFileSync(file, message + '\n');
    } catch (err) {
      console.error('Failed to write to log file:', err);
    }
  }
}

module.exports = Logger;
