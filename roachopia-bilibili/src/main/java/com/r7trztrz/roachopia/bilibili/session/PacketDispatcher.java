package com.r7trztrz.roachopia.bilibili.session;

import com.r7trztrz.roachopia.bilibili.event.BilibiliCommand;
import com.r7trztrz.roachopia.bilibili.event.CommandDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.protocol.PacketDecodeException;
import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.transport.TransportListener;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.PROTOCOL;

/**
 * Decodes one complete message on the client's network worker, then routes
 * validated packets in wire order on the transport's serial dispatcher.
 * Create a new instance for each attempt. Both executors belong to the caller.
 *
 * @author Simon Tian
 */
public final class PacketDispatcher implements TransportListener {
    private static final int MAX_CONSECUTIVE_ERRORS = 3;

    private final Executor network;
    private final Executor dispatcher;
    private final PacketListener listener;
    private CompletableFuture<Void> pending;
    private boolean stopped;
    private int consecutiveErrors;
    private long decodeFailures;
    private long decodedPackets;
    private long peakExpandedBytes;
    private long unknownPackets;

    public PacketDispatcher(Executor network, Executor dispatcher, PacketListener listener) {
        this.network = Objects.requireNonNull(network);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.listener = Objects.requireNonNull(listener);
    }

    @Override
    public void onOpen() {
        if (!stopped) listener.onOpen();
    }

    @Override
    public CompletionStage<Void> onMessage(byte[] message) {
        if (stopped || pending != null) {
            throw new IllegalStateException("No receive demand");
        }
        var result = new CompletableFuture<Void>();
        pending = result;
        try {
            Instant receivedAt = Instant.now();
            network.execute(() -> decode(message, receivedAt, result));
        } catch (RejectedExecutionException unavailable) {
            pending = null;
            result.completeExceptionally(new LiveConnectionException(Reason.NETWORK));
        }
        return result.minimalCompletionStage();
    }

    private void decode(byte[] message, Instant receivedAt, CompletableFuture<Void> result) {
        if (result.isDone()) return;
        Runnable next;
        try {
            var decoded = PacketDecoder.decodeMeasured(message);
            // Preserve packet positions so an acknowledgement can change membership mid-batch.
            var commands = new BilibiliCommand[decoded.packets().size()];
            for (int i = 0; i < commands.length; i++) {
                if (result.isDone()) return;
                var packet = decoded.packets().get(i);
                if (packet.operation() == PacketOperation.MESSAGE) {
                    commands[i] = CommandDecoder.decode(packet, receivedAt);
                }
            }
            next = () -> {
                if (stopped) return;
                peakExpandedBytes = Math.max(peakExpandedBytes, decoded.expandedBytes());
                deliver(result, decoded.packets(), commands);
            };
        } catch (PacketDecodeException malformed) {
            next = () -> discard(result);
        } catch (RuntimeException unexpected) {
            result.completeExceptionally(new LiveConnectionException(PROTOCOL));
            return;
        }

        // Closing the owner can race both successful and malformed decode results.
        if (result.isDone()) return;
        try {
            dispatcher.execute(next);
        } catch (RejectedExecutionException shutdown) {
            result.cancel(false);
        }
    }

    private void discard(CompletableFuture<Void> result) {
        if (stopped) return;
        pending = null;
        decodeFailures++;
        if (++consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
            // The transport owns termination and emits the single failure notification.
            result.completeExceptionally(new LiveConnectionException(PROTOCOL));
        } else {
            result.complete(null);
        }
    }

    private void deliver(CompletableFuture<Void> result, List<Packet> packets, BilibiliCommand[] commands) {
        if (stopped) return;
        consecutiveErrors = 0;
        decodedPackets += packets.size();
        try {
            for (int i = 0; i < packets.size(); i++) {
                Packet packet = packets.get(i);
                if (stopped) return;
                switch (packet.operation()) {
                    case AUTH_REPLY -> {
                        if (!listener.isJoined()) listener.onAuthReply(packet);
                    }
                    case HEARTBEAT_REPLY -> {
                        if (listener.isJoined()) listener.onHeartbeatReply(packet);
                    }
                    case MESSAGE -> {
                        if (listener.isJoined()) listener.onBusinessMessage(commands[i]);
                    }
                    case UNKNOWN -> unknownPackets++;
                    case AUTH, HEARTBEAT -> {
                        // Outbound operations cannot advance the inbound session.
                    }
                }
            }
            pending = null;
            result.complete(null);
        } catch (LiveConnectionException rejected) {
            pending = null;
            result.completeExceptionally(rejected);
        } catch (RuntimeException invalid) {
            pending = null;
            result.completeExceptionally(new LiveConnectionException(PROTOCOL));
        }
    }

    @Override
    public void onLocalClose() {
        stop();
    }

    @Override
    public void onClosed(int statusCode) {
        if (stopped) return;
        stop();
        listener.onClosed(statusCode);
    }

    @Override
    public void onFailure(Reason reason) {
        if (stopped) return;
        stop();
        listener.onFailure(reason);
    }

    private void stop() {
        stopped = true;
        if (pending != null) {
            pending.cancel(false);
            pending = null;
        }
    }

    /** Read these per-attempt counters on the serial dispatcher. */
    public long decodeFailures() {
        return decodeFailures;
    }

    public long decodedPackets() {
        return decodedPackets;
    }

    public long peakExpandedBytes() {
        return peakExpandedBytes;
    }

    public long unknownPackets() {
        return unknownPackets;
    }
}
