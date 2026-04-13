const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

class DeviceGroupManager {
  constructor() {
    this.groups = new Map();
    this.groupDevices = new Map();
    this.groupFile = path.join(__dirname, '../data/groups.json');
    this.loadGroups();
  }

  loadGroups() {
    try {
      if (fs.existsSync(this.groupFile)) {
        const data = JSON.parse(fs.readFileSync(this.groupFile, 'utf8'));
        this.groups = new Map(data.groups || []);
        this.groupDevices = new Map(data.groupDevices || []);
      }
    } catch (error) {
      console.error('Failed to load groups:', error);
    }
  }

  saveGroups() {
    try {
      const dataDir = path.dirname(this.groupFile);
      if (!fs.existsSync(dataDir)) {
        fs.mkdirSync(dataDir, { recursive: true });
      }
      
      const data = {
        groups: Array.from(this.groups.entries()),
        groupDevices: Array.from(this.groupDevices.entries()).map(([k, v]) => [k, Array.from(v)])
      };
      
      fs.writeFileSync(this.groupFile, JSON.stringify(data, null, 2));
    } catch (error) {
      console.error('Failed to save groups:', error);
    }
  }

  createGroup(name, description = '') {
    const groupId = 'group_' + crypto.randomUUID().substring(0, 8);
    const group = {
      id: groupId,
      name,
      description,
      deviceIds: [],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    };
    
    this.groups.set(groupId, group);
    this.groupDevices.set(groupId, []);
    this.saveGroups();
    
    console.log(`[DeviceGroupManager] Group created: ${name} (${groupId})`);
    return group;
  }

  getGroup(groupId) {
    return this.groups.get(groupId);
  }

  getAllGroups() {
    return Array.from(this.groups.values()).map(g => ({
      ...g,
      deviceIds: this.groupDevices.get(g.id) || []
    }));
  }

  addDeviceToGroup(groupId, deviceId) {
    const group = this.groups.get(groupId);
    if (!group) {
      return { success: false, error: 'Group not found' };
    }
    
    if (!this.groupDevices.has(groupId)) {
      this.groupDevices.set(groupId, []);
    }
    
    const devices = this.groupDevices.get(groupId);
    if (!devices.includes(deviceId)) {
      devices.push(deviceId);
      group.updatedAt = new Date().toISOString();
      this.saveGroups();
      console.log(`[DeviceGroupManager] Device ${deviceId} added to group ${group.name}`);
    }
    
    return { success: true };
  }

  removeDeviceFromGroup(groupId, deviceId) {
    const devices = this.groupDevices.get(groupId);
    if (!devices) {
      return { success: false, error: 'Group not found' };
    }
    
    const index = devices.indexOf(deviceId);
    if (index > -1) {
      devices.splice(index, 1);
      const group = this.groups.get(groupId);
      if (group) {
        group.updatedAt = new Date().toISOString();
      }
      this.saveGroups();
      console.log(`[DeviceGroupManager] Device ${deviceId} removed from group ${groupId}`);
      return { success: true };
    }
    
    return { success: false, error: 'Device not in group' };
  }

  deleteGroup(groupId) {
    this.groups.delete(groupId);
    this.groupDevices.delete(groupId);
    this.saveGroups();
    console.log(`[DeviceGroupManager] Group ${groupId} deleted`);
    return { success: true };
  }

  updateGroup(groupId, updates) {
    const group = this.groups.get(groupId);
    if (!group) {
      return { success: false, error: 'Group not found' };
    }
    
    Object.assign(group, updates, { updatedAt: new Date().toISOString() });
    this.saveGroups();
    return { success: true, group };
  }

  getDevicesInGroup(groupId) {
    return this.groupDevices.get(groupId) || [];
  }

  broadcastToGroup(groupId, message) {
    const deviceIds = this.getDevicesInGroup(groupId);
    const results = {
      total: deviceIds.length,
      success: 0,
      failed: 0
    };

    deviceIds.forEach(deviceId => {
      const ws = global.deviceConnections?.get(deviceId);
      if (ws && ws.readyState === 1) {
        ws.send(JSON.stringify(message));
        results.success++;
      } else {
        results.failed++;
      }
    });

    console.log(`[DeviceGroupManager] Broadcast to group ${groupId}: ${results.success}/${results.total} devices`);
    return results;
  }
}

module.exports = new DeviceGroupManager();
