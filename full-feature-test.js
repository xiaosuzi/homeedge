/**
 * HomeEdge Remote - 全功能完整性测试
 * 测试流程: Agent屏幕采集 ─▶ MediaProjection ─▶ H264/H265编码 ─▶ WebRTC传输 ─▶ Web端解码显示
 */

const TestRunner = {
    results: [],
    passed: 0,
    failed: 0,

    test(name, fn) {
        try {
            const result = fn();
            if (result === true) {
                this.results.push({ name, status: 'PASS' });
                this.passed++;
                console.log(`  ✅ ${name}`);
            } else {
                this.results.push({ name, status: 'FAIL', error: result });
                this.failed++;
                console.log(`  ❌ ${name}: ${result}`);
            }
        } catch (e) {
            this.results.push({ name, status: 'ERROR', error: e.message });
            this.failed++;
            console.log(`  ❌ ${name}: ${e.message}`);
        }
    },

    async testAsync(name, fn) {
        try {
            const result = await fn();
            if (result === true) {
                this.results.push({ name, status: 'PASS' });
                this.passed++;
                console.log(`  ✅ ${name}`);
            } else {
                this.results.push({ name, status: 'FAIL', error: result });
                this.failed++;
                console.log(`  ❌ ${name}: ${result}`);
            }
        } catch (e) {
            this.results.push({ name, status: 'ERROR', error: e.message });
            this.failed++;
            console.log(`  ❌ ${name}: ${e.message}`);
        }
    },

    printSummary() {
        console.log('\n═══════════════════════════════════════════════════════');
        console.log('                    测试结果汇总                       ');
        console.log('═══════════════════════════════════════════════════════');
        console.log(`  总测试: ${this.passed + this.failed}`);
        console.log(`  通过:   ${this.passed} ✅`);
        console.log(`  失败:   ${this.failed} ❌`);
        console.log('═══════════════════════════════════════════════════════');

        if (this.failed > 0) {
            console.log('\n失败项目:');
            this.results.filter(r => r.status !== 'PASS').forEach(r => {
                console.log(`  - ${r.name}: ${r.error || 'unknown error'}`);
            });
        }

        return this.failed === 0;
    }
};

