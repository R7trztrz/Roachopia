package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.event.BilibiliCommand;
import com.r7trztrz.roachopia.bilibili.event.CommandDispatcher;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;
import com.r7trztrz.roachopia.bilibili.session.PacketDispatcher;
import com.r7trztrz.roachopia.bilibili.session.PacketListener;
import com.r7trztrz.roachopia.bilibili.transport.WebSocketTransport;
import com.r7trztrz.roachopia.core.live.ConnectionPhase;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Traffic;
import com.r7trztrz.roachopia.core.live.LiveSession;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static java.util.concurrent.TimeUnit.NANOSECONDS;

/**
 * Owns one socket and its acknowledgement deadline on the client's serial
 * dispatcher. The session owner invalidates the attempt before local close.
 *
 * @author Simon Tian
 */
final class RoomConnection implements PacketListener, AutoCloseable {
    private static final Duration ACK_TIMEOUT = Duration.ofSeconds(10);
    private final LiveSession.Attempt attempt;
    private final Runnable joined;
    private final Consumer<LiveConnectionException.Reason> failure;
    private final ScheduledExecutorService dispatcher;
    private final CommandDispatcher commands;
    private Consumer<BilibiliCommand> route;
    private final PacketDispatcher packets;
    private final WebSocketTransport transport;
    private final LongSupplier clock;
    private final Duration timeout;
    private RoomInfo room;
    private Supplier<byte[]> request;
    private ScheduledFuture<?> timer;
    private Deadline deadline;
    private CompletionStage<Void> joinWrite;
    private HeartbeatMonitor heartbeat;
    private boolean closed;
    private boolean rejected;

    boolean rejectedJoin() { return rejected; }
    private long businessPackets;

    RoomConnection(LiveSession.Attempt attempt, HttpClient http, Executor worker,
                   ScheduledExecutorService dispatcher) {
        this(attempt, http, worker, dispatcher, ACK_TIMEOUT, System::nanoTime);
    }

    RoomConnection(LiveSession.Attempt attempt, HttpClient http, Executor worker,
                   ScheduledExecutorService dispatcher, Duration timeout, LongSupplier clock) {
        this(attempt, http, worker, dispatcher, timeout, clock, new CommandDispatcher(dispatcher), () -> {}, attempt::fail);
    }

    RoomConnection(LiveSession.Attempt attempt, HttpClient http, Executor worker,
                   ScheduledExecutorService dispatcher, CommandDispatcher commands, Runnable joined,
                   Consumer<LiveConnectionException.Reason> failure) {
        this(attempt, http, worker, dispatcher, ACK_TIMEOUT, System::nanoTime, commands, joined, failure);
    }

    private RoomConnection(LiveSession.Attempt attempt, HttpClient http, Executor worker,
                           ScheduledExecutorService dispatcher, Duration timeout, LongSupplier clock,
                           CommandDispatcher commands, Runnable joined, Consumer<LiveConnectionException.Reason> failure) {
        this.commands = commands;
        this.joined = joined;
        this.failure = failure;
        this.attempt = attempt;
        this.dispatcher = dispatcher;
        this.timeout = timeout;
        this.clock = clock;
        packets = new PacketDispatcher(worker, dispatcher, this);
        transport = new WebSocketTransport(http, dispatcher, packets);
    }

    void open(ConnectionPlan plan, AuthenticatedRoomAccess access) {
        open(plan, socket -> socket.open(plan.endpoint()), access);
    }

    void open(ConnectionPlan plan) {
        open(plan, socket -> socket.open(plan.endpoint()));
    }

    // The loopback fixture replaces only the socket destination.
    void open(ConnectionPlan plan, Consumer<WebSocketTransport> connect) {
        open(plan, connect, null);
    }

    void open(ConnectionPlan plan, Consumer<WebSocketTransport> connect, AuthenticatedRoomAccess access) {
        if (closed || room != null || !attempt.isConnecting()) {
            throw new IllegalStateException("Inactive or already started attempt");
        }
        room = plan.room();
        if (plan.identity() instanceof JoinIdentity.Authenticated) {
            if (access == null) throw new LiveConnectionException(LOGIN_REQUIRED);
            request = () -> access.joinPacket(plan);
        } else {
            request = () -> RoomHandshake.anonymous(plan);
        }
        attempt.phase(ConnectionPhase.OPENING_SOCKET);
        connect.accept(transport);
    }

