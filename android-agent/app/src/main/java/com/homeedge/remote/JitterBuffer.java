package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class JitterBuffer {
    private static final String TAG = "JitterBuffer";

    public static final int DEFAULT_TARGET_LATENCY_MS = 100;
    public static final int MIN_BUFFER_SIZE_MS = 20;
    public static final int MAX_BUFFER_SIZE_MS = 500;
    public static final int MAX_PACKET_DELAY_MS = 200;

    public static final int HISTORY_SIZE = 100;

    private final Deque<JitterPacket> buffer = new ArrayDeque<>();
    private final Deque<Long> arrivalTimes = new ArrayDeque<>();

    private int targetLatencyMs = DEFAULT_TARGET_LATENCY_MS;
    private int currentLatencyMs = 0;

    private long lastPlayoutTimeNs = 0;
    private long playoutStartTimeNs = 0;

    private final AtomicBoolean isEnabled = new AtomicBoolean(true);
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    private final AtomicInteger packetsReceived = new AtomicInteger(0);
    private final AtomicInteger packetsPlayed = new AtomicInteger(0);
    private final AtomicInteger packetsDropped = new AtomicInteger(0);
    private final AtomicInteger packetsReordered = new AtomicInteger(0);

    private final AtomicLong totalLatencyAccumulator = new AtomicLong(0);
    private final AtomicLong latencySampleCount = new AtomicLong(0);

    private int consecutiveLatePackets = 0;
    private int consecutiveEarlyPackets = 0;

    private long lastSequenceNumber = -1;
    private int expectedSequenceNumber = 0;

    private final Handler mainHandler;
    private PlayoutListener listener;

    public interface PlayoutListener {
        void onPacketPlayout(ByteBuffer packet, long timestampNs);
        void onBufferStatus(int currentLatencyMs, int bufferSize);
        void onPacketDropped(long timestampNs);
        void onBufferUnderrun();
        void onJitterStats(float jitterMs, float packetDelayMs);
    }

    public JitterBuffer() {
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void setListener(PlayoutListener listener) {
        this.listener = listener;
    }

    public void setTargetLatency(int latencyMs) {
        if (latencyMs < MIN_BUFFER_SIZE_MS) {
            latencyMs = MIN_BUFFER_SIZE_MS;
        } else if (latencyMs > MAX_BUFFER_SIZE_MS) {
            latencyMs = MAX_BUFFER_SIZE_MS;
        }
        targetLatencyMs = latencyMs;
        currentLatencyMs = latencyMs;
        Log.i(TAG, "Target latency set to: " + latencyMs + "ms");
    }

    public void enable(boolean enable) {
        isEnabled.set(enable);
        Log.i(TAG, "Jitter buffer " + (enable ? "enabled" : "disabled"));
    }

    public void addPacket(long timestampNs, long sequenceNumber, ByteBuffer data) {
        if (!isEnabled.get()) {
            if (listener != null) {
                listener.onPacketPlayout(data, timestampNs);
            }
            return;
        }

        packetsReceived.incrementAndGet();
        long arrivalTimeNs = System.nanoTime();

        if (lastSequenceNumber >= 0) {
            long expected = (lastSequenceNumber + 1) & 0xFFFF;
            if (sequenceNumber != expected) {
                if (isSequenceNumberAfter(sequenceNumber, lastSequenceNumber)) {
                    packetsReordered.incrementAndGet();
                    Log.w(TAG, String.format("Packet reordering detected: seq=%d, expected=%d",
                            sequenceNumber, expected));
                } else {
                    int lost = (int) ((sequenceNumber - lastSequenceNumber + 0x10000) & 0xFFFF);
                    if (lost > 1 && lost < 100) {
                        packetsDropped.addAndGet(lost - 1);
                        Log.w(TAG, "Packet loss detected: " + (lost - 1) + " packets");
                    }
                }
            }
        }
        lastSequenceNumber = sequenceNumber;

        JitterPacket packet = new JitterPacket(timestampNs, sequenceNumber, data, arrivalTimeNs);
        synchronized (buffer) {
            insertPacketSorted(packet);
        }

        arrivalTimes.addLast(arrivalTimeNs);
        if (arrivalTimes.size() > HISTORY_SIZE) {
            arrivalTimes.removeFirst();
        }

        calculateLatency();
        adjustBuffer();
    }

    private void insertPacketSorted(JitterPacket packet) {
        Iterator<JitterPacket> iterator = buffer.iterator();
        int index = 0;
        while (iterator.hasNext()) {
            JitterPacket existing = iterator.next();
            if (isSequenceNumberAfter(packet.sequenceNumber, existing.sequenceNumber)) {
                break;
            }
            index++;
        }

        if (index == buffer.size()) {
            buffer.addLast(packet);
        } else {
            buffer.addFirst(packet);
            for (int i = 0; i < index; i++) {
                buffer.addLast(buffer.removeFirst());
            }
        }
    }

    private boolean isSequenceNumberAfter(long seq1, long seq2) {
        return ((seq1 - seq2) & 0xFFFF) < 0x8000;
    }

    private void calculateLatency() {
        if (buffer.isEmpty()) {
            currentLatencyMs = 0;
            return;
        }

        long nowNs = System.nanoTime();
        JitterPacket oldest = buffer.peekFirst();
        long oldestTimestamp = oldest.timestampNs;

        long latencyNs = nowNs - oldestTimestamp;
        currentLatencyMs = (int) (latencyNs / 1_000_000);

        totalLatencyAccumulator.addAndGet(currentLatencyMs);
        latencySampleCount.incrementAndGet();
    }

    private void adjustBuffer() {
        if (currentLatencyMs == 0) return;

        int targetPackets = (targetLatencyMs * 50) / 1000;
        int currentPackets = buffer.size();

        if (currentPackets > targetPackets * 2 && consecutiveEarlyPackets > 5) {
            JitterPacket removed = buffer.pollFirst();
            if (removed != null) {
                packetsDropped.incrementAndGet();
                consecutiveEarlyPackets = 0;
                Log.d(TAG, "Buffer shrinking: removed early packet");
            }
        }

        else if (currentPackets < targetPackets / 2 && consecutiveLatePackets > 3) {
            consecutiveLatePackets = 0;
            Log.w(TAG, "Buffer expanding: underrun risk");
            if (listener != null) {
                listener.onBufferUnderrun();
            }
        }
    }

    public ByteBuffer getNextPacket() {
        if (!isEnabled.get() || buffer.isEmpty()) {
            return null;
        }

        long nowNs = System.nanoTime();

        if (playoutStartTimeNs == 0) {
            playoutStartTimeNs = nowNs;
        }

        if (lastPlayoutTimeNs == 0) {
            lastPlayoutTimeNs = nowNs;
        }

        JitterPacket packet = buffer.peekFirst();
        if (packet == null) {
            return null;
        }

        long expectedPlayTimeNs = playoutStartTimeNs +
                (long) (packetsPlayed.get() * 20 * 1_000_000);

        long delayNs = nowNs - expectedPlayTimeNs;

        if (delayNs < -5_000_000) {
            consecutiveEarlyPackets++;
            consecutiveLatePackets = 0;
            return null;
        }

        if (delayNs > MAX_PACKET_DELAY_MS * 1_000_000) {
            consecutiveLatePackets++;
            consecutiveEarlyPackets = 0;

            buffer.pollFirst();
            packetsDropped.incrementAndGet();

            if (listener != null) {
                listener.onPacketDropped(packet.timestampNs);
            }

            Log.w(TAG, String.format("Late packet dropped: delay=%dms", delayNs / 1_000_000));
            return getNextPacket();
        }

        consecutiveEarlyPackets = 0;
        consecutiveLatePackets = 0;

        buffer.pollFirst();
        lastPlayoutTimeNs = nowNs;
        packetsPlayed.incrementAndGet();

        if (listener != null) {
            listener.onPacketPlayout(packet.data, packet.timestampNs);
            listener.onBufferStatus(currentLatencyMs, buffer.size());
        }

        return packet.data;
    }

    public void reset() {
        synchronized (buffer) {
            buffer.clear();
        }
        arrivalTimes.clear();

        lastPlayoutTimeNs = 0;
        playoutStartTimeNs = 0;
        lastSequenceNumber = -1;
        expectedSequenceNumber = 0;

        packetsReceived.set(0);
        packetsPlayed.set(0);
        packetsDropped.set(0);
        packetsReordered.set(0);

        consecutiveLatePackets = 0;
        consecutiveEarlyPackets = 0;

        currentLatencyMs = targetLatencyMs;

        Log.i(TAG, "Jitter buffer reset");
    }

    public JitterStats getStats() {
        float avgLatency = 0;
        if (latencySampleCount.get() > 0) {
            avgLatency = totalLatencyAccumulator.get() / (float) latencySampleCount.get();
        }

        float packetLossRate = 0;
        if (packetsReceived.get() > 0) {
            packetLossRate = (float) packetsDropped.get() / packetsReceived.get() * 100;
        }

        float reorderRate = 0;
        if (packetsReceived.get() > 0) {
            reorderRate = (float) packetsReordered.get() / packetsReceived.get() * 100;
        }

        return new JitterStats(
                avgLatency,
                packetLossRate,
                reorderRate,
                packetsReceived.get(),
                packetsPlayed.get(),
                packetsDropped.get(),
                packetsReordered.get()
        );
    }

    public void enableRunning(boolean running) {
        isRunning.set(running);
    }

    public int getCurrentLatencyMs() {
        return currentLatencyMs;
    }

    public int getBufferSize() {
        return buffer.size();
    }

    public boolean isEmpty() {
        return buffer.isEmpty();
    }

    public int getTargetLatencyMs() {
        return targetLatencyMs;
    }

    private static class JitterPacket {
        final long timestampNs;
        final long sequenceNumber;
        final ByteBuffer data;
        final long arrivalTimeNs;

        JitterPacket(long timestampNs, long sequenceNumber, ByteBuffer data, long arrivalTimeNs) {
            this.timestampNs = timestampNs;
            this.sequenceNumber = sequenceNumber;
            this.data = data;
            this.arrivalTimeNs = arrivalTimeNs;
        }
    }

    public static class JitterStats {
        public final float avgLatencyMs;
        public final float packetLossRate;
        public final float reorderRate;
        public final int packetsReceived;
        public final int packetsPlayed;
        public final int packetsDropped;
        public final int packetsReordered;

        public JitterStats(float avgLatencyMs, float packetLossRate, float reorderRate,
                          int packetsReceived, int packetsPlayed, int packetsDropped, int packetsReordered) {
            this.avgLatencyMs = avgLatencyMs;
            this.packetLossRate = packetLossRate;
            this.reorderRate = reorderRate;
            this.packetsReceived = packetsReceived;
            this.packetsPlayed = packetsPlayed;
            this.packetsDropped = packetsDropped;
            this.packetsReordered = packetsReordered;
        }
    }
}
