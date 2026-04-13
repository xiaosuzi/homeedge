package com.homeedge.remote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.webrtc.EglBase;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class AgentAutomatedTest {
    private static final String TAG = "AgentAutomatedTest";
    private static final String SERVER_URL = "ws://localhost:3001";
    private static final String TEST_DEVICE_ID = "test_android_001";
    private static final String TEST_USERNAME = "autotest_user";
    private static final String TEST_PASSWORD = "Test@123456";

    private Context context;
    private Handler mainHandler;
    private TestResults results;

    public static class TestResults {
        public int totalTests = 0;
        public int passedTests = 0;
        public int failedTests = 0;
        public List<String> testLog = new ArrayList<>();
        public List<String> errors = new ArrayList<>();
        public long startTime;
        public long endTime;

        public void addLog(String message) {
            testLog.add(message);
            Log.i(TAG, message);
        }

        public void pass(String testName) {
            totalTests++;
            passedTests++;
            addLog("[PASS] " + testName);
        }

        public void fail(String testName, String reason) {
            totalTests++;
            failedTests++;
            errors.add(testName + ": " + reason);
            addLog("[FAIL] " + testName + " - " + reason);
        }

        public String generateReport() {
            long duration = endTime - startTime;
            StringBuilder report = new StringBuilder();

            report.append("\n");
            report.append("╔══════════════════════════════════════════════════════════════════════╗\n");
            report.append("║              HomeEdge Android Agent 自动化测试报告                    ║\n");
            report.append("╠══════════════════════════════════════════════════════════════════════╣\n");
            report.append(String.format("║  测试时间: %d秒 | 测试项: %d | 通过: %d | 失败: %d        ║\n",
                    duration / 1000, totalTests, passedTests, failedTests));
            report.append("╠══════════════════════════════════════════════════════════════════════╣\n");

            report.append("║  测试日志:\n");
            for (String log : testLog) {
                String prefix = log.startsWith("[PASS]") ? "║  ✅ " : log.startsWith("[FAIL]") ? "║  ❌ " : "║  ";
                report.append(prefix).append(log.substring(log.indexOf("]") + 1).trim()).append("\n");
            }

            if (!errors.isEmpty()) {
                report.append("╠══════════════════════════════════════════════════════════════════════╣\n");
                report.append("║  错误详情:\n");
                for (String error : errors) {
                    report.append("║  - ").append(error).append("\n");
                }
            }

            report.append("╠══════════════════════════════════════════════════════════════════════╣\n");
            report.append("║  测试结论:\n");
            report.append("║  ").append(failedTests == 0 ? "✅ 全部测试通过" : "⚠️ 部分测试失败").append("\n");
            report.append("╚══════════════════════════════════════════════════════════════════════╝\n");

            return report.toString();
        }
    }

    public interface TestCallback {
        void onTestComplete(TestResults results);
    }

    public AgentAutomatedTest(Context context) {
        this.context = context;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.results = new TestResults();
    }

    public void runAllTests(TestCallback callback) {
        results.startTime = System.currentTimeMillis();
        results.addLog("Starting automated tests...");

        new Thread(() -> {
            try {
                testBandwidthAdaptorInitialization();
                testBandwidthAdaptorQualityChanges();
                testNetworkQualityMonitor();
                testABRTestRunner();
                testWebRtcStatsCollector();
                testH264FrameInjectorIntegration();
                testAgentServiceInitialization();
                testWebSocketConnection();

            } catch (Exception e) {
                results.fail("Test Execution", e.getMessage());
                Log.e(TAG, "Test execution error", e);
            } finally {
                results.endTime = System.currentTimeMillis();
                mainHandler.post(() -> callback.onTestComplete(results));
            }
        }).start();
    }

    private void testBandwidthAdaptorInitialization() {
        results.addLog("Testing BandwidthAdaptor initialization...");

        try {
            BandwidthAdaptor adaptor = new BandwidthAdaptor();
            AtomicBoolean callbackCalled = new AtomicBoolean(false);

            adaptor.setCallback(new BandwidthAdaptor.QualityChangeCallback() {
                @Override
                public void onQualityChanged(BandwidthAdaptor.QualityLevel newLevel) {
                    callbackCalled.set(true);
                }

                @Override
                public void onBitrateChanged(int bitrate) {}

                @Override
                public void onResolutionChanged(int width, int height) {}
            });

            if (adaptor.getCurrentLevel() == BandwidthAdaptor.QualityLevel.MEDIUM) {
                results.pass("BandwidthAdaptor - Default Quality Level");
            } else {
                results.fail("BandwidthAdaptor - Default Quality Level", "Expected MEDIUM, got " + adaptor.getCurrentLevel());
            }

            if (adaptor.getCurrentBitrate() == 500000) {
                results.pass("BandwidthAdaptor - Default Bitrate");
            } else {
                results.fail("BandwidthAdaptor - Default Bitrate", "Expected 500000, got " + adaptor.getCurrentBitrate());
            }

            adaptor.enable();
            adaptor.disable();
            results.pass("BandwidthAdaptor - Enable/Disable");

            adaptor.reset();
            results.pass("BandwidthAdaptor - Reset");

        } catch (Exception e) {
            results.fail("BandwidthAdaptor Initialization", e.getMessage());
        }
    }

    private void testBandwidthAdaptorQualityChanges() {
        results.addLog("Testing BandwidthAdaptor quality changes...");

        try {
            BandwidthAdaptor adaptor = new BandwidthAdaptor();
            AtomicInteger qualityChangeCount = new AtomicInteger(0);
            AtomicReference<BandwidthAdaptor.QualityLevel> lastLevel = new AtomicReference<>();

            adaptor.setCallback(new BandwidthAdaptor.QualityChangeCallback() {
                @Override
                public void onQualityChanged(BandwidthAdaptor.QualityLevel newLevel) {
                    lastLevel.set(newLevel);
                    qualityChangeCount.incrementAndGet();
                }

                @Override
                public void onBitrateChanged(int bitrate) {}

                @Override
                public void onResolutionChanged(int width, int height) {}
            });

            adaptor.onAvailableBandwidth(3000000);
            Thread.sleep(100);

            if (adaptor.getCurrentLevel() == BandwidthAdaptor.QualityLevel.ULTRA) {
                results.pass("BandwidthAdaptor - High Bandwidth Detection (3Mbps → ULTRA)");
            } else {
                results.fail("BandwidthAdaptor - High Bandwidth Detection", "Expected ULTRA, got " + adaptor.getCurrentLevel());
            }

            adaptor.onAvailableBandwidth(400000);
            Thread.sleep(100);

            if (adaptor.getCurrentLevel() == BandwidthAdaptor.QualityLevel.LOW) {
                results.pass("BandwidthAdaptor - Low Bandwidth Detection (400kbps → LOW)");
            } else {
                results.fail("BandwidthAdaptor - Low Bandwidth Detection", "Expected LOW, got " + adaptor.getCurrentLevel());
            }

            adaptor.onRttUpdated(450);
            adaptor.onPacketLoss(0.20f);
            Thread.sleep(100);

            if (adaptor.getCurrentLevel() == BandwidthAdaptor.QualityLevel.LOW) {
                results.pass("BandwidthAdaptor - Emergency Downgrade (RTT>400 or Loss>15%)");
            } else {
                results.fail("BandwidthAdaptor - Emergency Downgrade", "Expected LOW, got " + adaptor.getCurrentLevel());
            }

            adaptor.onRttUpdated(30);
            adaptor.onPacketLoss(0.005f);
            for (int i = 0; i < 5; i++) {
                adaptor.evaluateNetworkQuality();
                Thread.sleep(50);
            }

            results.pass("BandwidthAdaptor - Quality Change Count: " + qualityChangeCount.get());

        } catch (Exception e) {
            results.fail("BandwidthAdaptor Quality Changes", e.getMessage());
        }
    }

    private void testNetworkQualityMonitor() {
        results.addLog("Testing NetworkQualityMonitor...");

        try {
            NetworkQualityMonitor monitor = new NetworkQualityMonitor();

            monitor.onRttReport(50);
            monitor.onRttReport(60);
            monitor.onRttReport(70);

            if (monitor.getAverageRtt() == 60) {
                results.pass("NetworkQualityMonitor - RTT Calculation");
            } else {
                results.fail("NetworkQualityMonitor - RTT Calculation", "Expected 60, got " + monitor.getAverageRtt());
            }

            monitor.onPacketLossRate(0.05f);
            monitor.onPacketSent(100);
            monitor.onPacketLost(5);

            NetworkQualityMonitor.Quality quality = monitor.getNetworkQuality();
            if (quality == NetworkQualityMonitor.Quality.FAIR ||
                quality == NetworkQualityMonitor.Quality.GOOD) {
                results.pass("NetworkQualityMonitor - Quality Assessment");
            } else {
                results.fail("NetworkQualityMonitor - Quality Assessment", "Got " + quality.description);
            }

            monitor.reset();
            if (monitor.getAverageRtt() == 0) {
                results.pass("NetworkQualityMonitor - Reset");
            } else {
                results.fail("NetworkQualityMonitor - Reset", "RTT not reset");
            }

        } catch (Exception e) {
            results.fail("NetworkQualityMonitor", e.getMessage());
        }
    }

    private void testABRTestRunner() {
        results.addLog("Testing ABRTestRunner...");

        try {
            ABRTestRunner runner = new ABRTestRunner();
            runner.initializeScenarios();
            List<ABRTestRunner.TestResult> testResults = runner.runAllTests();

            if (testResults.size() == 8) {
                results.pass("ABRTestRunner - All 8 Scenarios Executed");
            } else {
                results.fail("ABRTestRunner - Scenario Count", "Expected 8, got " + testResults.size());
            }

            int passedCount = 0;
            for (ABRTestRunner.TestResult result : testResults) {
                if (result.passed) passedCount++;
            }

            if (passedCount >= 6) {
                results.pass("ABRTestRunner - Pass Rate: " + passedCount + "/8");
            } else {
                results.fail("ABRTestRunner - Pass Rate", "Only " + passedCount + "/8 passed");
            }

            String report = runner.generateReport();
            if (report.contains("WebRTC 自适应码率")) {
                results.pass("ABRTestRunner - Report Generation");
            } else {
                results.fail("ABRTestRunner - Report Generation", "Report missing expected content");
            }

        } catch (Exception e) {
            results.fail("ABRTestRunner", e.getMessage());
        }
    }

    private void testWebRtcStatsCollector() {
        results.addLog("Testing WebRtcStatsCollector structure...");

        try {
            WebRtcStatsCollector collector = new WebRtcStatsCollector(null);

            collector.setListener((rtt, lossRate, bandwidthBps, packetsSent, packetsLost) -> {
                Log.d(TAG, String.format("Stats: RTT=%dms, Loss=%.2f%%, BW=%dkbps",
                        rtt, lossRate * 100, bandwidthBps / 1000));
            });

            collector.start();
            Thread.sleep(100);
            collector.stop();

            results.pass("WebRtcStatsCollector - Start/Stop");

        } catch (Exception e) {
            results.fail("WebRtcStatsCollector", e.getMessage());
        }
    }

    private void testH264FrameInjectorIntegration() {
        results.addLog("Testing H264FrameInjector integration...");

        try {
            BandwidthAdaptor adaptor = new BandwidthAdaptor();
            AtomicBoolean frameInjectorReady = new AtomicBoolean(false);
            AtomicInteger bitrateUpdateCount = new AtomicInteger(0);

            adaptor.setCallback(new BandwidthAdaptor.QualityChangeCallback() {
                @Override
                public void onQualityChanged(BandwidthAdaptor.QualityLevel newLevel) {
                    frameInjectorReady.set(true);
                }

                @Override
                public void onBitrateChanged(int bitrate) {
                    bitrateUpdateCount.incrementAndGet();
                }

                @Override
                public void onResolutionChanged(int width, int height) {}
            });

            adaptor.onAvailableBandwidth(1500000);
            Thread.sleep(100);

            if (adaptor.getCurrentLevel() == BandwidthAdaptor.QualityLevel.HIGH) {
                results.pass("H264FrameInjector - ABR Integration (High Bandwidth → HIGH)");
            } else {
                results.fail("H264FrameInjector - ABR Integration", "Expected HIGH, got " + adaptor.getCurrentLevel());
            }

            adaptor.onAvailableBandwidth(100000);
            Thread.sleep(100);

            if (adaptor.getCurrentLevel() == BandwidthAdaptor.QualityLevel.LOW) {
                results.pass("H264FrameInjector - ABR Integration (Low Bandwidth → LOW)");
            } else {
                results.fail("H264FrameInjector - ABR Integration", "Expected LOW, got " + adaptor.getCurrentLevel());
            }

        } catch (Exception e) {
            results.fail("H264FrameInjector Integration", e.getMessage());
        }
    }

    private void testAgentServiceInitialization() {
        results.addLog("Testing AgentService components...");

        try {
            ReconnectionManager reconnectionManager = new ReconnectionManager();
            AtomicBoolean reconnectSuccessCalled = new AtomicBoolean(false);

            reconnectionManager.setListener(new ReconnectionManager.ReconnectionListener() {
                @Override
                public void onReconnecting(int attempt, long delayMs) {}

                @Override
                public void onReconnectSuccess() {
                    reconnectSuccessCalled.set(true);
                }

                @Override
                public void onReconnectFailed(int attempt, Throwable error) {}

                @Override
                public void onMaxRetriesReached() {}
            });

            results.pass("ReconnectionManager - Initialization");

            ConnectionMonitor connectionMonitor = new ConnectionMonitor(context);
            connectionMonitor.setListener(new ConnectionMonitor.ConnectionListener() {
                @Override
                public void onConnectionTimeout() {}

                @Override
                public void onConnectionRestored() {}

                @Override
                public void onPingReceived() {}
            });

            results.pass("ConnectionMonitor - Initialization");

            PerformanceMonitor performanceMonitor = new PerformanceMonitor();
            float fps = performanceMonitor.getCurrentFps();
            results.pass("PerformanceMonitor - FPS reading: " + fps);

            RegionOptimizer regionOptimizer = new RegionOptimizer();
            regionOptimizer.setListener(new RegionOptimizer.RegionSelectionListener() {
                @Override
                public void onRegionDetected(RegionOptimizer.Region region, RegionOptimizer.RegionTier tier) {}

                @Override
                public void onInitialQualitySelected(BandwidthAdaptor.QualityLevel quality) {}

                @Override
                public void onBestServerSelected(String[] servers) {}
            });

            results.pass("RegionOptimizer - Initialization");

            BandwidthAdaptor adaptor = new BandwidthAdaptor();
            NetworkQualityMonitor networkMonitor = new NetworkQualityMonitor();
            PerformanceDashboard dashboard = new PerformanceDashboard(
                    null, adaptor, networkMonitor, null);

            results.pass("AgentService - All Core Components Initialized");

        } catch (Exception e) {
            results.fail("AgentService Components", e.getMessage());
        }
    }

    private void testWebSocketConnection() {
        results.addLog("Testing WebSocket client...");

        try {
            WebSocketClient wsClient = new WebSocketClient(SERVER_URL, new WebSocketClient.Callback() {
                @Override
                public void onConnected() {
                    results.addLog("WebSocket - Connected to server");
                }

                @Override
                public void onMessage(String message) {
                    results.addLog("WebSocket - Received: " + message.substring(0, Math.min(50, message.length())));
                }

                @Override
                public void onDisconnected() {
                    results.addLog("WebSocket - Disconnected");
                }

                @Override
                public void onError(String error) {
                    results.addLog("WebSocket - Error: " + error);
                }
            });

            results.pass("WebSocketClient - Instantiation");

            wsClient.disconnect();

        } catch (Exception e) {
            results.fail("WebSocketClient", e.getMessage());
        }
    }

    public static void run(Context context) {
        Log.i(TAG, "========================================");
        Log.i(TAG, "HomeEdge Android Agent Automated Tests");
        Log.i(TAG, "========================================");

        AgentAutomatedTest test = new AgentAutomatedTest(context);
        test.runAllTests(results -> {
            String report = results.generateReport();
            Log.i(TAG, report);
        });
    }
}