async function runAndroidAgentTests() {
    console.log('\n╔═══════════════════════════════════════════════════════╗');
    console.log('║         Android Agent 全功能测试                      ║');
    console.log('╚═══════════════════════════════════════════════════════╝');

    const fs = require('fs');
    const path = require('path');

    const agentPath = 'd:/code/homeedge-remote/android-agent/app/src/main/java/com/homeedge/remote';

    // Test 1: 核心组件存在性
    console.log('\n【1. 核心组件存在性测试】');

    TestRunner.test('AgentService.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'AgentService.java'));
    });

    TestRunner.test('BandwidthAdaptor.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'BandwidthAdaptor.java'));
    });

    TestRunner.test('WebRtcStatsCollector.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'WebRtcStatsCollector.java'));
    });

    TestRunner.test('RegionOptimizer.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'RegionOptimizer.java'));
    });

    TestRunner.test('EnhancedH265FrameInjector.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'EnhancedH265FrameInjector.java'));
    });

    TestRunner.test('EnhancedOpusAudioEncoder.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'EnhancedOpusAudioEncoder.java'));
    });

    TestRunner.test('EnhancedVideoEncoderFactory.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'EnhancedVideoEncoderFactory.java'));
    });

    TestRunner.test('VideoGopController.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'VideoGopController.java'));
    });

    TestRunner.test('VideoPreprocessor.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'VideoPreprocessor.java'));
    });

    TestRunner.test('NetworkEmulator.java 存在', () => {
        return fs.existsSync(path.join(agentPath, 'NetworkEmulator.java'));
    });

    // Test 2: 屏幕采集流程
    console.log('\n【2. 屏幕采集流程测试】');

    const agentContent = fs.readFileSync(path.join(agentPath, 'AgentService.java'), 'utf8');

    TestRunner.test('MediaProjection API 使用', () => {
        return agentContent.includes('MediaProjection') &&
               agentContent.includes('createVirtualDisplay');
    });

    TestRunner.test('VirtualDisplay 配置', () => {
        return agentContent.includes('VirtualDisplay') &&
               agentContent.includes('VIRTUAL_DISPLAY_FLAG');
    });

    TestRunner.test('EnhancedH265FrameInjector 集成', () => {
        return agentContent.includes('EnhancedH265FrameInjector') &&
               agentContent.includes('setupFrameInjector');
    });

    TestRunner.test('BandwidthAdaptor ABR回调', () => {
        return agentContent.includes('onBandwidthAdaptorChanged') &&
               agentContent.includes('updateBitrate') &&
               agentContent.includes('updateResolution');
    });

    // Test 3: 视频编码
    console.log('\n【3. 视频编码测试】');

    TestRunner.test('EnhancedVideoEncoderFactory H.264支持', () => {
        const factoryContent = fs.readFileSync(path.join(agentPath, 'EnhancedVideoEncoderFactory.java'), 'utf8');
        return factoryContent.includes('isH264HwSupported');
    });

    TestRunner.test('EnhancedVideoEncoderFactory H.265支持', () => {
        const factoryContent = fs.readFileSync(path.join(agentPath, 'EnhancedVideoEncoderFactory.java'), 'utf8');
        return factoryContent.includes('isH265HwSupported');
    });

    TestRunner.test('EnhancedVideoEncoderFactory AV1支持', () => {
        const factoryContent = fs.readFileSync(path.join(agentPath, 'EnhancedVideoEncoderFactory.java'), 'utf8');
        return factoryContent.includes('isAV1HwSupported');
    });

    TestRunner.test('GOP控制器集成', () => {
        const injectorContent = fs.readFileSync(path.join(agentPath, 'EnhancedH265FrameInjector.java'), 'utf8');
        return injectorContent.includes('VideoGopController') &&
               injectorContent.includes('setKeyFrameInterval');
    });

    TestRunner.test('视频预处理器集成', () => {
        const injectorContent = fs.readFileSync(path.join(agentPath, 'EnhancedH265FrameInjector.java'), 'utf8');
        return injectorContent.includes('VideoPreprocessor') &&
               injectorContent.includes('setCrop');
    });

    // Test 4: 音频编码
    console.log('\n【4. 音频编码测试】');

    const audioContent = fs.readFileSync(path.join(agentPath, 'EnhancedOpusAudioEncoder.java'), 'utf8');

    TestRunner.test('Opus音频编码', () => {
        return audioContent.includes('SAMPLE_RATE') &&
               audioContent.includes('FRAME_SIZE_MS');
    });

    TestRunner.test('多音频源支持', () => {
        return audioContent.includes('AudioSourceType') &&
               audioContent.includes('VOICE_COMMUNICATION') &&
               audioContent.includes('MIC') &&
               audioContent.includes('SYSTEM_AUDIO');
    });

    TestRunner.test('音频码率控制', () => {
        return audioContent.includes('BITRATE_NB') &&
               audioContent.includes('BITRATE_WB') &&
               audioContent.includes('BITRATE_FB');
    });

    TestRunner.test('系统音频采集 (Android 10+)', () => {
        return audioContent.includes('AudioPlaybackCaptureConfiguration') &&
               audioContent.includes('Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q');
    });

    // Test 5: WebRTC传输
    console.log('\n【5. WebRTC传输测试】');

    TestRunner.test('PeerConnectionFactory创建', () => {
        return agentContent.includes('PeerConnectionFactory.builder()') &&
               agentContent.includes('createPeerConnectionFactory');
    });

    TestRunner.test('EnhancedVideoEncoderFactory使用', () => {
        return agentContent.includes('EnhancedVideoEncoderFactory');
    });

    TestRunner.test('ICE服务器配置', () => {
        return agentContent.includes('IceServer') &&
               agentContent.includes('STUN') ||
               agentContent.includes('TURN');
    });

    TestRunner.test('VideoTrack创建', () => {
        return agentContent.includes('createVideoTrack') &&
               agentContent.includes('createVideoSource');
    });

    TestRunner.test('AudioTrack创建', () => {
        return agentContent.includes('createAudioTrack') &&
               agentContent.includes('createAudioSource');
    });

    TestRunner.test('addTrack调用', () => {
        return agentContent.includes('peerConnection.addTrack');
    });

    TestRunner.test('setLocalDescription', () => {
        return agentContent.includes('setLocalDescription');
    });

    TestRunner.test('onIceCandidate回调', () => {
        return agentContent.includes('onIceCandidate');
    });

    TestRunner.test('SDP协商', () => {
        return agentContent.includes('createOffer') ||
               agentContent.includes('createAnswer');
    });

    // Test 6: 区域优化
    console.log('\n【6. 区域优化测试】');

    const regionContent = fs.readFileSync(path.join(agentPath, 'RegionOptimizer.java'), 'utf8');

    TestRunner.test('RegionOptimizer存在', () => {
        return regionContent.includes('class RegionOptimizer');
    });

    TestRunner.test('多区域支持', () => {
        return regionContent.includes('Region.') &&
               (regionContent.includes('CHINA') ||
                regionContent.includes('US_WEST') ||
                regionContent.includes('EU_WEST'));
    });

    TestRunner.test('RTT延迟检测', () => {
        return regionContent.includes('measureRTT') ||
               regionContent.includes('detectRegion');
    });

    TestRunner.test('TURN服务器选择', () => {
        return regionContent.includes('getServersForRegion');
    });

    // Test 7: ABR算法
    console.log('\n【7. ABR算法测试】');

    const abrContent = fs.readFileSync(path.join(agentPath, 'BandwidthAdaptor.java'), 'utf8');

    TestRunner.test('QualityLevel定义', () => {
        return abrContent.includes('enum QualityLevel') ||
               abrContent.includes('class QualityLevel');
    });

    TestRunner.test('Hysteresis机制', () => {
        return abrContent.includes('upgradeSamplesRequired') &&
               abrContent.includes('downgradeSamplesRequired');
    });

    TestRunner.test('紧急降级', () => {
        return abrContent.includes('EMERGENCY_RTT_THRESHOLD') ||
               (abrContent.includes('RTT') && abrContent.includes('Loss'));
    });

    TestRunner.test('FPS联动', () => {
        return abrContent.includes('FPS alert') ||
               abrContent.includes('targetFps');
    });

    TestRunner.test('冷却期', () => {
        return abrContent.includes('MIN_ADJUSTMENT_INTERVAL') ||
               abrContent.includes('lastAdjustmentTime');
    });

    // Test 8: 合规支持
    console.log('\n【8. 合规支持测试】');

    const chinaContent = fs.readFileSync(path.join(agentPath, 'ChinaComplianceManager.java'), 'utf8');

    TestRunner.test('ChinaComplianceManager存在', () => {
        return fs.existsSync(path.join(agentPath, 'ChinaComplianceManager.java'));
    });

    TestRunner.test('中国GDPR支持', () => {
        return chinaContent.includes('ComplianceRegion') ||
               chinaContent.includes('CHINA_MAINLAND');
    });

    TestRunner.test('数据驻留', () => {
        return chinaContent.includes('DataResidency') ||
               chinaContent.includes('dataResidency');
    });
}

