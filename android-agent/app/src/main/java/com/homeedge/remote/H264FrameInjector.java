package com.homeedge.remote;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;

import org.webrtc.EglBase;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceVideoRenderer;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoFrame;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class H264FrameInjector {
    private static final String TAG = "H264FrameInjector";
    private static final int INJECTOR_FPS = 25;
    private static final long FRAME_INTERVAL_NS = 1000000000L / INJECTOR_FPS;

    private final Context context;
    private final EglBase eglBase;
    private final VideoSource videoSource;
    private final VideoTrack videoTrack;
    private final BandwidthAdaptor bandwidthAdaptor;

    private VideoCapturer videoCapturer;
    private SurfaceTextureHelper surfaceTextureHelper;
    private ImageReader imageReader;
    private VirtualDisplay virtualDisplay;
    private Surface captureSurface;

    private int targetWidth = 720;
    private int targetHeight = 1280;
    private int currentBitrate = 1500000;
    private int currentFps = INJECTOR_FPS;

    private ExecutorService captureExecutor;
    private Handler mainHandler;
    private AtomicBoolean isCapturing = new AtomicBoolean(false);
    private AtomicBoolean isPaused = new AtomicBoolean(false);

    private long lastFrameTimeNs = 0;
    private final AtomicInteger frameCount = new AtomicInteger(0);
    private long fpsStartTimeMs = 0;

    private FrameInjectionListener listener;

    public interface FrameInjectionListener {
        void onFrameInjected(int width, int height, long timestampNs);
        void onBitrateChanged(int bitrate);
        void onResolutionChanged(int width, int height);
        void onFpsUpdated(int fps);
        void onError(String error);
    }

    public H264FrameInjector(Context context, EglBase eglBase, VideoSource videoSource,
                            VideoTrack videoTrack, BandwidthAdaptor bandwidthAdaptor) {
        this.context = context;
        this.eglBase = eglBase;
        this.videoSource = videoSource;
        this.videoTrack = videoTrack;
        this.bandwidthAdaptor = bandwidthAdaptor;
        this.captureExecutor = Executors.newSingleThreadExecutor();
        this.mainHandler = new Handler(Looper.getMainLooper());

        updateResolutionFromABR();
    }

    public void setListener(FrameInjectionListener listener) {
        this.listener = listener;
    }

    public void initialize() {
        Log.i(TAG, "Initializing H264 Frame Injector");

        captureExecutor.execute(() -> {
            try {
                createCapturePipeline();
                mainHandler.post(this::updateResolutionFromABR);
                Log.i(TAG, "H264 Frame Injector initialized successfully");
            } catch (Exception e) {
                Log.e(TAG, "Failed to initialize H264 Frame Injector", e);
                if (listener != null) {
                    mainHandler.post(() -> listener.onError("Initialization failed: " + e.getMessage()));
                }
            }
        });
    }

    private void createCapturePipeline() {
        Log.i(TAG, "Creating capture pipeline...");

        if (videoSource == null) {
            throw new RuntimeException("VideoSource is null");
        }

        surfaceTextureHelper = SurfaceTextureHelper.create(
                "H264InjectionThread",
                eglBase.getEglBaseContext()
        );

        if (surfaceTextureHelper == null) {
            throw new RuntimeException("Failed to create SurfaceTextureHelper");
        }

        videoCapturer = new FrameInjectingCapturer(
                surfaceTextureHelper,
                videoSource.getCapturerObserver()
        );

        Log.i(TAG, "Capture pipeline created successfully");
    }

    public void startCapture(int resultCode, android.content.Intent data) {
        if (isCapturing.get()) {
            Log.w(TAG, "Capture already started");
            return;
        }

        captureExecutor.execute(() -> {
            try {
                MediaProjectionManager mpm = (MediaProjectionManager)
                        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                if (mpm == null) {
                    throw new RuntimeException("MediaProjectionManager not available");
                }

                MediaProjection mediaProjection = mpm.getMediaProjection(resultCode, data);

                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                Display display = wm.getDefaultDisplay();
                DisplayMetrics metrics = new DisplayMetrics();
                display.getRealMetrics(metrics);
                int screenDensity = metrics.densityDpi;

                SurfaceTexture surfaceTexture = surfaceTextureHelper.getSurfaceTexture();
                if (surfaceTexture == null) {
                    surfaceTexture = new SurfaceTexture(false);
                }
                captureSurface = new Surface(surfaceTexture);

                virtualDisplay = mediaProjection.createVirtualDisplay(
                        "H264ScreenCapture",
                        targetWidth,
                        targetHeight,
                        screenDensity,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        captureSurface,
                        null,
                        null
                );

                isCapturing.set(true);
                isPaused.set(false);
                fpsStartTimeMs = System.currentTimeMillis();
                frameCount.set(0);

                videoCapturer.startCapture(targetWidth, targetHeight, currentFps * 1000);

                if (videoTrack != null) {
                    videoTrack.setEnabled(true);
                }

                Log.i(TAG, String.format("Screen capture started: %dx%d @ %dfps",
                        targetWidth, targetHeight, currentFps));

                if (listener != null) {
                    mainHandler.post(() -> listener.onFrameInjected(targetWidth, targetHeight, System.nanoTime()));
                }

            } catch (Exception e) {
                Log.e(TAG, "Failed to start capture", e);
                if (listener != null) {
                    mainHandler.post(() -> listener.onError("Start capture failed: " + e.getMessage()));
                }
            }
        });
    }

    public void stopCapture() {
        if (!isCapturing.get()) {
            return;
        }

        captureExecutor.execute(() -> {
            isCapturing.set(false);

            try {
                if (videoCapturer != null) {
                    videoCapturer.stopCapture();
                    Log.i(TAG, "Video capturer stopped");
                }

                if (virtualDisplay != null) {
                    virtualDisplay.release();
                    virtualDisplay = null;
                    Log.i(TAG, "Virtual display released");
                }

                if (captureSurface != null) {
                    captureSurface.release();
                    captureSurface = null;
                }

                Log.i(TAG, "Screen capture stopped");
            } catch (Exception e) {
                Log.e(TAG, "Error stopping capture", e);
            }
        });
    }

    public void pauseCapture() {
        isPaused.set(true);
        if (videoTrack != null) {
            videoTrack.setEnabled(false);
        }
        Log.i(TAG, "Capture paused");
    }

    public void resumeCapture() {
        isPaused.set(false);
        if (videoTrack != null) {
            videoTrack.setEnabled(true);
        }
        Log.i(TAG, "Capture resumed");
    }

    public void updateBitrate(int bitrate) {
        if (bitrate != currentBitrate) {
            currentBitrate = bitrate;
            Log.i(TAG, "Bitrate updated to: " + (bitrate / 1000) + "kbps");

            if (listener != null) {
                mainHandler.post(() -> listener.onBitrateChanged(bitrate));
            }

            if (videoCapturer instanceof FrameInjectingCapturer) {
                ((FrameInjectingCapturer) videoCapturer).setEncoderBitrate(bitrate);
            }
        }
    }

    public void updateResolution(int width, int height) {
        if (width != targetWidth || height != targetHeight) {
            Log.i(TAG, String.format("Resolution changing: %dx%d -> %dx%d",
                    targetWidth, targetHeight, width, height));

            targetWidth = width;
            targetHeight = height;

            boolean wasCapturing = isCapturing.get();
            if (wasCapturing) {
                stopCapture();
            }

            if (videoCapturer != null) {
                videoCapturer.changeCaptureFormat(width, height, currentFps * 1000);
            }

            if (wasCapturing) {
                startCaptureWithExistingProjection();
            }

            if (listener != null) {
                mainHandler.post(() -> listener.onResolutionChanged(width, height));
            }
        }
    }

    private void startCaptureWithExistingProjection() {
        captureExecutor.execute(() -> {
            try {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                Display display = wm.getDefaultDisplay();
                DisplayMetrics metrics = new DisplayMetrics();
                display.getRealMetrics(metrics);
                int screenDensity = metrics.densityDpi;

                if (captureSurface == null) {
                    SurfaceTexture surfaceTexture = surfaceTextureHelper.getSurfaceTexture();
                    if (surfaceTexture == null) {
                        surfaceTexture = new SurfaceTexture(false);
                    }
                    captureSurface = new Surface(surfaceTexture);
                }

                MediaProjectionManager mpm = (MediaProjectionManager)
                        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                if (mpm != null) {
                    MediaProjection projection = mpm.getMediaProjection(
                            android.app.Activity.RESULT_OK, new android.content.Intent());
                    if (projection != null) {
                        virtualDisplay = projection.createVirtualDisplay(
                                "H264ScreenCapture",
                                targetWidth,
                                targetHeight,
                                screenDensity,
                                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                                captureSurface,
                                null,
                                null
                        );
                        isCapturing.set(true);
                        videoCapturer.startCapture(targetWidth, targetHeight, currentFps * 1000);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to restart capture", e);
            }
        });
    }

    private void updateResolutionFromABR() {
        if (bandwidthAdaptor != null) {
            BandwidthAdaptor.QualityLevel level = bandwidthAdaptor.getCurrentLevel();
            if (level != null) {
                int newWidth = level.width;
                int newHeight = level.height;
                int newBitrate = level.bitrate;

                if (newWidth != targetWidth || newHeight != targetHeight) {
                    updateResolution(newWidth, newHeight);
                }

                if (newBitrate != currentBitrate) {
                    updateBitrate(newBitrate);
                }
            }
        }
    }

    public void onBandwidthAdaptorChanged(BandwidthAdaptor.QualityLevel newLevel) {
        if (newLevel != null) {
            updateResolution(newLevel.width, newLevel.height);
            updateBitrate(newLevel.bitrate);
        }
    }

    public int getCurrentFps() {
        long elapsedMs = System.currentTimeMillis() - fpsStartTimeMs;
        if (elapsedMs > 1000) {
            int fps = (int) (frameCount.get() * 1000 / elapsedMs);
            return fps;
        }
        return 0;
    }

    public int getFrameCount() {
        return frameCount.get();
    }

    public boolean isCapturing() {
        return isCapturing.get();
    }

    public void release() {
        stopCapture();

        if (surfaceTextureHelper != null) {
            surfaceTextureHelper.dispose();
            surfaceTextureHelper = null;
        }

        if (videoCapturer != null) {
            videoCapturer.dispose();
            videoCapturer = null;
        }

        if (imageReader != null) {
            imageReader.close();
            imageReader = null;
        }

        captureExecutor.shutdown();
        Log.i(TAG, "H264 Frame Injector released");
    }

    private class FrameInjectingCapturer implements VideoCapturer {
        private static final String TAG = "FrameInjectingCapturer";
        private final SurfaceTextureHelper surfaceTextureHelper;
        private final CapturerObserver capturerObserver;
        private int encoderBitrate = 1500000;
        private int width = 720;
        private int height = 1280;
        private int framerate = 25;
        private boolean isCapturing = false;

        FrameInjectingCapturer(SurfaceTextureHelper surfaceTextureHelper, CapturerObserver capturerObserver) {
            this.surfaceTextureHelper = surfaceTextureHelper;
            this.capturerObserver = capturerObserver;
        }

        @Override
        public void initialize(SurfaceTextureHelper surfaceTextureHelper, Context context,
                               CapturerObserver capturerObserver) {
            Log.i(TAG, "FrameInjectingCapturer initialized with SurfaceTextureHelper");
        }

        @Override
        public void startCapture(int width, int height, int framerate) {
            this.width = width;
            this.height = height;
            this.framerate = framerate / 1000;
            this.isCapturing = true;
            Log.i(TAG, String.format("startCapture: %dx%d @ %dfps", width, height, this.framerate));
        }

        @Override
        public void stopCapture() {
            this.isCapturing = false;
            Log.i(TAG, "stopCapture called");
        }

        @Override
        public void changeCaptureFormat(int width, int height, int framerate) {
            this.width = width;
            this.height = height;
            this.framerate = framerate / 1000;
            Log.i(TAG, String.format("changeCaptureFormat: %dx%d @ %dfps", width, height, this.framerate));
        }

        @Override
        public void setEncoderBitrate(int bitrate) {
            this.encoderBitrate = bitrate;
            Log.i(TAG, "Encoder bitrate set to: " + (bitrate / 1000) + "kbps");
        }

        @Override
        public void dispose() {
            this.isCapturing = false;
            Log.i(TAG, "FrameInjectingCapturer disposed");
        }

        public CapturerObserver getCapturerObserver() {
            return capturerObserver;
        }
    }
}
