package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public class WebSocketClient {
    private static final String TAG = "WebSocketClient";
    private static final int RECONNECT_DELAY = 3000;

    private final String serverUrl;
    private final Callback callback;
    private WebSocket webSocket;
    private OkHttpClient client;
    private boolean isConnected = false;
    private boolean shouldReconnect = true;

    public interface Callback {
        void onConnected();
        void onMessage(String message);
        void onDisconnected();
        void onError(String error);
    }

    public WebSocketClient(String serverUrl, Callback callback) {
        this.serverUrl = serverUrl;
        this.callback = callback;
        this.client = new OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(30, TimeUnit.SECONDS)
                .build();
    }

    public void connect() {
        shouldReconnect = true;
        Request request = new Request.Builder()
                .url(serverUrl)
                .build();

        webSocket = client.newWebSocket(request, new okhttp3.WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                Log.d(TAG, "WebSocket opened");
                isConnected = true;
                if (callback != null) {
                    callback.onConnected();
                }
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                Log.d(TAG, "Received message: " + text);
                if (callback != null) {
                    callback.onMessage(text);
                }
            }

            @Override
            public void onClosing(WebSocket webSocket, int code, String reason) {
                Log.d(TAG, "WebSocket closing: " + reason);
                webSocket.close(1000, null);
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                Log.d(TAG, "WebSocket closed: " + reason);
                isConnected = false;
                if (callback != null) {
                    callback.onDisconnected();
                }
                attemptReconnect();
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                Log.e(TAG, "WebSocket failure: " + t.getMessage());
                isConnected = false;
                if (callback != null) {
                    callback.onError(t.getMessage());
                }
                attemptReconnect();
            }
        });
    }

    private void attemptReconnect() {
        if (!shouldReconnect) return;

        Log.d(TAG, "Attempting to reconnect in " + RECONNECT_DELAY + "ms...");
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (shouldReconnect && !isConnected) {
                Log.d(TAG, "Reconnecting...");
                connect();
            }
        }, RECONNECT_DELAY);
    }

    public void send(String message) {
        if (webSocket != null && isConnected) {
            webSocket.send(message);
        } else {
            Log.w(TAG, "Cannot send message: WebSocket not connected");
        }
    }

    public void disconnect() {
        shouldReconnect = false;
        if (webSocket != null) {
            webSocket.close(1000, "Client disconnect");
            webSocket = null;
        }
        isConnected = false;
    }

    public boolean isConnected() {
        return isConnected;
    }
}