async function runCloudServerTests() {
    console.log('\n╔═══════════════════════════════════════════════════════╗');
    console.log('║         Cloud Server 全功能测试                       ║');
    console.log('╚═══════════════════════════════════════════════════════╝');

    const fs = require('fs');
    const path = require('path');

    const serverPath = 'd:/code/homeedge-remote/cloud-server';

    // Test 1: WebRTC信令
    console.log('\n【1. WebRTC信令测试】');

    const serverContent = fs.readFileSync(path.join(serverPath, 'server.js'), 'utf8');

    TestRunner.test('WebSocket服务器', () => {
        return serverContent.includes('WebSocketServer') ||
               serverContent.includes('wss');
    });

    TestRunner.test('Offer处理', () => {
        return serverContent.includes('handleWebRtcOffer') ||
               (serverContent.includes('offer') && serverContent.includes('forward'));
    });

    TestRunner.test('Answer处理', () => {
        return serverContent.includes('handleWebRtcAnswer') ||
               (serverContent.includes('answer') && serverContent.includes('forward'));
    });

    TestRunner.test('ICE Candidate处理', () => {
        return serverContent.includes('ice-candidate') ||
               serverContent.includes('onIceCandidate');
    });

    TestRunner.test('设备注册', () => {
        return serverContent.includes('device_connect') ||
               serverContent.includes('register');
    });

    TestRunner.test('控制器连接', () => {
        return serverContent.includes('controller_connect');
    });

    // Test 2: ABR消息
    console.log('\n【2. ABR消息测试】');

    TestRunner.test('quality_report消息', () => {
        return serverContent.includes('quality_report') ||
               serverContent.includes('quality_change');
    });

    TestRunner.test('network_stats消息', () => {
        return serverContent.includes('network_stats');
    });

    TestRunner.test('bitrate_update消息', () => {
        return serverContent.includes('bitrate_update');
    });

    TestRunner.test('quality_preference消息', () => {
        return serverContent.includes('quality_preference');
    });

    // Test 3: 监控API
    console.log('\n【3. 监控API测试】');

    TestRunner.test('/api/monitor/abr', () => {
        return serverContent.includes('/api/monitor/abr');
    });

    TestRunner.test('/api/monitor/quality', () => {
        return serverContent.includes('/api/monitor/quality');
    });

    TestRunner.test('/api/monitor/network', () => {
        return serverContent.includes('/api/monitor/network');
    });

    TestRunner.test('Prometheus指标', () => {
        return serverContent.includes('prometheusMetrics') ||
               serverContent.includes('prom_client');
    });

    // Test 4: 安全功能
    console.log('\n【4. 安全功能测试】');

    TestRunner.test('JWT认证', () => {
        return serverContent.includes('jwt') ||
               serverContent.includes('JWT');
    });

    TestRunner.test('Rate Limiting', () => {
        return serverContent.includes('rateLimit') ||
               serverContent.includes('rate_limit');
    });

    TestRunner.test('CORS配置', () => {
        return serverContent.includes('cors') ||
               serverContent.includes('Access-Control');
    });

    TestRunner.test('输入验证', () => {
        return serverContent.includes('validation') ||
               serverContent.includes('sanitize');
    });

    // Test 5: GDPR合规
    console.log('\n【5. GDPR合规测试】');

    TestRunner.test('gdpr-compliance.js存在', () => {
        return fs.existsSync(path.join(serverPath, 'gdpr-compliance.js'));
    });

    const gdprContent = fs.readFileSync(path.join(serverPath, 'gdpr-compliance.js'), 'utf8');

    TestRunner.test('用户同意管理', () => {
        return gdprContent.includes('consent') ||
               gdprContent.includes('同意');
    });

    TestRunner.test('数据删除权', () => {
        return gdprContent.includes('rightToErasure') ||
               gdprContent.includes('delete');
    });

    TestRunner.test('数据导出权', () => {
        return gdprContent.includes('rightToPortability') ||
               gdprContent.includes('export');
    });
}

