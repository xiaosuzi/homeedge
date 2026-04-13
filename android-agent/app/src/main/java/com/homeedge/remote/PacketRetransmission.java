package com.homeedge.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class PacketRetransmission {
    private static final String TAG = "PacketRetransmission";

    public static final int DEFAULT_RTX_TIMEOUT_MS = 100;
    public static final int DEFAULT_MAX_RETX_COUNT = 3;
    public static final int DEFAULT_RECOVERY_TIMEOUT_MS = 500;
    public static final int MAX_SEQ_GAP = 100;

    public static final int RTX_ENABLED = 1;
    public static final int RTX_DISABLED = 0;
    public static final int RTX_PENDING = 2;

    private final Map<Long, RetxPacket> pendingPackets = new HashMap<>();
    private final Deque<RetxRequest> requestQueue = new ArrayDeque<>();
    private final Deque<Long> ackedSeqNumbers = new ArrayDeque<>();

    private int rtxTimeoutMs = DEFAULT_RTX_TIMEOUT_MS;
    private int maxRetxCount = DEFAULT_MAX_RETX_COUNT;
    private int recoveryTimeoutMs = DEFAULT_RECOVERY_TIMEOUT_MS;

    private final AtomicBoolean isEnabled = new AtomicBoolean(true);
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    private final AtomicInteger packetsSent = new AtomicInteger(0);
    private final AtomicInteger packetsAcked = new AtomicInteger(0);
    private final AtomicInteger packetsRetransmitted = new AtomicInteger(0);
    private final AtomicInteger packetsRecovered = new AtomicInteger(0);
    private final AtomicInteger packetsFailed = new AtomicInteger(0);
    private final AtomicInteger duplicateAcks = new AtomicInteger(0);
    private final AtomicInteger nackCount = new AtomicInteger(0);

    private long lastNackTimeNs = 0;
    private int consecutiveNacks = 0;

    private final Handler mainHandler;
    private RetransmissionListener listener;
    private Runnable recoveryChecker;

    public interface RetransmissionListener {
        void onPacketSent(long sequenceNumber, int size);
        void onPacketAcked(long sequenceNumber, long rttMs);
        void onPacketRetransmitted(long sequenceNumber, int retxCount);
        void onPacketRecovered(long sequenceNumber);
        void onPacketFailed(long sequenceNumber);
        void onNackGenerated(long[] sequenceNumbers);
        void onRetransmissionStats(int pending, int acked, int retransmitted, int failed);
        void onRecoveryTimeout(long[] unackedSequences);
    }

    public PacketRetransmission() {
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void setListener(RetransmissionListener listener) {
        this.listener = listener;
    }

    public void setRtxTimeout(int timeoutMs) {
        rtxTimeoutMs = timeoutMs;
        Log.i(TAG, "RTX timeout set to: " + timeoutMs + "ms");
    }

    public void setMaxRetxCount(int maxCount) {
        maxRetxCount = maxCount;
        Log.i(TAG, "Max RTX count set to: " + maxCount);
    }

    public void setRecoveryTimeout(int timeoutMs) {
        recoveryTimeoutMs = timeoutMs;
        Log.i(TAG, "Recovery timeout set to: " + timeoutMs + "ms");
    }

    public void enable(boolean enable) {
        isEnabled.set(enable);
        Log.i(TAG, "Packet retransmission " + (enable ? "enabled" : "disabled"));
    }

    public void start() {
        if (isRunning.get()) {
            return;
        }

        isRunning.set(true);
        startRecoveryChecker();
        Log.i(TAG, "Packet retransmission started");
    }

    public void stop() {
        isRunning.set(false);

        if (recoveryChecker != null) {
            mainHandler.removeCallbacks(recoveryChecker);
        }

        synchronized (pendingPackets) {
            pendingPackets.clear();
        }

        requestQueue.clear();
        ackedSeqNumbers.clear();

        Log.i(TAG, "Packet retransmission stopped");
    }

    private void startRecoveryChecker() {
        recoveryChecker = new Runnable() {
            @Override
            public void run() {
                if (!isRunning.get()) {
                    return;
                }

                checkRecoveryTimeout();

                mainHandler.postDelayed(this, recoveryTimeoutMs);
            }
        };
        mainHandler.postDelayed(recoveryChecker, recoveryTimeoutMs);
    }

    public long[] sendPacket(long sequenceNumber, ByteBuffer data) {
        if (!isEnabled.get()) {
            return null;
        }

        packetsSent.incrementAndGet();

        RetxPacket packet = new RetxPacket(
                sequenceNumber,
                data,
                System.nanoTime(),
                RTX_PENDING,
                0
        );

        synchronized (pendingPackets) {
            pendingPackets.put(sequenceNumber, packet);
        }

        if (listener != null) {
            listener.onPacketSent(sequenceNumber, data.remaining());
        }

        scheduleRetransmission(sequenceNumber);

        return new long[]{sequenceNumber};
    }

    private void scheduleRetransmission(final long sequenceNumber) {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isRunning.get()) {
                    return;
                }

                RetxPacket packet;
                synchronized (pendingPackets) {
                    packet = pendingPackets.get(sequenceNumber);
                }

                if (packet == null) {
                    return;
                }

                if (packet.status == RTX_DISABLED) {
                    return;
                }

                if (packet.retxCount >= maxRetxCount) {
                    handlePacketFailed(sequenceNumber);
                    return;
                }

                retransmitPacket(sequenceNumber);
            }
        }, rtxTimeoutMs);
    }

    private void retransmitPacket(long sequenceNumber) {
        RetxPacket packet;
        synchronized (pendingPackets) {
            packet = pendingPackets.get(sequenceNumber);
        }

        if (packet == null) {
            return;
        }

        packet.retxCount++;
        packet.lastRtxTimeNs = System.nanoTime();

        packetsRetransmitted.incrementAndGet();

        Log.d(TAG, String.format("Retransmitting seq=%d (attempt %d/%d)",
                sequenceNumber, packet.retxCount, maxRetxCount));

        if (listener != null) {
            listener.onPacketRetransmitted(sequenceNumber, packet.retxCount);
        }

        scheduleRetransmission(sequenceNumber);
    }

    public void onPacketAcked(long sequenceNumber) {
        RetxPacket packet;
        synchronized (pendingPackets) {
            packet = pendingPackets.remove(sequenceNumber);
        }

        if (packet == null) {
            duplicateAcks.incrementAndGet();
            Log.w(TAG, "Duplicate ACK for seq: " + sequenceNumber);
            return;
        }

        long rttNs = System.nanoTime() - packet.sendTimeNs;
        long rttMs = rttNs / 1_000_000;

        packetsAcked.incrementAndGet();

        if (listener != null) {
            listener.onPacketAcked(sequenceNumber, rttMs);
        }

        updateRtxTimeout(rttMs);

        ackedSeqNumbers.addLast(sequenceNumber);
        if (ackedSeqNumbers.size() > 50) {
            ackedSeqNumbers.removeFirst();
        }
    }

    public void onAckSequence(long[] sequenceNumbers) {
        for (long seq : sequenceNumbers) {
            onPacketAcked(seq);
        }
    }

    public long[] generateNack(long[] receivedSeqNumbers) {
        if (!isEnabled.get() || receivedSeqNumbers.length == 0) {
            return new long[0];
        }

        long[] nackList = new long[receivedSeqNumbers.length];
        int nackCount = 0;

        synchronized (pendingPackets) {
            for (Map.Entry<Long, RetxPacket> entry : pendingPackets.entrySet()) {
                long pendingSeq = entry.getKey();
                RetxPacket packet = entry.getValue();

                if (packet.status == RTX_DISABLED || packet.retxCount >= maxRetxCount) {
                    continue;
                }

                boolean found = false;
                for (long seq : receivedSeqNumbers) {
                    if (seq == pendingSeq) {
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    if (nackCount < nackList.length) {
                        nackList[nackCount++] = pendingSeq;
                    }
                }
            }
        }

        if (nackCount > 0) {
            this.nackCount.addAndGet(nackCount);
            lastNackTimeNs = System.nanoTime();
            consecutiveNacks++;

            long[] result = new long[nackCount];
            System.arraycopy(nackList, 0, result, 0, nackCount);

            Log.d(TAG, "Generated NACK for " + nackCount + " packets");

            if (listener != null) {
                listener.onNackGenerated(result);
            }

            return result;
        }

        return new long[0];
    }

    public long[] detectMissingPackets(long lastSeq, long currentSeq) {
        if (lastSeq < 0 || currentSeq <= lastSeq) {
            return new long[0];
        }

        long gap = (currentSeq - lastSeq - 1) & 0xFFFF;

        if (gap > MAX_SEQ_GAP || gap < 0) {
            return new long[0];
        }

        long[] missing = new long[(int) gap];
        for (int i = 0; i < gap; i++) {
            missing[i] = (lastSeq + 1 + i) & 0xFFFF;
        }

        return missing;
    }

    private void handlePacketFailed(long sequenceNumber) {
        RetxPacket packet;
        synchronized (pendingPackets) {
            packet = pendingPackets.remove(sequenceNumber);
        }

        if (packet != null) {
            packetsFailed.incrementAndGet();

            Log.e(TAG, String.format("Packet failed after %d retransmissions: seq=%d",
                    packet.retxCount, sequenceNumber));

            if (listener != null) {
                listener.onPacketFailed(sequenceNumber);
            }
        }
    }

    private void checkRecoveryTimeout() {
        long nowNs = System.nanoTime();
        long timeoutNs = (long) recoveryTimeoutMs * 1_000_000;

        long[] unackedSequences;

        synchronized (pendingPackets) {
            unackedSequences = pendingPackets.keySet().stream()
                    .mapToLong(Long::longValue)
                    .toArray();
        }

        if (unackedSequences.length > 0) {
            boolean hasTimedOut = false;

            synchronized (pendingPackets) {
                for (Map.Entry<Long, RetxPacket> entry : pendingPackets.entrySet()) {
                    RetxPacket packet = entry.getValue();
                    if (packet.status != RTX_DISABLED && packet.retxCount >= maxRetxCount) {
                        if (nowNs - packet.lastRtxTimeNs > timeoutNs) {
                            hasTimedOut = true;
                            break;
                        }
                    }
                }
            }

            if (hasTimedOut) {
                Log.w(TAG, "Recovery timeout for " + unackedSequences.length + " packets");

                if (listener != null) {
                    listener.onRecoveryTimeout(unackedSequences);
                }
            }
        }

        if (listener != null) {
            listener.onRetransmissionStats(
                    pendingPackets.size(),
                    packetsAcked.get(),
                    packetsRetransmitted.get(),
                    packetsFailed.get()
            );
        }
    }

    private void updateRtxTimeout(long rttMs) {
        long newTimeout = rttMs * 2;
        if (newTimeout != rtxTimeoutMs && newTimeout >= 50 && newTimeout <= 500) {
            rtxTimeoutMs = (int) newTimeout;
            Log.d(TAG, "RTX timeout adjusted to: " + rtxTimeoutMs + "ms");
        }
    }

    public void disableRetransmissionFor(long sequenceNumber) {
        synchronized (pendingPackets) {
            RetxPacket packet = pendingPackets.get(sequenceNumber);
            if (packet != null) {
                packet.status = RTX_DISABLED;
                Log.d(TAG, "Retransmission disabled for seq: " + sequenceNumber);
            }
        }
    }

    public void flush() {
        synchronized (pendingPackets) {
            pendingPackets.clear();
        }
        requestQueue.clear();
        ackedSeqNumbers.clear();
        Log.i(TAG, "Retransmission buffer flushed");
    }

    public RetransmissionStats getStats() {
        float successRate = 0;
        int totalAttempts = packetsAcked.get() + packetsFailed.get();
        if (totalAttempts > 0) {
            successRate = (float) packetsAcked.get() / totalAttempts * 100;
        }

        float retxRate = 0;
        if (packetsSent.get() > 0) {
            retxRate = (float) packetsRetransmitted.get() / packetsSent.get() * 100;
        }

        return new RetransmissionStats(
                packetsSent.get(),
                packetsAcked.get(),
                packetsRetransmitted.get(),
                packetsFailed.get(),
                duplicateAcks.get(),
                nackCount.get(),
                pendingPackets.size(),
                successRate,
                retxRate,
                rtxTimeoutMs
        );
    }

    public int getPendingCount() {
        return pendingPackets.size();
    }

    public boolean isRunning() {
        return isRunning.get();
    }

    public boolean isEnabled() {
        return isEnabled.get();
    }

    public long[] getPendingSequences() {
        synchronized (pendingPackets) {
            return pendingPackets.keySet().stream()
                    .mapToLong(Long::longValue)
                    .toArray();
        }
    }

    private static class RetxPacket {
        final long sequenceNumber;
        final ByteBuffer data;
        final long sendTimeNs;
        int status;
        int retxCount;
        long lastRtxTimeNs;

        RetxPacket(long sequenceNumber, ByteBuffer data, long sendTimeNs, int status, int retxCount) {
            this.sequenceNumber = sequenceNumber;
            this.data = data;
            this.sendTimeNs = sendTimeNs;
            this.status = status;
            this.retxCount = retxCount;
            this.lastRtxTimeNs = sendTimeNs;
        }
    }

    private static class RetxRequest {
        final long sequenceNumber;
        final long requestTimeNs;

        RetxRequest(long sequenceNumber, long requestTimeNs) {
            this.sequenceNumber = sequenceNumber;
            this.requestTimeNs = requestTimeNs;
        }
    }

    public static class RetransmissionStats {
        public final int packetsSent;
        public final int packetsAcked;
        public final int packetsRetransmitted;
        public final int packetsFailed;
        public final int duplicateAcks;
        public final int nackCount;
        public final int pendingCount;
        public final float successRate;
        public final float retxRate;
        public final int currentTimeoutMs;

        public RetransmissionStats(int packetsSent, int packetsAcked, int packetsRetransmitted,
                                   int packetsFailed, int duplicateAcks, int nackCount,
                                   int pendingCount, float successRate, float retxRate,
                                   int currentTimeoutMs) {
            this.packetsSent = packetsSent;
            this.packetsAcked = packetsAcked;
            this.packetsRetransmitted = packetsRetransmitted;
            this.packetsFailed = packetsFailed;
            this.duplicateAcks = duplicateAcks;
            this.nackCount = nackCount;
            this.pendingCount = pendingCount;
            this.successRate = successRate;
            this.retxRate = retxRate;
            this.currentTimeoutMs = currentTimeoutMs;
        }
    }
}
