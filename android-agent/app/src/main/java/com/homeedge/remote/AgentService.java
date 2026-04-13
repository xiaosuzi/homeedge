package com.homeedge.remote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;
import org.webrtc.MediaConstraints;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AgentService extends Service {
    private static final String TAG = "AgentService";
    private static final String CHANNEL_ID = "HomeEdgeAgentChannel";
    private static final int NOTIFICATION_ID = 1001;

    private static final String SERVER_URL = "ws://YOUR_SERVER_IP:3001";
    private static final int VIDEO_WIDTH = 720;
    private static final int VIDEO_HEIGHT = 1280;
    private static final int VIDEO_FPS = 25;
    private static final int VIDEO_BITRATE = 1500000;

    private static final String PREFS_NAME = "HomeEdgePrefs";
    private static final String KEY_DEVICE_TOKEN = "device_token";
    private static final String KEY_ENCRYPTION_KEY = "encryption_key";
    private static final String KEY_DEVICE_ID = "device_id";

    private final IBinder binder = new LocalBinder();
    private Handler mainHandler;
    private ExecutorService executor;

    private WebSocketClient wsClient;
    private PeerConnectionFactory peerConnectionFactory;
    private EglBase eglBase;
    private VideoSource videoSource;
    private VideoTrack videoTrack;
    private AudioTrack audioTrack;
    private PeerConnection peerConnection;
    private DataChannel dataChannel;

    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    private Surface surface;
    private SurfaceTextureHelper surfaceTextureHelper;

    private boolean isRunning = false;
    private boolean isConnected = false;
    private String deviceId;
    private String deviceToken;
    private String encryptionKey;

    private ReconnectionManager reconnectionManager;
    private ConnectionMonitor connectionMonitor;
    private NetworkChangeReceiver networkChangeReceiver;

    private BandwidthAdaptor bandwidthAdaptor;
    private NetworkQualityMonitor networkQualityMonitor;
    private WebRtcStatsCollector statsCollector;
    private PerformanceDashboard performanceDashboard;
    private PerformanceMonitor performanceMonitor;
    private RegionOptimizer regionOptimizer;
    private EnhancedH265FrameInjector frameInjector;
    private BandwidthAdaptor.QualityLevel initialQuality = BandwidthAdaptor.QualityLevel.MEDIUM;

    private int screenWidth;
    private int screenHeight;
    private int screenDensity;

    private long lastFrameTime = 0;
    private static final long MIN_FRAME_INTERVAL = 1000 / VIDEO_FPS;

    public class LocalBinder extends Binder {
        public AgentService getService() {
            return AgentService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();

        AppLogger.init(this);
        AppLogger.i(TAG, "AgentService onCreate");

        mainHandler = new Handler(Looper.getMainLooper());
        executor = Executors.newSingleThreadExecutor();

        initializePhase1Components();
        initializeABRComponents();
        createNotificationChannel();
        initializeWebRTC();
        initializeScreenCapture();
        loadDeviceCredentials();
    }

    private void initializePhase1Components() {
        AppLogger.i(TAG, "Initializing Phase 1 components");

        reconnectionManager = new ReconnectionManager();
        reconnectionManager.setListener(new ReconnectionManager.ReconnectionListener() {
            @Override
            public void onReconnecting(int attempt, long delayMs) {
                AppLogger.i(TAG, String.format("Reconnecting... Attempt #%d in %d ms", attempt, delayMs));
                mainHandler.post(() -> updateNotification("重新连接中... (尝试 #" + attempt + ")"));
            }

            @Override
            public void onReconnectSuccess() {
                AppLogger.i(TAG, "Reconnection successful");
                mainHandler.post(() -> updateNotification("已连接到服务器"));
            }

            @Override
            public void onReconnectFailed(int attempt, Throwable error) {
                AppLogger.e(TAG, String.format("Reconnection failed. Attempt #%d", attempt), error);
            }

            @Override
            public void onMaxRetriesReached() {
                AppLogger.w(TAG, "Max reconnection attempts reached");
                mainHandler.post(() -> {
                    ErrorHandler.showError(AgentService.this, ErrorHandler.ERROR_SERVER_UNREACHABLE);
                    updateNotification("连接失败");
                });
            }
        });

        connectionMonitor = new ConnectionMonitor(this);
        connectionMonitor.setListener(new ConnectionMonitor.ConnectionListener() {
            @Override
            public void onConnectionTimeout() {
                AppLogger.w(TAG, "Connection timeout detected");
                mainHandler.post(() -> updateNotification("连接超时"));
            }

            @Override
            public void onConnectionRestored() {
                AppLogger.i(TAG, "Connection restored");
                mainHandler.post(() -> updateNotification("连接已恢复"));
            }

            @Override
            public void onPingReceived() {
                AppLogger.d(TAG, "Ping received");
            }
        });

        networkChangeReceiver = new NetworkChangeReceiver();
        networkChangeReceiver.setListener(new NetworkChangeReceiver.NetworkChangeListener() {
            @Override
            public void onNetworkChanged(NetworkInfo networkInfo) {
                AppLogger.i(TAG, String.format("Network changed: %s", networkInfo.getTypeName()));
            }

            @Override
            public void onNetworkAvailable(NetworkInfo networkInfo) {
                AppLogger.i(TAG, "Network available");
                if (!isConnected && isRunning) {
                    AppLogger.i(TAG, "Triggering reconnection on network available");
                    scheduleReconnect();
                }
            }

            @Override
            public void onNetworkUnavailable() {
                AppLogger.w(TAG, "Network unavailable");
                mainHandler.post(() -> updateNotification("网络不可用"));
            }
        });

        IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(networkChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(networkChangeReceiver, filter);
        }

        AppLogger.i(TAG, "Phase 1 components initialized");
    }

    private void initializeABRComponents() {
        AppLogger.i(TAG, "Initializing ABR components");

        regionOptimizer = new RegionOptimizer();
        regionOptimizer.setListener(new RegionOptimizer.RegionSelectionListener() {
            @Override
            public void onRegionDetected(RegionOptimizer.Region region, RegionOptimizer.RegionTier tier) {
                AppLogger.i(TAG, "Region detected: " + region.description + ", Tier: " + tier.description);
                mainHandler.post(() -> updateNotification("区域: " + region.description));
            }

            @Override
            public void onInitialQualitySelected(BandwidthAdaptor.QualityLevel quality) {
                initialQuality = quality;
                AppLogger.i(TAG, "Initial quality set to: " + quality.description);
            }

            @Override
            public void onBestServerSelected(String[] servers) {
                AppLogger.i(TAG, "Best server selected for region");
            }
        });
        regionOptimizer.initialize();

        bandwidthAdaptor = new BandwidthAdaptor();
        networkQualityMonitor = new NetworkQualityMonitor();

        bandwidthAdaptor.setCallback(new BandwidthAdaptor.QualityChangeCallback() {
            @Override
            public void onQualityChanged(BandwidthAdaptor.QualityLevel newLevel) {
                AppLogger.i(TAG, "Quality changed to: " + newLevel.description);
                mainHandler.post(() -> updateNotification("画质: " + newLevel.description));
                if (frameInjector != null) {
                    frameInjector.onBandwidthAdaptorChanged(newLevel);
                }
            }

            @Override
            public void onBitrateChanged(int bitrate) {
                AppLogger.i(TAG, "Bitrate changed to: " + (bitrate / 1000) + "kbps");
                if (frameInjector != null) {
                    frameInjector.updateBitrate(bitrate);
                }
            }

            @Override
            public void onResolutionChanged(int width, int height) {
                AppLogger.i(TAG, "Resolution changed to: " + width + "x" + height);
                if (frameInjector != null) {
                    frameInjector.updateResolution(width, height);
                }
            }
        });

        performanceDashboard = new PerformanceDashboard(
                null, bandwidthAdaptor, networkQualityMonitor, null);

        performanceMonitor = new PerformanceMonitor();

        AppLogger.i(TAG, "ABR components initialized");
    }

    private void setupFrameInjector() {
        if (videoSource == null || videoTrack == null || eglBase == null) {
            AppLogger.w(TAG, "Cannot setup FrameInjector: videoSource, videoTrack, or eglBase is null");
            return;
        }

        if (frameInjector != null) {
            frameInjector.release();
        }

        frameInjector = new EnhancedH265FrameInjector(this, eglBase, videoSource, videoTrack, bandwidthAdaptor);
        frameInjector.setListener(new EnhancedH265FrameInjector.FrameInjectionListener() {
            @Override
            public void onFrameInjected(int width, int height, long timestampNs) {
                AppLogger.d(TAG, String.format("Frame injected: %dx%d", width, height));
            }

            @Override
            public void onBitrateChanged(int bitrate) {
                AppLogger.i(TAG, "Frame injector bitrate: " + (bitrate / 1000) + "kbps");
            }

            @Override
            public void onResolutionChanged(int width, int height) {
                AppLogger.i(TAG, "Frame injector resolution: " + width + "x" + height);
            }

            @Override
            public void onFpsUpdated(int fps) {
                AppLogger.i(TAG, "Frame injector fps: " + fps);
            }

            @Override
            public void onCodecChanged(EnhancedH265FrameInjector.VideoCodecType codec) {
                AppLogger.i(TAG, "Frame injector codec changed to: " + codec.name());
            }

            @Override
            public void onError(String error) {
                AppLogger.e(TAG, "Frame injector error: " + error);
            }

            @Override
            public void onGopStats(VideoGopController.GopStats stats) {
                AppLogger.d(TAG, String.format("GOP stats - Frames: %d, KeyFrames: %d, Ratio: %.2f%%",
                        stats.totalFrames, stats.keyFrames, stats.keyFrameRatio * 100));
            }
        });
        frameInjector.initialize();
        AppLogger.i(TAG, "Enhanced H265 Frame Injector setup completed");
    }

    private void startABRMonitoring() {
        if (statsCollector != null) {
            statsCollector.stop();
        }

        if (peerConnection != null && bandwidthAdaptor != null && networkQualityMonitor != null) {
            AppLogger.i(TAG, "Starting ABR monitoring, waiting for initial bandwidth estimate...");

            statsCollector = new WebRtcStatsCollector(peerConnection);
            statsCollector.setListener((rtt, lossRate, bandwidthBps, packetsSent, packetsLost) -> {
                networkQualityMonitor.onRttReport(rtt);
                networkQualityMonitor.onPacketLossRate(lossRate);
                networkQualityMonitor.onPacketSent(packetsSent);
                networkQualityMonitor.onPacketLost(packetsLost);

                bandwidthAdaptor.onRttUpdated(rtt);
                bandwidthAdaptor.onPacketLoss(lossRate);
                if (bandwidthBps > 0) {
                    bandwidthAdaptor.onAvailableBandwidth(bandwidthBps);
                }

                bandwidthAdaptor.evaluateNetworkQuality();

                if (performanceMonitor != null) {
                    int currentFps = (int) performanceMonitor.getCurrentFps();
                    bandwidthAdaptor.onFpsUpdated(currentFps);
                }

                if (regionOptimizer != null) {
                    regionOptimizer.updateNetworkMetrics(rtt, lossRate);
                }

                networkQualityMonitor.reportMetrics();
            });
            statsCollector.start();
            AppLogger.i(TAG, "ABR monitoring started with peer connection");
        }
    }

    private void stopABRMonitoring() {
        if (statsCollector != null) {
            statsCollector.stop();
            statsCollector = null;
            AppLogger.i(TAG, "ABR monitoring stopped");
        }
    }

    private void restartABRMonitoring() {
        stopABRMonitoring();
        if (peerConnection != null && isConnected) {
            startABRMonitoring();
        }
    }

    private void loadDeviceCredentials() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        deviceToken = prefs.getString(KEY_DEVICE_TOKEN, null);
        encryptionKey = prefs.getString(KEY_ENCRYPTION_KEY, null);
        deviceId = prefs.getString(KEY_DEVICE_ID, null);

        if (deviceId == null) {
            deviceId = "android_" + UUID.randomUUID().toString().substring(0, 8);
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply();
        }

        AppLogger.i(TAG, String.format("Loaded credentials - DeviceID: %s, HasToken: %b, HasKey: %b",
                deviceId, deviceToken != null, encryptionKey != null));
    }

    private void saveDeviceCredentials(String token, String key) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_DEVICE_TOKEN, token)
                .putString(KEY_ENCRYPTION_KEY, key)
                .apply();
        deviceToken = token;
        encryptionKey = key;
        AppLogger.i(TAG, "Device credentials saved");
    }

    private void generateDeviceId() {
        deviceId = "android_" + UUID.randomUUID().toString().substring(0, 8);
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply();
        AppLogger.i(TAG, "Generated Device ID: " + deviceId);
    }

    private void initializeScreenCapture() {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        Display display = wm.getDefaultDisplay();
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);

        screenWidth = metrics.widthPixels;
        screenHeight = metrics.heightPixels;
        screenDensity = metrics.densityDpi;

        Log.d(TAG, "Screen: " + screenWidth + "x" + screenHeight + " @" + screenDensity);
    }

    private void initializeWebRTC() {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this)
                .setEnableInternalTracer(false)
                .createInitializationOptions());

        eglBase = EglBase.create();

        EnhancedVideoEncoderFactory encoderFactory = new EnhancedVideoEncoderFactory(
                eglBase.getEglBaseContext(),
                true,
                true,
                true
        );

        Log.i(TAG, "Enhanced video encoder factory initialized with H264/H265/AV1 support");

        DefaultVideoDecoderFactory decoderFactory = new DefaultVideoDecoderFactory(null);

        peerConnectionFactory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory();
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                "HomeEdge Agent",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("远程控制代理服务");

        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private Notification createNotification() {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0,
                notificationIntent, PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("HomeEdge Agent")
                .setContentText(isConnected ? "已连接到服务器" : "运行中...")
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if ("STOP".equals(action)) {
                stopAgent();
                return START_NOT_STICKY;
            }
        }

        startForeground(NOTIFICATION_ID, createNotification());
        startAgent();
        return START_STICKY;
    }

    private void startAgent() {
        if (isRunning) return;
        isRunning = true;

        executor.execute(() -> {
            connectToServer();
        });
    }

    private void stopAgent() {
        isRunning = false;
        disconnect();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void connectToServer() {
        mainHandler.post(() -> updateNotification("连接中..."));

        wsClient = new WebSocketClient(SERVER_URL, new WebSocketClient.Callback() {
            @Override
            public void onConnected() {
                Log.d(TAG, "WebSocket connected");
                isConnected = true;
                mainHandler.post(() -> updateNotification("已连接到服务器"));
                registerDevice();
                startABRMonitoring();
            }

            @Override
            public void onMessage(String message) {
                handleServerMessage(message);
            }

            @Override
            public void onDisconnected() {
                Log.d(TAG, "WebSocket disconnected");
                isConnected = false;
                mainHandler.post(() -> updateNotification("连接断开"));
                stopABRMonitoring();

                if (isRunning) {
                    mainHandler.postDelayed(() -> {
                        if (isRunning) connectToServer();
                    }, 3000);
                }
            }

            @Override
            public void onError(String error) {
                Log.e(TAG, "WebSocket error: " + error);
                mainHandler.post(() -> updateNotification("连接错误"));
            }
        });

        wsClient.connect();
    }

    private void registerDevice() {
        String deviceName = Build.MODEL;
        String osVersion = Build.VERSION.RELEASE;

        String registerMessage = String.format(
                "{\"type\":\"register\",\"deviceId\":\"%s\",\"name\":\"%s\",\"model\":\"%s\",\"osVersion\":\"%s\"}",
                deviceId, deviceName, Build.MANUFACTURER + " " + deviceName, osVersion);

        wsClient.send(registerMessage);
    }

    private void handleServerMessage(String message) {
        try {
            org.json.JSONObject json = new org.json.JSONObject(message);
            String type = json.getString("type");

            switch (type) {
                case "registered":
                    Log.d(TAG, "Device registered: " + json.getString("message"));
                    break;

                case "offer":
                    handleOffer(json.getJSONObject("data"));
                    break;

                case "answer":
                    handleAnswer(json.getJSONObject("data"));
                    break;

                case "ice-candidate":
                    handleIceCandidate(json.getJSONObject("data"));
                    break;

                case "ping":
                    wsClient.send("{\"type\":\"pong\"}");
                    break;

                case "device_list":
                    break;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing message: " + e.getMessage());
        }
    }

    private void handleOffer(org.json.JSONObject data) {
        try {
            SessionDescription sdp = new SessionDescription(
                    SessionDescription.Type.OFFER,
                    data.getString("sdp")
            );

            if (regionOptimizer != null && !regionOptimizer.isDetectionComplete()) {
                AppLogger.i(TAG, "Waiting for region detection to complete...");
                regionOptimizer.waitForDetection(3000);
            }

            createPeerConnection();

            peerConnection.setRemoteDescription(new SdpObserver() {
                @Override
                public void onCreateSuccess(SessionDescription sdp) {}

                @Override
                public void onSetSuccess() {
                    Log.d(TAG, "Remote description set successfully");
                    createAnswer();
                }

                @Override
                public void onCreateFailure(String error) {
                    Log.e(TAG, "Error setting remote description: " + error);
                }

                @Override
                public void onSetFailure(String error) {
                    Log.e(TAG, "Error setting remote description: " + error);
                }
            }, sdp);

        } catch (Exception e) {
            Log.e(TAG, "Error handling offer: " + e.getMessage());
        }
    }

    private void createPeerConnection() {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();

        if (regionOptimizer != null && regionOptimizer.getDetectedRegion() != RegionOptimizer.Region.UNKNOWN) {
            String[] servers = regionOptimizer.getServersForRegion(regionOptimizer.getDetectedRegion());
            for (String server : servers) {
                iceServers.add(PeerConnection.IceServer.builder(server).createIceServer());
                AppLogger.i(TAG, "Using regional server: " + server);
            }
        } else {
            iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
            iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
            AppLogger.i(TAG, "Using default STUN servers");
        }

        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(iceServers);
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;

        peerConnection = peerConnectionFactory.createPeerConnection(config, new PeerConnection.Observer() {
            @Override
            public void onSignalingChange(PeerConnection.SignalingState state) {
                Log.d(TAG, "Signaling state: " + state);
            }

            @Override
            public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                Log.d(TAG, "ICE connection state: " + state);
                if (state == PeerConnection.IceConnectionState.CONNECTED) {
                    mainHandler.post(() -> updateNotification("已连接控制器"));
                } else if (state == PeerConnection.IceConnectionState.DISCONNECTED) {
                    mainHandler.post(() -> updateNotification("控制器已断开"));
                }
            }

            @Override
            public void onIceConnectionReceivingChange(boolean receiving) {
                Log.d(TAG, "ICE receiving: " + receiving);
            }

            @Override
            public void onIceGatheringChange(PeerConnection.IceGatheringState state) {
                Log.d(TAG, "ICE gathering state: " + state);
            }

            @Override
            public void onIceCandidate(IceCandidate candidate) {
                sendIceCandidate(candidate);
            }

            @Override
            public void onIceCandidatesRemoved(IceCandidate[] candidates) {}

            @Override
            public void onAddStream(MediaStream stream) {
                Log.d(TAG, "Stream added");
            }

            @Override
            public void onRemoveStream(MediaStream stream) {
                Log.d(TAG, "Stream removed");
            }

            @Override
            public void onDataChannel(DataChannel channel) {
                Log.d(TAG, "Data channel received");
                dataChannel = channel;
                setupDataChannel();
            }

            @Override
            public void onRenegotiationNeeded() {
                Log.d(TAG, "Renegotiation needed");
            }

            @Override
            public void onAddTrack(RtpReceiver receiver, MediaStream[] streams) {
                Log.d(TAG, "Track added");
            }
        });

        createVideoTrack();
        createAudioTrack();

        if (audioTrack != null) {
            peerConnection.addTrack(audioTrack, new ArrayList<>());
        }

        if (videoTrack != null) {
            setupFrameInjector();
        }
    }

    private void createVideoTrack() {
        videoSource = peerConnectionFactory.createVideoSource(false);
        videoTrack = peerConnectionFactory.createVideoTrack("video_track", videoSource);
        videoTrack.setEnabled(true);
    }

    private void createAudioTrack() {
        AudioSource audioSource = peerConnectionFactory.createAudioSource(new MediaConstraints());
        audioTrack = peerConnectionFactory.createAudioTrack("audio_track", audioSource);
        audioTrack.setEnabled(true);
    }

    private void createAnswer() {
        MediaConstraints constraints = new MediaConstraints();
        constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"));
        constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"));

        peerConnection.createAnswer(new SdpObserver() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                peerConnection.setLocalDescription(new SdpObserver() {
                    @Override
                    public void onCreateSuccess(SessionDescription sdp) {}

                    @Override
                    public void onSetSuccess() {
                        sendAnswer();
                    }

                    @Override
                    public void onCreateFailure(String error) {
                        Log.e(TAG, "Error setting local description: " + error);
                    }

                    @Override
                    public void onSetFailure(String error) {
                        Log.e(TAG, "Error setting local description: " + error);
                    }
                }, sdp);
            }

            @Override
            public void onSetSuccess() {}

            @Override
            public void onCreateFailure(String error) {
                Log.e(TAG, "Error creating answer: " + error);
            }

            @Override
            public void onSetFailure(String error) {
                Log.e(TAG, "Error setting answer: " + error);
            }
        }, constraints);
    }

    private void handleAnswer(org.json.JSONObject data) {
        try {
            SessionDescription sdp = new SessionDescription(
                    SessionDescription.Type.ANSWER,
                    data.getString("sdp")
            );

            peerConnection.setRemoteDescription(new SdpObserver() {
                @Override
                public void onCreateSuccess(SessionDescription sdp) {}

                @Override
                public void onSetSuccess() {
                    Log.d(TAG, "Remote description set from answer");
                }

                @Override
                public void onCreateFailure(String error) {}

                @Override
                public void onSetFailure(String error) {
                    Log.e(TAG, "Error setting remote description from answer: " + error);
                }
            }, sdp);

        } catch (Exception e) {
            Log.e(TAG, "Error handling answer: " + e.getMessage());
        }
    }

    private void handleIceCandidate(org.json.JSONObject data) {
        try {
            IceCandidate candidate = new IceCandidate(
                    data.getString("sdpMid"),
                    data.getInt("sdpMLineIndex"),
                    data.getString("candidate")
            );
            peerConnection.addIceCandidate(candidate);
        } catch (Exception e) {
            Log.e(TAG, "Error handling ICE candidate: " + e.getMessage());
        }
    }

    private void sendIceCandidate(IceCandidate candidate) {
        String message = String.format(
                "{\"type\":\"ice-candidate\",\"targetType\":\"controller\",\"data\":{\"sdpMid\":\"%s\",\"sdpMLineIndex\":%d,\"candidate\":\"%s\"}}",
                candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp);
        wsClient.send(message);
    }

    private void sendAnswer() {
        SessionDescription sdp = peerConnection.getLocalDescription();
        String message = String.format(
                "{\"type\":\"answer\",\"targetType\":\"controller\",\"data\":{\"sdp\":\"%s\"}}",
                sdp.description);
        wsClient.send(message);
    }

    private void setupDataChannel() {
        if (dataChannel == null) return;

        dataChannel.registerObserver(new DataChannel.Observer() {
            @Override
            public void onBufferedAmountChange(long amount) {
                Log.d(TAG, "Buffered amount: " + amount);
            }

            @Override
            public void onStateChange() {
                Log.d(TAG, "Data channel state: " + dataChannel.state());
                if (dataChannel.state() == DataChannel.State.OPEN) {
                    Log.d(TAG, "Data channel opened");
                }
            }

            @Override
            public void onMessage(DataChannel.Buffer buffer) {
                ByteBuffer data = buffer.data;
                byte[] bytes = new byte[data.remaining()];
                data.get(bytes);
                String message = new String(bytes, StandardCharsets.UTF_8);
                handleControlMessage(message);
            }
        });
    }

    private void handleControlMessage(String message) {
        try {
            org.json.JSONObject json = new org.json.JSONObject(message);
            String action = json.getString("action");

            switch (action) {
                case "touchstart":
                case "touchmove":
                case "touchend":
                    handleTouchEvent(action, json);
                    break;
                case "scroll":
                    handleScrollEvent(json);
                    break;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error handling control message: " + e.getMessage());
        }
    }

    private void handleTouchEvent(String action, org.json.JSONObject data) throws org.json.JSONException {
        float x = (float) data.getDouble("x");
        float y = (float) data.getDouble("y");

        int screenX = (int) (x * screenWidth);
        int screenY = (int) (y * screenHeight);

        Log.d(TAG, String.format("Touch %s: (%.2f, %.2f) -> (%d, %d)", action, x, y, screenX, screenY));

        Intent touchIntent = new Intent(this, TouchService.class);
        touchIntent.setAction(action);
        touchIntent.putExtra("x", screenX);
        touchIntent.putExtra("y", screenY);
        startService(touchIntent);
    }

    private void handleScrollEvent(org.json.JSONObject data) throws org.json.JSONException {
        float deltaX = (float) data.getDouble("deltaX");
        float deltaY = (float) data.getDouble("deltaY");

        Log.d(TAG, String.format("Scroll: (%.2f, %.2f)", deltaX, deltaY));

        Intent scrollIntent = new Intent(this, TouchService.class);
        scrollIntent.setAction("scroll");
        scrollIntent.putExtra("deltaX", (int) deltaX);
        scrollIntent.putExtra("deltaY", (int) deltaY);
        startService(scrollIntent);
    }

    @SuppressWarnings("deprecation")
    public void startScreenCapture(Intent intent) {
        int resultCode = intent.getIntExtra("resultCode", -1);
        android.os.ResultReceiver resultReceiver = intent.getParcelableExtra("resultReceiver");

        if (frameInjector != null) {
            frameInjector.startCapture(resultCode, intent);
        } else {
            Log.w(TAG, "FrameInjector not available, using legacy capture");
            startScreenCaptureLegacy(resultCode, intent);
        }
    }

    @SuppressWarnings("deprecation")
    private void startScreenCaptureLegacy(int resultCode, Intent intent) {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) return;

        mediaProjection = mpm.getMediaProjection(resultCode, intent);

        if (surfaceTextureHelper != null) {
            surfaceTextureHelper.dispose();
        }

        surfaceTextureHelper = SurfaceTextureHelper.create(
                "ScreenCaptureThread", eglBase.getEglBaseContext());

        if (surface != null) {
            surface.release();
        }
        surface = new Surface(new android.graphics.SurfaceTexture(0));

        virtualDisplay = mediaProjection.createVirtualDisplay(
                "ScreenCapture",
                VIDEO_WIDTH,
                VIDEO_HEIGHT,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
        );

        Log.d(TAG, "Screen capture started (legacy)");
    }

    private void updateNotification(String text) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            Notification notification = createNotification();
            manager.notify(NOTIFICATION_ID, notification);
        }
    }

    private void disconnect() {
        stopABRMonitoring();

        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
        }

        if (mediaProjection != null) {
            mediaProjection.stop();
            mediaProjection = null;
        }

        if (surface != null) {
            surface.release();
            surface = null;
        }

        if (surfaceTextureHelper != null) {
            surfaceTextureHelper.dispose();
            surfaceTextureHelper = null;
        }

        if (dataChannel != null) {
            dataChannel.close();
            dataChannel = null;
        }

        if (peerConnection != null) {
            peerConnection.close();
            peerConnection = null;
        }

        if (videoTrack != null) {
            videoTrack.dispose();
            videoTrack = null;
        }

        if (videoSource != null) {
            videoSource.dispose();
            videoSource = null;
        }

        if (wsClient != null) {
            wsClient.disconnect();
            wsClient = null;
        }

        if (frameInjector != null) {
            frameInjector.release();
            frameInjector = null;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isRunning = false;
        disconnect();
        executor.shutdown();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}