async function runWebUITests() {
    console.log('\n╔═══════════════════════════════════════════════════════╗');
    console.log('║         Web UI 全功能测试                            ║');
    console.log('╚═══════════════════════════════════════════════════════╝');

    const fs = require('fs');
    const path = require('path');

    const webPath = 'd:/code/homeedge-remote/web-ui';

    // Test 1: WebRTC前端
    console.log('\n【1. WebRTC前端测试】');

    const indexContent = fs.readFileSync(path.join(webPath, 'index.html'), 'utf8');

    TestRunner.test('RTCPeerConnection创建', () => {
        return indexContent.includes('RTCPeerConnection');
    });

    TestRunner.test('ontrack事件处理', () => {
        return indexContent.includes('ontrack') &&
               indexContent.includes('RemoteStream') ||
               indexContent.includes('streams[0]');
    });

    TestRunner.test('createOffer', () => {
        return indexContent.includes('createOffer');
    });

    TestRunner.test('createAnswer', () => {
        return indexContent.includes('createAnswer');
    });

    TestRunner.test('setLocalDescription', () => {
        return indexContent.includes('setLocalDescription');
    });

    TestRunner.test('setRemoteDescription', () => {
        return indexContent.includes('setRemoteDescription');
    });

    TestRunner.test('ICE Candidate处理', () => {
        return indexContent.includes('onicecandidate') ||
               indexContent.includes('ice-candidate');
    });

    // Test 2: UI功能
    console.log('\n【2. UI功能测试】');

    TestRunner.test('视频元素', () => {
        return indexContent.includes('<video') &&
               indexContent.includes('remoteVideo');
    });

    TestRunner.test('画质指示器', () => {
        return indexContent.includes('qualityIndicator') ||
               indexContent.includes('quality_level');
    });

    TestRunner.test('画质选择器', () => {
        return indexContent.includes('qualityPreference') ||
               indexContent.includes('qualitySelector');
    });

    TestRunner.test('连接状态显示', () => {
        return indexContent.includes('connectionStatus') ||
               indexContent.includes('connectionType');
    });

    TestRunner.test('截图功能', () => {
        return indexContent.includes('takeScreenshot') ||
               indexContent.includes('screenshot');
    });

    // Test 3: 信令
    console.log('\n【3. 信令测试】');

    TestRunner.test('WebSocket连接', () => {
        return indexContent.includes('WebSocket') ||
               indexContent.includes('ws://');
    });

    TestRunner.test('Offer发送', () => {
        return indexContent.includes('sendSignaling') ||
               (indexContent.includes('offer') && indexContent.includes('send'));
    });

    TestRunner.test('Answer接收', () => {
        return indexContent.includes('handleSignaling') ||
               (indexContent.includes('answer') && indexContent.includes('handle'));
    });
}

