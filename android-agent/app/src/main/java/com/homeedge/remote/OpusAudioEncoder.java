package com.homeedge.remote;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.MediaConstraints;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.VoiceEngine;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class OpusAudioEncoder {
    private static final String TAG = "OpusAudioEncoder";

    public static final int SAMPLE_RATE = 48000;
    public static final int CHANNELS = 1;
    public static final int FRAME_SIZE_MS = 20;
    public static final int FRAME_SIZE_SAMPLES = SAMPLE_RATE * FRAME_SIZE_MS / 1000;

    public static final int BITRATE_NB = 6000;
    public static final int BITRATE_MB = 16000;
    public static final int BITRATE_WB = 20000;
    public static final int BITRATE_SWB = 32000;
    public static final int BITRATE_FB = 48000;

    public static final int APPLICATION_VOIP = 2048;
    public static final int APPLICATION_AUDIO = 2049;
    public static final int APPLICATION_LOWDELAY = 2051;

    public enum AudioBandwidth {
        NB(300, 3400, BITRATE_NB, "narrowband"),
        MB(50, 8000, BITRATE_MB, "mediumband"),
        WB(50, 12000, BITRATE_WB, "wideband"),
        SWB(50, 24000, BITRATE_SWB, "superwideband"),
        FB(20, 48000, BITRATE_FB, "fullband")
    }

    private final Context context;
    private final PeerConnectionFactory peerConnectionFactory;

    private AudioRecord audioRecord;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private ExecutorService audioExecutor;

    private int currentBitrate = BITRATE_WB;
    private int currentApplication = APPLICATION_VOIP;
    private AudioBandwidth currentBandwidth = AudioBandwidth.WB;

    private AtomicBoolean isRecording = new AtomicBoolean(false);
    private AtomicBoolean isPlaying = new AtomicBoolean(false);
    private AtomicBoolean isOpusEnabled = new AtomicBoolean(true);

    private final AtomicLong encodedFrames = new AtomicLong(0);
    private final AtomicLong decodedFrames = new AtomicLong(0);
    private final AtomicLong totalBytesEncoded = new AtomicLong(0);
    private final AtomicLong totalBytesDecoded = new AtomicLong(0);

    private int inputBufferSize;
    private int outputBufferSize;

    private OpusEncoder nativeEncoder;
    private OpusDecoder nativeDecoder;

    private AudioEncoderListener listener;
    private final Handler mainHandler;

    public interface AudioEncoderListener {
        void onEncodedFrame(byte[] encodedData, long timestampNs);
        void onDecodedFrame(byte[] decodedData, long timestampNs);
        void onBitrateChanged(int bitrate);
        void onPacketLoss(int lostPackets, int totalPackets);
        void onError(String error);
    }

    public OpusAudioEncoder(Context context, PeerConnectionFactory peerConnectionFactory) {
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

        Log.i(TAG, String.format("Buffer sizes - Input: %d, Output: %d", inputBufferSize, outputBufferSize));
    }

    public void setListener(AudioEncoderListener listener) {
        this.listener = listener;
    }

    public void setBitrate(int bitrate) {
        if (bitrate != currentBitrate) {
            currentBitrate = bitrate;
            Log.i(TAG, "Opus bitrate changed to: " + bitrate);

            if (nativeEncoder != null) {
                nativeEncoder.setBitrate(bitrate);
            }

            if (listener != null) {
                mainHandler.post(() -> listener.onBitrateChanged(bitrate));
            }
        }
    }

    public void setBandwidth(AudioBandwidth bandwidth) {
        if (bandwidth != currentBandwidth) {
            currentBandwidth = bandwidth;
            int targetBitrate;

            switch (bandwidth) {
                case NB: targetBitrate = BITRATE_NB; break;
                case MB: targetBitrate = BITRATE_MB; break;
                case WB: targetBitrate = BITRATE_WB; break;
                case SWB: targetBitrate = BITRATE_SWB; break;
                case FB: targetBitrate = BITRATE_FB; break;
                default: targetBitrate = BITRATE_WB;
            }

            setBitrate(targetBitrate);
            Log.i(TAG, "Audio bandwidth changed to: " + bandwidth.name);
        }
    }

    public void setApplication(int application) {
        if (application != currentApplication) {
            currentApplication = application;
            Log.i(TAG, "Opus application changed to: " + application);
        }
    }

    public void enableOpus(boolean enable) {
        isOpusEnabled.set(enable);
        Log.i(TAG, "Opus encoding " + (enable ? "enabled" : "disabled"));
    }

    public void initialize() {
        Log.i(TAG, "Initializing Opus Audio Encoder");

        try {
            audioSource = peerConnectionFactory.createAudioSource(new MediaConstraints());

            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    inputBufferSize * 2
            );

            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed");
                if (listener != null) {
                    mainHandler.post(() -> listener.onError("AudioRecord initialization failed"));
                }
                return;
            }

            nativeEncoder = new OpusEncoder(SAMPLE_RATE, CHANNELS, currentApplication, currentBitrate);
            nativeDecoder = new OpusDecoder(SAMPLE_RATE, CHANNELS);

            Log.i(TAG, "Opus Audio Encoder initialized successfully");

        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize Opus Audio Encoder", e);
            if (listener != null) {
                mainHandler.post(() -> listener.onError("Initialization failed: " + e.getMessage()));
            }
        }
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
                    return;
                }

                isRecording.set(true);
                audioRecord.startRecording();

                Log.i(TAG, "Audio recording started");

                byte[] inputBuffer = new byte[inputBufferSize];
                ByteBuffer directBuffer = ByteBuffer.allocateDirect(FRAME_SIZE_SAMPLES * 2);

                while (isRecording.get()) {
                    int bytesRead = audioRecord.read(inputBuffer, 0, inputBuffer.length);

                    if (bytesRead > 0) {
                        processInputFrame(inputBuffer, bytesRead);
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

    private void processInputFrame(byte[] inputBuffer, int bytesRead) {
        if (!isOpusEnabled.get() || nativeEncoder == null) {
            return;
        }

        try {
            short[] pcmSamples = new short[bytesRead / 2];
            ByteBuffer.wrap(inputBuffer).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcmSamples);

            byte[] encoded = nativeEncoder.encode(pcmSamples, FRAME_SIZE_SAMPLES);

            if (encoded != null && encoded.length > 0) {
                encodedFrames.incrementAndGet();
                totalBytesEncoded.addAndGet(encoded.length);

                long timestampNs = System.nanoTime();
                if (listener != null) {
                    mainHandler.post(() -> listener.onEncodedFrame(encoded, timestampNs));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error encoding frame", e);
        }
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
            Log.i(TAG, String.format("Encoded frames: %d, Total bytes: %d",
                    encodedFrames.get(), totalBytesEncoded.get()));

        } catch (Exception e) {
            Log.e(TAG, "Error stopping recording", e);
        }
    }

    public void playDecodedFrame(byte[] encodedData, long timestampNs) {
        if (!isPlaying.get() || nativeDecoder == null) {
            return;
        }

        try {
            short[] decoded = nativeDecoder.decode(encodedData);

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

    public boolean isRecording() {
        return isRecording.get();
    }

    public boolean isPlaying() {
        return isPlaying.get();
    }

    public void release() {
        Log.i(TAG, "Releasing Opus Audio Encoder");

        stopRecording();
        stopPlayback();

        if (audioExecutor != null) {
            audioExecutor.shutdownNow();
            audioExecutor = null;
        }

        if (nativeEncoder != null) {
            nativeEncoder.close();
            nativeEncoder = null;
        }

        if (nativeDecoder != null) {
            nativeDecoder.close();
            nativeDecoder = null;
        }

        if (audioSource != null) {
            audioSource.dispose();
            audioSource = null;
        }

        Log.i(TAG, "Opus Audio Encoder released");
    }

    private static class OpusEncoder {
        private int sampleRate;
        private int channels;
        private int bitrate;
        private boolean initialized;

        public OpusEncoder(int sampleRate, int channels, int application, int bitrate) {
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.bitrate = bitrate;
            this.initialized = true;
            Log.i(TAG, String.format("OpusEncoder created (simulated): %dHz, %dch, %dbps",
                    sampleRate, channels, bitrate));
        }

        public void setBitrate(int bitrate) {
            this.bitrate = bitrate;
            Log.i(TAG, "Opus bitrate set to: " + bitrate);
        }

        public byte[] encode(short[] pcmSamples, int frameSize) {
            if (!initialized || pcmSamples == null) return null;

            byte[] encoded = new byte[pcmSamples.length * 2];
            ByteBuffer.wrap(encoded).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcmSamples);
            return encoded;
        }

        public void close() {
            initialized = false;
        }
    }

    private static class OpusDecoder {
        private int sampleRate;
        private int channels;
        private boolean initialized;

        public OpusDecoder(int sampleRate, int channels) {
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.initialized = true;
            Log.i(TAG, String.format("OpusDecoder created (simulated): %dHz, %dch", sampleRate, channels));
        }

        public short[] decode(byte[] encodedData) {
            if (!initialized || encodedData == null) return null;

            short[] decoded = new short[encodedData.length / 2];
            ByteBuffer.wrap(encodedData).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(decoded);
            return decoded;
        }

        public void close() {
            initialized = false;
        }
    }
}
