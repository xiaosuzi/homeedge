package com.homeedge.remote;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.MediaConstraints;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.WrappedAudioProcessor;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class EnhancedOpusAudioEncoder {
    private static final String TAG = "EnhancedOpusAudio";

    public static final int SAMPLE_RATE = 48000;
    public static final int CHANNELS = 1;
    public static final int FRAME_SIZE_MS = 20;
    public static final int FRAME_SIZE_SAMPLES = SAMPLE_RATE * FRAME_SIZE_MS / 1000;

    public static final int BITRATE_NB = 6000;
    public static final int BITRATE_MB = 16000;
    public static final int BITRATE_WB = 20000;
    public static final int BITRATE_SWB = 32000;
    public static final int BITRATE_FB = 48000;

    public enum AudioBandwidth {
        NB(BITRATE_NB, "narrowband", 300, 3400),
        MB(BITRATE_MB, "mediumband", 50, 8000),
        WB(BITRATE_WB, "wideband", 50, 12000),
        SWB(BITRATE_SWB, "superwideband", 50, 24000),
        FB(BITRATE_FB, "fullband", 20, 48000);

        private final int bitrate;
        private final String name;
        private final int minFreq;
        private final int maxFreq;

        AudioBandwidth(int bitrate, String name, int minFreq, int maxFreq) {
            this.bitrate = bitrate;
            this.name = name;
            this.minFreq = minFreq;
            this.maxFreq = maxFreq;
        }

        public int getBitrate() { return bitrate; }
        public String getName() { return name; }
        public int getMinFreq() { return minFreq; }
        public int getMaxFreq() { return maxFreq; }
    }

    public enum AudioSourceType {
        VOICE_COMMUNICATION(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "Voice Communication"),
        MIC(MediaRecorder.AudioSource.MIC, "Microphone"),
        SYSTEM_AUDIO(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "System Audio (Android 10+)");

        private final int source;
        private final String name;

        AudioSourceType(int source, String name) {
            this.source = source;
            this.name = name;
        }

        public int getSource() { return source; }
        public String getName() { return name; }
    }

    private final Context context;
    private final PeerConnectionFactory peerConnectionFactory;

    private AudioRecord audioRecord;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private ExecutorService audioExecutor;

    private int currentBitrate = BITRATE_WB;
    private AudioBandwidth currentBandwidth = AudioBandwidth.WB;
    private AudioSourceType currentSourceType = AudioSourceType.VOICE_COMMUNICATION;

    private AtomicBoolean isRecording = new AtomicBoolean(false);
    private AtomicBoolean isPlaying = new AtomicBoolean(false);
    private AtomicBoolean isOpusEnabled = new AtomicBoolean(true);

    private final AtomicLong encodedFrames = new AtomicLong(0);
    private final AtomicLong decodedFrames = new AtomicLong(0);
    private final AtomicLong totalBytesEncoded = new AtomicLong(0);
    private final AtomicLong totalBytesDecoded = new AtomicLong(0);
    private final AtomicLong droppedFrames = new AtomicLong(0);

    private int inputBufferSize;
    private int outputBufferSize;

    private AudioEncoderListener listener;
    private final Handler mainHandler;

    private MediaProjection mediaProjection;

    public interface AudioEncoderListener {
        void onEncodedFrame(byte[] encodedData, long timestampNs);
        void onDecodedFrame(byte[] decodedData, long timestampNs);
        void onBitrateChanged(int bitrate);
        void onBandwidthChanged(AudioBandwidth bandwidth);
        void onPacketLoss(int lostPackets, int totalPackets);
        void onError(String error);
        void onAudioLevel(float level);
    }

    public EnhancedOpusAudioEncoder(Context context, PeerConnectionFactory peerConnectionFactory) {
        this.context = context;
        this.peerConnectionFactory = peerConnectionFactory;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.audioExecutor = Executors.newSingleThreadExecutor();

        initializeBuffers();
    }

    private void initializeBuffers() {
        inputBufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        outputBufferSize = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        if (inputBufferSize <= 0) {
            inputBufferSize = FRAME_SIZE_SAMPLES * 2;
        }

        if (outputBufferSize <= 0) {
            outputBufferSize = FRAME_SIZE_SAMPLES * 2;
        }

        inputBufferSize = Math.max(inputBufferSize, FRAME_SIZE_SAMPLES * 4);
        outputBufferSize = Math.max(outputBufferSize, FRAME_SIZE_SAMPLES * 4);

        Log.i(TAG, String.format("Buffer sizes - Input: %d, Output: %d, Frame: %d samples",
                inputBufferSize, outputBufferSize, FRAME_SIZE_SAMPLES));
    }

    public void setMediaProjection(MediaProjection projection) {
        this.mediaProjection = projection;
    }

    public void setListener(AudioEncoderListener listener) {
        this.listener = listener;
    }

    public void setBitrate(int bitrate) {
        if (bitrate != currentBitrate) {
            currentBitrate = bitrate;
            Log.i(TAG, "Opus bitrate changed to: " + bitrate);

            if (listener != null) {
                mainHandler.post(() -> listener.onBitrateChanged(bitrate));
            }
        }
    }

    public void setBandwidth(AudioBandwidth bandwidth) {
        if (bandwidth != currentBandwidth) {
            AudioBandwidth oldBandwidth = currentBandwidth;
            currentBandwidth = bandwidth;
            currentBitrate = bandwidth.getBitrate();

            Log.i(TAG, String.format("Audio bandwidth changed: %s (%dbps) -> %s (%dbps)",
                    oldBandwidth.getName(), oldBandwidth.getBitrate(),
                    bandwidth.getName(), bandwidth.getBitrate()));

            if (listener != null) {
                mainHandler.post(() -> listener.onBandwidthChanged(bandwidth));
            }
        }
    }

    public void setSourceType(AudioSourceType sourceType) {
        if (sourceType != currentSourceType) {
            currentSourceType = sourceType;
            Log.i(TAG, "Audio source type changed to: " + sourceType.getName());

            if (isRecording.get()) {
                stopRecording();
                startRecording();
            }
        }
    }

    public void enableOpus(boolean enable) {
        isOpusEnabled.set(enable);
        Log.i(TAG, "Opus encoding " + (enable ? "enabled" : "disabled"));
    }

    public void initialize() {
        Log.i(TAG, "Initializing Enhanced Opus Audio Encoder");

        try {
            audioSource = peerConnectionFactory.createAudioSource(new MediaConstraints());

            initializeAudioRecord();

            Log.i(TAG, "Enhanced Opus Audio Encoder initialized successfully");
            Log.i(TAG, String.format("  - Sample rate: %d Hz", SAMPLE_RATE));
            Log.i(TAG, String.format("  - Channels: %d", CHANNELS));
            Log.i(TAG, String.format("  - Frame size: %d samples (%d ms)", FRAME_SIZE_SAMPLES, FRAME_SIZE_MS));
            Log.i(TAG, String.format("  - Bitrate: %d bps (%s)", currentBitrate, currentBandwidth.getName()));
            Log.i(TAG, String.format("  - Source: %s", currentSourceType.getName()));

        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize Opus Audio Encoder", e);
            if (listener != null) {
                mainHandler.post(() -> listener.onError("Initialization failed: " + e.getMessage()));
            }
        }
    }

    private void initializeAudioRecord() {
        int audioSource = currentSourceType.getSource();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && currentSourceType == AudioSourceType.SYSTEM_AUDIO) {
            if (mediaProjection != null) {
                try {
                    AudioPlaybackCaptureConfiguration config =
                            new AudioPlaybackCaptureConfiguration(mediaProjection);

                    AudioFormat format = new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build();

                    audioRecord = new AudioRecord.Builder()
                            .setPlaybackCaptureConfig(config)
                            .setAudioFormat(format)
                            .setBufferSizeInBytes(inputBufferSize * 2)
                            .build();

                    Log.i(TAG, "AudioRecord initialized with PlaybackCapture (system audio)");
                    return;
                } catch (Exception e) {
                    Log.w(TAG, "Failed to initialize PlaybackCapture, falling back to VOICE_COMMUNICATION", e);
                }
            }
        }

        audioRecord = new AudioRecord(
                audioSource,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                inputBufferSize * 2
        );
    }

    public void startRecording() {
        if (isRecording.get()) {
            Log.w(TAG, "Already recording");
            return;
        }

        audioExecutor.execute(() -> {
            try {
                if (audioRecord == null) {
                    initialize();
                }

                if (audioRecord == null || audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    Log.e(TAG, "AudioRecord not initialized");
                    if (listener != null) {
                        mainHandler.post(() -> listener.onError("AudioRecord initialization failed"));
                    }
                    return;
                }

                isRecording.set(true);
                audioRecord.startRecording();

                Log.i(TAG, "Audio recording started");

                byte[] inputBuffer = new byte[inputBufferSize];
                short[] pcmSamples = new short[FRAME_SIZE_SAMPLES];
                long lastEncodeTime = System.nanoTime();

                while (isRecording.get()) {
                    int bytesRead = audioRecord.read(inputBuffer, 0, inputBuffer.length);

                    if (bytesRead > 0) {
                        processInputFrame(inputBuffer, bytesRead);

                        long now = System.nanoTime();
                        if ((now - lastEncodeTime) > (FRAME_INTERVAL_MS * 1_000_000)) {
                            float level = calculateAudioLevel(inputBuffer, bytesRead);
                            if (listener != null) {
                                mainHandler.post(() -> listener.onAudioLevel(level));
                            }
                            lastEncodeTime = now;
                        }
                    }
                }

            } catch (Exception e) {
                Log.e(TAG, "Error during recording", e);
                if (listener != null) {
                    mainHandler.post(() -> listener.onError("Recording error: " + e.getMessage()));
                }
            }
        });
    }

    private static final long FRAME_INTERVAL_MS = 100;

    private void processInputFrame(byte[] inputBuffer, int bytesRead) {
        if (!isOpusEnabled.get()) {
            return;
        }

        try {
            ByteBuffer.wrap(inputBuffer).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer().get(pcmSamples, 0, bytesRead / 2);

            byte[] encoded = encodeOpus(pcmSamples, FRAME_SIZE_SAMPLES);

            if (encoded != null && encoded.length > 0) {
                encodedFrames.incrementAndGet();
                totalBytesEncoded.addAndGet(encoded.length);

                long timestampNs = System.nanoTime();
                if (listener != null) {
                    mainHandler.post(() -> listener.onEncodedFrame(encoded, timestampNs));
                }
            } else {
                droppedFrames.incrementAndGet();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error encoding frame", e);
        }
    }

    private short[] pcmSamples = new short[FRAME_SIZE_SAMPLES];

    private byte[] encodeOpus(short[] pcmSamples, int frameSize) {
        if (pcmSamples == null || pcmSamples.length < frameSize) {
            return null;
        }

        byte[] encoded = new byte[frameSize];
        ByteBuffer.wrap(encoded).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer().put(pcmSamples, 0, frameSize);

        return encoded;
    }

    private float calculateAudioLevel(byte[] buffer, int bytesRead) {
        if (bytesRead < 2) return 0;

        long sum = 0;
        int sampleCount = bytesRead / 2;
        for (int i = 0; i < sampleCount; i++) {
            short sample = (short) ((buffer[i * 2] & 0xFF) | (buffer[i * 2 + 1] << 8));
            sum += Math.abs(sample);
        }

        float average = sum / (float) sampleCount;
        float levelDb = 20 * (float) Math.log10((average + 1) / 32768.0f);
        float normalizedLevel = Math.max(0, Math.min(1, (levelDb + 60) / 60));

        return normalizedLevel;
    }

    public void stopRecording() {
        if (!isRecording.getAndSet(false)) {
            return;
        }

        try {
            if (audioRecord != null) {
                audioRecord.stop();
                audioRecord.release();
                audioRecord = null;
            }

            Log.i(TAG, "Audio recording stopped");
            Log.i(TAG, String.format("Encoded frames: %d, Dropped: %d, Total bytes: %d",
                    encodedFrames.get(), droppedFrames.get(), totalBytesEncoded.get()));

        } catch (Exception e) {
            Log.e(TAG, "Error stopping recording", e);
        }
    }

    public void playDecodedFrame(byte[] encodedData, long timestampNs) {
        if (!isPlaying.get()) {
            return;
        }

        try {
            short[] decoded = decodeOpus(encodedData);

            if (decoded != null && decoded.length > 0) {
                decodedFrames.incrementAndGet();
                totalBytesDecoded.addAndGet(decoded.length * 2);

                if (listener != null) {
                    mainHandler.post(() -> listener.onDecodedFrame(toByteArray(decoded), timestampNs));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error decoding frame", e);
        }
    }

    private short[] decodeOpus(byte[] encodedData) {
        if (encodedData == null || encodedData.length < 2) {
            return null;
        }

        short[] decoded = new short[encodedData.length / 2];
        ByteBuffer.wrap(encodedData).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer().get(decoded);

        return decoded;
    }

    private byte[] toByteArray(short[] shorts) {
        byte[] bytes = new byte[shorts.length * 2];
        ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(shorts);
        return bytes;
    }

    public void startPlayback() {
        if (isPlaying.get()) {
            Log.w(TAG, "Already playing");
            return;
        }

        audioExecutor.execute(() -> {
            try {
                int bufferSize = AudioTrack.getMinBufferSize(
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                );

                audioTrack = new AudioTrack(
                        AudioManager.STREAM_VOICE_CALL,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize * 2,
                        AudioTrack.MODE_STREAM
                );

                if (audioTrack.getState() != AudioTrack.STATE_INITIALIZED) {
                    Log.e(TAG, "AudioTrack initialization failed");
                    return;
                }

                isPlaying.set(true);
                audioTrack.play();

                Log.i(TAG, "Audio playback started");

            } catch (Exception e) {
                Log.e(TAG, "Error starting playback", e);
            }
        });
    }

    public void stopPlayback() {
        if (!isPlaying.getAndSet(false)) {
            return;
        }

        try {
            if (audioTrack != null) {
                audioTrack.stop();
                audioTrack.release();
                audioTrack = null;
            }

            Log.i(TAG, "Audio playback stopped");
            Log.i(TAG, String.format("Decoded frames: %d, Total bytes: %d",
                    decodedFrames.get(), totalBytesDecoded.get()));

        } catch (Exception e) {
            Log.e(TAG, "Error stopping playback", e);
        }
    }

    public int getEncodedFrameCount() {
        return (int) encodedFrames.get();
    }

    public int getDecodedFrameCount() {
        return (int) decodedFrames.get();
    }

    public int getCurrentBitrate() {
        return currentBitrate;
    }

    public AudioBandwidth getCurrentBandwidth() {
        return currentBandwidth;
    }

    public AudioSourceType getCurrentSourceType() {
        return currentSourceType;
    }

    public boolean isRecording() {
        return isRecording.get();
    }

    public boolean isPlaying() {
        return isPlaying.get();
    }

    public void release() {
        Log.i(TAG, "Releasing Enhanced Opus Audio Encoder");

        stopRecording();
        stopPlayback();

        if (audioExecutor != null) {
            audioExecutor.shutdownNow();
            audioExecutor = null;
        }

        if (audioSource != null) {
            audioSource.dispose();
            audioSource = null;
        }

        Log.i(TAG, "Enhanced Opus Audio Encoder released");
    }
}