    @Override
    public void onOpen() {
        if (!attempt.isConnecting()) {
            close();
            return;
        }
        attempt.phase(ConnectionPhase.WAITING_FOR_ACK);
        deadline = new Deadline(timeout, clock);
        timer = dispatcher.schedule(() -> onFailure(TIMEOUT), timeout.toNanos(), NANOSECONDS);
        // The transport reports asynchronous send failures through onFailure.
        try {
            joinWrite = transport.send(request.get());
        } catch (LiveConnectionException rejected) {
            onFailure(rejected.reason());
        } finally {
            request = null;
        }
    }

    @Override
    public void onAuthReply(Packet packet) {
        if (closed || !attempt.isConnecting()) return;
        try {
            RoomHandshake.verify(packet);
        } catch (LiveConnectionException failure) {
            rejected = failure.reason() == ACCESS_DENIED;
            throw failure;
        }
        // An overdue acknowledgement must lose even if the timer is still queued.
        deadline.remaining();
        timer.cancel(false);
        attempt.acknowledged(Long.toString(room.roomId()), room.status());
        if (!isJoined()) {
            close();
            return;
        }
        route = commands.bind(attempt);
        joined.run();
        heartbeat = new HeartbeatMonitor(clock);
        // The reply can reach the dispatcher before the send completion callback.
        joinWrite.thenRun(this::heartbeatTick);
    }

    private void heartbeatTick() {
        if (!isJoined()) return;
        try {
            heartbeat.sendIfDue(() -> transport.send(HeartbeatMonitor.request()));
            timer = dispatcher.schedule(this::heartbeatTick, heartbeat.nextDelayNanos(), NANOSECONDS);
        } catch (LiveConnectionException expired) {
            onFailure(expired.reason());
        } catch (RuntimeException sendFailed) {
            onFailure(NETWORK);
        }
    }

    @Override
    public boolean isJoined() {
        return !closed && attempt.isJoined();
    }

    @Override
    public void onHeartbeatReply(Packet packet) {
        if (isJoined() && heartbeat != null) heartbeat.accept(packet);
    }

    @Override
    public void onBusinessMessage(BilibiliCommand command) {
        if (!isJoined()) return;
        businessPackets++;
        route.accept(command);
    }

    @Override
    public void onClosed(int statusCode) {
        onFailure(switch (statusCode) {
            case 1008 -> ACCESS_DENIED;
            case 1002, 1003, 1007, 1009 -> PROTOCOL;
            default -> NETWORK;
        });
    }

    @Override
    public void onFailure(LiveConnectionException.Reason reason) {
        if (closed) return;
        close();
        failure.accept(reason);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (timer != null) timer.cancel(false);
        request = null;
        transport.close();
    }

    Traffic traffic() {
        return new Traffic(transport.receivedMessages(), transport.receivedBytes(),
                peakMessageBytes(), peakExpandedBytes(), packets.decodedPackets(), businessPackets,
                packets.unknownPackets(), decodeFailures(), heartbeatsSent(), heartbeatReplies());
    }

    Duration connectedFor() {
        return heartbeat == null ? Duration.ZERO : heartbeat.connectedFor();
    }

    Optional<Duration> sinceHeartbeatReply() {
        return heartbeat == null ? Optional.empty() : heartbeat.sinceReply();
    }

    long heartbeatsSent() {
        return heartbeat == null ? 0 : heartbeat.sent();
    }

    long heartbeatReplies() {
        return heartbeat == null ? 0 : heartbeat.replies();
    }

    long businessPackets() {
        return businessPackets;
    }

    long peakMessageBytes() {
        return transport.peakMessageBytes();
    }

    long peakExpandedBytes() {
        return packets.peakExpandedBytes();
    }

    long decodeFailures() {
        return packets.decodeFailures();
    }
}