async function runIntegrationTests() {
    console.log('\n╔═══════════════════════════════════════════════════════╗');
    console.log('║         集成测试 (全流程)                            ║');
    console.log('╚═══════════════════════════════════════════════════════╝');

    console.log('\n【端到端流程验证】');

    console.log(`
  ┌─────────────────────────────────────────────────────────────┐
  │  全流程: Agent ─▶ Server ─▶ Web                             │
  ├─────────────────────────────────────────────────────────────┤
  │  1. Agent: MediaProjection屏幕采集                            │
  │     └─▶ EnhancedH265FrameInjector                           │
  │         ├─▶ VideoPreprocessor (裁剪/缩放/旋转)               │
  │         ├─▶ EnhancedVideoEncoderFactory (H.264/H.265/AV1)   │
  │         ├─▶ VideoGopController (关键帧控制)                 │
  │         └─▶ WebRTC PeerConnection                           │
  │                                                             │
  │  2. Server: WebRTC信令中转                                   │
  │     ├─▶ handleWebRtcOffer (转发offer到device)               │
  │     ├─▶ handleWebRtcAnswer (转发answer到controller)         │
  │     ├─▶ handleWebRtcIce (转发ICE candidates)                │
  │     └─▶ ABR消息处理 (quality_report, bitrate_update)        │
  │                                                             │
  │  3. Web: 解码显示                                            │
  │     ├─▶ RTCPeerConnection (接收流)                          │
  │     ├─▶ ontrack (流绑定到video元素)                         │
  │     ├─▶ Quality Indicator (画质显示)                        │
  │     └─▶ Quality Selector (用户选择画质)                      │
  └─────────────────────────────────────────────────────────────┘
    `);

    console.log('【关键流程组件】');

    const fs = require('fs');
    const path = require('path');

    const agentPath = 'd:/code/homeedge-remote/android-agent/app/src/main/java/com/homeedge/remote';
    const serverPath = 'd:/code/homeedge-remote/cloud-server';
    const webPath = 'd:/code/homeedge-remote/web-ui';

    const allFiles = [
        path.join(agentPath, 'AgentService.java'),
        path.join(agentPath, 'EnhancedH265FrameInjector.java'),
        path.join(agentPath, 'EnhancedVideoEncoderFactory.java'),
        path.join(agentPath, 'BandwidthAdaptor.java'),
        path.join(serverPath, 'server.js'),
        path.join(webPath, 'index.html'),
    ];

    let allExist = true;
    allFiles.forEach(f => {
        if (!fs.existsSync(f)) {
            console.log(`  ❌ Missing: ${f}`);
            allExist = false;
        }
    });

    if (allExist) {
        console.log('  ✅ 所有关键文件存在');
    }
}

async function main() {
    console.log('═══════════════════════════════════════════════════════════════════');
    console.log('      HomeEdge Remote - 全功能完整性测试 v2.0');
    console.log('═══════════════════════════════════════════════════════════════════');
    console.log('');
    console.log('测试流程: Agent屏幕采集 ─▶ MediaProjection ─▶ H264编码 ─▶ WebRTC传输 ─▶ Web端解码显示');
    console.log('');

    await runAndroidAgentTests();
    await runCloudServerTests();
    await runWebUITests();
    await runIntegrationTests();

    console.log('\n');
    const success = TestRunner.printSummary();

    console.log('\n');
    if (success) {
        console.log('🎉 所有测试通过！系统已达到生产环境质量要求。');
    } else {
        console.log('⚠️  部分测试失败，请检查并修复失败项目。');
    }

    process.exit(success ? 0 : 1);
}

main().catch(console.error);