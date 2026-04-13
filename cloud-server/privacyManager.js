const crypto = require('crypto');

class PrivacyManager {
  constructor() {
    this.consentRecords = new Map();
    this.dataRetention = {
      connectionLogs: 30 * 24 * 60 * 60 * 1000,
      messageLogs: 7 * 24 * 60 * 60 * 1000,
      analyticsData: 90 * 24 * 60 * 60 * 1000
    };
  }

  recordConsent(deviceId, consent) {
    this.consentRecords.set(deviceId, {
      consentGiven: consent.analytics !== false,
      crashReporting: consent.crashReporting !== false,
      timestamp: Date.now(),
      version: '1.0'
    });
    console.log(`[PrivacyManager] Consent recorded for device: ${this.hashDeviceId(deviceId)}`);
  }

  hasConsent(deviceId) {
    const record = this.consentRecords.get(deviceId);
    return record?.consentGiven === true;
  }

  hasCrashReportingConsent(deviceId) {
    const record = this.consentRecords.get(deviceId);
    return record?.crashReporting === true;
  }

  hashDeviceId(deviceId) {
    return crypto.createHash('sha256').update(deviceId).digest('hex').substring(0, 16);
  }

  anonymizeData(data) {
    return {
      ...data,
      ipAddress: '[REDACTED]',
      deviceId: this.hashDeviceId(data.deviceId),
      macAddress: '[REDACTED]'
    };
  }

  getDataExport(deviceId) {
    const stats = require('./usageStats').getStats(deviceId);
    const groups = require('./deviceGroupManager').getAllGroups()
      .filter(g => g.deviceIds.includes(deviceId))
      .map(g => g.name);

    return {
      deviceId: this.hashDeviceId(deviceId),
      exportedAt: new Date().toISOString(),
      stats: stats ? this.anonymizeData(stats) : null,
      groups,
      consent: this.consentRecords.get(deviceId) || null
    };
  }

  deleteData(deviceId) {
    require('./deviceGroupManager').removeDeviceFromAllGroups(deviceId);
    require('./usageStats').deviceStats.delete(deviceId);
    this.consentRecords.delete(deviceId);
    
    console.log(`[PrivacyManager] Data deleted for device: ${this.hashDeviceId(deviceId)}`);
    return { success: true };
  }

  cleanupOldData() {
    const now = Date.now();
    const results = { deleted: 0 };

    const usageStats = require('./usageStats');
    
    usageStats.deviceStats.forEach((stats, id) => {
      if (now - stats.lastSeen > this.dataRetention.connectionLogs) {
        usageStats.deviceStats.delete(id);
        results.deleted++;
      }
    });

    usageStats.saveStats();
    console.log(`[PrivacyManager] Cleanup completed: ${results.deleted} old records deleted`);
    return results;
  }
}

module.exports = new PrivacyManager();
