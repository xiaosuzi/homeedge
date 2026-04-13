package com.homeedge.remote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.webrtc.IceCandidate;
import org.webrtc.PeerConnection;
import org.webrtc.RtcCertificatePem;
import org.webrtc.SessionDescription;
import org.webrtc.SdpObserver;
import org.webrtc.StatsObserver;
import org.webrtc.StatsReport;

import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public class MediaRelayManager {
    private static final String TAG = "MediaRelayManager";

    public static final int CONNECTION_MODE_P2P = 0;
    public static final int CONNECTION_MODE_RELAY = 1;
    public static final int CONNECTION_MODE_UNKNOWN = -1;

    private static final long P2P_FAILURE_TIMEOUT_MS = 15000;
    private static final long ICE_CHECK_TIMEOUT_MS = 5000;
    private static final int MAX_ICE_CANDIDATES = 10;

    private final Context context;
    private final PeerConnection peerConnection;
    private final WebSocketClient wsClient;

    private final AtomicInteger connectionMode = new AtomicInteger(CONNECTION_MODE_UNKNOWN);
    private final AtomicBoolean isRelayEnabled = new AtomicBoolean(false);
    private final AtomicBoolean isP2PFailed = new AtomicBoolean(false);
    private final AtomicBoolean isIceCompleted = new AtomicBoolean(false);
    private final AtomicBoolean isConnectionEstablished = new AtomicBoolean(false);

    private int relayConnectionAttempts = 0;
    private int maxRelayAttempts = 3;

    private String turnServerUrl;
    private String turnUsername;
    private String turnCredential;

    private long connectionStartTime = 0;
    private long lastIceCheckTime = 0;

    private final List<IceCandidate> pendingIceCandidates = new ArrayList<>();
    private final Handler mainHandler;
    private final Handler backgroundHandler;

    private RelayConnectionListener listener;
    private P2PFailureDetector p2pFailureDetector;

    public interface RelayConnectionListener {
        void onRelayConnected();
        void onRelayFailed(String error);
        void onRelayModeActivated();
        void onP2PFailed();
        void onP2PConnectionEstablished();
        void onIceCandidateReceived(IceCandidate candidate);
        void onIceConnectionCompleted();
    }

    public MediaRelayManager(Context context, PeerConnection peerConnection, WebSocketClient wsClient) {
        this.context = context;
        this.peerConnection = peerConnection;
        this.wsClient = wsClient;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.backgroundHandler = new Handler(Looper.getMainLooper());
    }

    public void setListener(RelayConnectionListener listener) {
        this.listener = listener;
    }

    public void configureTurnServer(String url, String username, String credential) {
        this.turnServerUrl = url;
        this.turnUsername = username;
        this.turnCredential = credential;
        Log.i(TAG, String.format("TURN server configured: %s (user: %s)", url, username));
    }

    public void enableRelay() {
        isRelayEnabled.set(true);
        Log.i(TAG, "Relay mode enabled");
    }

    public void disableRelay() {
        isRelayEnabled.set(false);
        Log.i(TAG, "Relay mode disabled");
    }

    public List<PeerConnection.IceServer> getIceServers() {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();

        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302")
                .createIceServer());

        if (turnServerUrl != null && turnUsername != null && turnCredential != null) {
            PeerConnection.IceServer.Builder turnBuilder =
                    PeerConnection.IceServer.builder("turn:" + turnServerUrl)
                            .setUsername(turnUsername)
                            .setPassword(turnCredential);
            iceServers.add(turnBuilder.createIceServer());
            Log.i(TAG, "TURN server added to ICE servers");
        }

        return iceServers;
    }

    public void startP2PConnection() {
        connectionStartTime = System.currentTimeMillis();
        isP2PFailed.set(false);
        isIceCompleted.set(false);
        isConnectionEstablished.set(false);
        pendingIceCandidates.clear();

        Log.i(TAG, "Starting P2P connection attempt...");

        startP2PFailureDetector();

        mainHandler.postDelayed(() -> {
            if (!isConnectionEstablished.get() && !isIceCompleted.get()) {
                checkIceConnectionState();
            }
        }, ICE_CHECK_TIMEOUT_MS);
    }

    private void startP2PFailureDetector() {
        p2pFailureDetector = new P2PFailureDetector();
        p2pFailureDetector.start();
    }

    public void onIceCandidate(IceCandidate candidate) {
        if (candidate == null) {
            Log.i(TAG, "ICE candidate gathering completed");
            onIceGatheringCompleted();
            return;
        }

        Log.d(TAG, String.format("ICE candidate: %s %d %s",
                candidate.sdpMid, candidate.sdpMLineIndex,
                candidate.sdp.substring(0, Math.min(50, candidate.sdp.length()))));

        if (isIceCompleted.get()) {
            if (listener != null) {
                listener.onIceCandidateReceived(candidate);
            }
        } else {
            synchronized (pendingIceCandidates) {
                pendingIceCandidates.add(candidate);
            }
        }

        updateConnectionModeFromCandidate(candidate);
    }

    private void updateConnectionModeFromCandidate(IceCandidate candidate) {
        String sdp = candidate.sdp.toLowerCase();

        if (sdp.contains("relay") || sdp.contains("srflx") || sdp.contains("prflx")) {
            if (sdp.contains("relay")) {
                connectionMode.set(CONNECTION_MODE_RELAY);
                Log.i(TAG, "Connection mode changed to RELAY (TURN)");
            } else {
                connectionMode.set(CONNECTION_MODE_P2P);
                Log.i(TAG, "Connection mode: P2P (STUN successful)");
            }

            isP2PFailed.set(false);
        }
    }

    public void onIceGatheringCompleted() {
        Log.i(TAG, "ICE gathering completed");

        if (!isIceCompleted.get()) {
            isIceCompleted.set(true);
            flushPendingIceCandidates();

            if (listener != null) {
                listener.onIceConnectionCompleted();
            }
        }
    }

    private void flushPendingIceCandidates() {
        synchronized (pendingIceCandidates) {
            if (listener != null) {
                for (IceCandidate candidate : pendingIceCandidates) {
                    listener.onIceCandidateReceived(candidate);
                }
            }
            pendingIceCandidates.clear();
        }
    }

    private void checkIceConnectionState() {
        if (isConnectionEstablished.get()) {
            return;
        }

        long elapsed = System.currentTimeMillis() - connectionStartTime;
        Log.d(TAG, String.format("ICE check at %dms, mode=%d, p2p_failed=%b",
                elapsed, connectionMode.get(), isP2PFailed.get()));

        if (connectionMode.get() == CONNECTION_MODE_UNKNOWN && elapsed > P2P_FAILURE_TIMEOUT_MS / 2) {
            Log.w(TAG, "ICE check taking too long, may need relay");
        }

        if (elapsed > P2P_FAILURE_TIMEOUT_MS && !isConnectionEstablished.get()) {
            handleP2PFailure();
        }
    }

    private void handleP2PFailure() {
        if (isP2PFailed.getAndSet(true)) {
            return;
        }

        Log.w(TAG, "P2P connection failed, checking if relay should be used...");

        if (listener != null) {
            mainHandler.post(() -> listener.onP2PFailed());
        }

        if (isRelayEnabled.get() && relayConnectionAttempts < maxRelayAttempts) {
            switchToRelayMode();
        } else {
            Log.e(TAG, "Cannot switch to relay: relay disabled or max attempts reached");
        }
    }

    public void switchToRelayMode() {
        relayConnectionAttempts++;
        Log.i(TAG, String.format("Switching to relay mode (attempt %d/%d)",
                relayConnectionAttempts, maxRelayAttempts));

        connectionStartTime = System.currentTimeMillis();
        isIceCompleted.set(false);
        isConnectionEstablished.set(false);
        connectionMode.set(CONNECTION_MODE_RELAY);

        if (listener != null) {
            listener.onRelayModeActivated();
        }

        if (turnServerUrl == null) {
            requestTurnCredentials();
        } else {
            restartIceGathering();
        }
    }

    private void requestTurnCredentials() {
        if (wsClient == null || !wsClient.isConnected()) {
            Log.e(TAG, "WebSocket not connected, cannot request TURN credentials");
            return;
        }

        Log.i(TAG, "Requesting TURN credentials from server...");

        String request = String.format(
                "{\"type\":\"turn_credentials_request\",\"deviceId\":\"%s\"}",
                "android_device"
        );

        wsClient.send(request);
    }

    public void onTurnCredentialsReceived(String username, String credential, String url) {
        Log.i(TAG, "Received TURN credentials from server");

        this.turnUsername = username;
        this.turnCredential = credential;
        this.turnServerUrl = url;

        enableRelay();
        restartIceGathering();
    }

    private void restartIceGathering() {
        Log.i(TAG, "Restarting ICE gathering with relay configuration...");

        List<PeerConnection.IceServer> iceServers = getIceServers();

        Log.i(TAG, String.format("ICE servers configured: %d servers", iceServers.size()));
        for (PeerConnection.IceServer server : iceServers) {
            Log.i(TAG, "  - " + server.urls.get(0));
        }

        mainHandler.post(() -> {
            if (listener != null) {
                listener.onRelayConnected();
            }
        });
    }

    public void onConnectionEstablished() {
        if (isConnectionEstablished.getAndSet(true)) {
            return;
        }

        long connectionTime = System.currentTimeMillis() - connectionStartTime;
        Log.i(TAG, String.format("Connection established in %dms (mode: %s)",
                connectionTime,
                connectionMode.get() == CONNECTION_MODE_RELAY ? "RELAY" : "P2P"));

        if (p2pFailureDetector != null) {
            p2pFailureDetector.stop();
        }

        if (listener != null) {
            listener.onP2PConnectionEstablished();
        }
    }

    public boolean isP2PMode() {
        return connectionMode.get() == CONNECTION_MODE_P2P;
    }

    public boolean isRelayMode() {
        return connectionMode.get() == CONNECTION_MODE_RELAY;
    }

    public int getConnectionMode() {
        return connectionMode.get();
    }

    public boolean isConnectionEstablished() {
        return isConnectionEstablished.get();
    }

    public boolean isP2PFailed() {
        return isP2PFailed.get();
    }

    public String getConnectionModeString() {
        switch (connectionMode.get()) {
            case CONNECTION_MODE_P2P:
                return "P2P (Direct)";
            case CONNECTION_MODE_RELAY:
                return "Relay (TURN)";
            default:
                return "Unknown";
        }
    }

    private class P2PFailureDetector {
        private static final long CHECK_INTERVAL_MS = 2000;
        private boolean running = false;
        private Handler checkerHandler = new Handler(Looper.getMainLooper());

        public void start() {
            running = true;
            check();
        }

        public void stop() {
            running = false;
            checkerHandler.removeCallbacksAndMessages(null);
        }

        private void check() {
            if (!running) return;

            long elapsed = System.currentTimeMillis() - connectionStartTime;

            if (!isConnectionEstablished.get() && elapsed > P2P_FAILURE_TIMEOUT_MS) {
                handleP2PFailure();
                stop();
                return;
            }

            if (isConnectionEstablished.get() || isP2PFailed.get()) {
                stop();
                return;
            }

            checkerHandler.postDelayed(this::check, CHECK_INTERVAL_MS);
        }
    }

    public void release() {
        Log.i(TAG, "Releasing MediaRelayManager");

        if (p2pFailureDetector != null) {
            p2pFailureDetector.stop();
        }

        isRelayEnabled.set(false);
        isP2PFailed.set(false);
        isIceCompleted.set(false);
        isConnectionEstablished.set(false);

        synchronized (pendingIceCandidates) {
            pendingIceCandidates.clear();
        }
    }
}
