package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.event.CommandDispatcher;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.AnonymousChannelRequests;
import com.r7trztrz.roachopia.bilibili.room.ChannelDiscovery;
import com.r7trztrz.roachopia.bilibili.room.ChannelEndpoint;
import com.r7trztrz.roachopia.bilibili.room.RoomDiscovery;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import static com.r7trztrz.roachopia.core.live.ConnectionState.*;
import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.PROTOCOL;

/**
 * Serial owner of a single logical room session and its disposable attempts.
 * Public commands only enqueue work. Every asynchronous result is scoped to
 * the attempt that produced it, including results delayed across a room switch.
 *
 * @author Simon Tian
 */
public final class ConnectionCoordinator implements AutoCloseable {
    private final ConnectionExecutors executors;
    private final ConnectionInitializer initializer;
    private final AuthenticatedRoomAccess access;
    private final HttpClient http = HttpClient.newHttpClient();
    private final BiConsumer<RoomConnection, ConnectionPlan> opener;
    private volatile LiveSession session;
    private LiveSession.Attempt current;
    private LiveConnectionRequest request;
    private InitializationTask initialization;
    private RoomConnection socket;
    private CommandDispatcher commands;
    private ReconnectPolicy policy;
    private ChannelEndpoint previous;
    private long canonicalRoom;
    private volatile long totalRetries;
    private LiveDiagnostics.Traffic completedTraffic = LiveDiagnostics.Traffic.EMPTY;
    private LiveDiagnostics disconnectedSnapshot;
    private ReconnectInfo pendingRetry;
    private LiveConnectionException.Reason lastFailure;
    private boolean exhausted;
    private ScheduledFuture<?> retryTimer;
    private volatile LiveSession.Attempt waiting;
    private CompletionStage<Void> shutdown;
    private boolean closed;
    private LoginJoinTracker loginJoins = new LoginJoinTracker(false);

    public synchronized CompletionStage<LoginConnectionDiagnostics> loginDiagnostics() {
        if (closed) return shutdown.thenApply(ignored -> loginJoins.snapshot());
        return CompletableFuture.supplyAsync(() -> loginJoins.snapshot(), executors.dispatcher).minimalCompletionStage();
    }

    public static ConnectionCoordinator anonymous() {
        return create(new ConnectionExecutors(), null);
    }

    /** Borrow the runtime dispatcher while retaining a separate connection worker. */
    public static ConnectionCoordinator shared(ScheduledThreadPoolExecutor dispatcher, AuthenticatedRoomAccess access) {
        return create(new ConnectionExecutors(Objects.requireNonNull(dispatcher)), Objects.requireNonNull(access));
    }

    private static ConnectionCoordinator create(ConnectionExecutors threads, AuthenticatedRoomAccess access) {
        var http = new BilibiliHttpClient();
        return new ConnectionCoordinator(new RoomDiscovery(http),
                new ChannelDiscovery(http, new AnonymousChannelRequests(http)),
                (socket, plan) -> socket.open(plan, access), threads, access);
    }

    ConnectionCoordinator(RoomDiscovery rooms, ChannelDiscovery channels,
                          BiConsumer<RoomConnection, ConnectionPlan> opener) {
        this(rooms, channels, opener, new ConnectionExecutors(), null);
    }

    ConnectionCoordinator(RoomDiscovery rooms, ChannelDiscovery channels,
                          BiConsumer<RoomConnection, ConnectionPlan> opener, ConnectionExecutors threads,
                          AuthenticatedRoomAccess access) {
        this.access = access;
        executors = threads;
        commands = new CommandDispatcher(threads.dispatcher);
        initializer = new ConnectionInitializer(rooms, channels, Deadline.DEFAULT, System::nanoTime, threads, false, access);
        this.opener = Objects.requireNonNull(opener);
    }

    public ConnectionState state() {
        var active = session;
        return active == null ? DISCONNECTED : active.state();
    }

    /** Serialize reads with packet delivery. No polling thread or per-packet snapshot allocation. */
    public synchronized CompletionStage<LiveDiagnostics> diagnostics() {
        if (closed) return shutdown.thenApply(ignored -> snapshot());
        return CompletableFuture.supplyAsync(this::snapshot, executors.dispatcher).minimalCompletionStage();
    }

    private LiveDiagnostics snapshot() {
        if (disconnectedSnapshot != null) return disconnectedSnapshot;
        var active = Optional.ofNullable(session);
        var phase = active.flatMap(LiveSession::phase)
                .filter(value -> value != ConnectionPhase.WAITING_TO_RETRY || pendingRetry != null);
        return new LiveDiagnostics(LivePlatform.BILIBILI, active.map(LiveSession::id), state(), phase,
                active.flatMap(LiveSession::roomId), active.flatMap(LiveSession::roomStatus),
                socket == null ? Duration.ZERO : socket.connectedFor(),
                socket == null ? Optional.empty() : socket.sinceHeartbeatReply(),
                socket == null ? completedTraffic : completedTraffic.plus(socket.traffic()),
                commands.snapshot(), commands.roomStatuses(active.map(LiveSession::roomSynchronizations).orElse(0L)),
                commands.gifts(), commands.blindBoxes(), commands.superChats(),
                commands.guards(), commands.interactiveGifts(), commands.revenue(), commands.reconciliation(),
                totalRetries, policy == null ? 0 : policy.consecutiveRetries(),
                Optional.ofNullable(pendingRetry), Optional.ofNullable(lastFailure), exhausted);
    }

    /** Count started retries only. A cancelled wait never increments this total. */
    public long totalRetries() {
        return totalRetries;
    }

    public synchronized CompletionStage<Void> connect(LiveConnectionRequest next, LiveClientListener listener) {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Client closed"));
        return CompletableFuture.supplyAsync(() -> {
            if (state() != DISCONNECTED && state() != FAILED) {
                throw new IllegalStateException("Already connecting or connected");
            }
            Objects.requireNonNull(listener);
            request = Objects.requireNonNull(next);
            loginJoins = new LoginJoinTracker(authenticated());
            disconnectedSnapshot = null;
            completedTraffic = LiveDiagnostics.Traffic.EMPTY;
            lastFailure = null;
            exhausted = false;
            commands = new CommandDispatcher(executors.dispatcher);
            policy = new ReconnectPolicy(System::nanoTime);
            previous = null;
            canonicalRoom = 0;
            totalRetries = 0;
            session = new LiveSession(LivePlatform.BILIBILI, listener);
            current = session.start();
            begin(current, 0);
            return session.firstJoin();
        }, executors.dispatcher).thenCompose(result -> result).minimalCompletionStage();
    }

    private void begin(LiveSession.Attempt attempt, int index) {
        loginJoins.begin();
        initialization = initializer.start(request, attempt, index, previous);
        initialization.result().whenCompleteAsync((plan, error) -> {
            if (attempt != current) return;
            initialization = null;
            if (error != null) {
                Throwable cause = error instanceof CompletionException ? error.getCause() : error;
                failed(attempt, cause instanceof LiveConnectionException failure ? failure.reason() : PROTOCOL);
                return;
            }
            try {
                if (canonicalRoom != 0 && canonicalRoom != plan.room().roomId()) {
                    failed(attempt, PROTOCOL);
                    return;
                }
                loginJoins.prepared(plan);
                canonicalRoom = plan.room().roomId();
                previous = plan.endpoint();
                socket = new RoomConnection(attempt, http, executors.network, executors.dispatcher, commands,
                        () -> joined(attempt), reason -> failed(attempt, reason));
                opener.accept(socket, plan);
            } catch (LiveConnectionException failure) {
                failed(attempt, failure.reason());
            } catch (RuntimeException invalid) {
                failed(attempt, PROTOCOL);
            }
        }, executors.dispatcher);
    }

    private void joined(LiveSession.Attempt attempt) {
        if (attempt != current) return;
        loginJoins.joined();
        policy.joined();
    }

    private void failed(LiveSession.Attempt attempt, LiveConnectionException.Reason reason) {
        if (attempt != current) return;
        lastFailure = reason;
        loginJoins.denied(reason);
        // A negative AUTH_REPLY is distinct from HTTP 403 or a policy close.
        if (authenticated() && socket != null && socket.rejectedJoin() && loginJoins.rejected()) {
            recoverRejectedJoin(attempt);
            return;
        }
        var reservation = policy.reserve(reason);
        if (reservation.isEmpty()) {
            current = null;
            releaseAttempt();
            commands.close();
            exhausted = policy.exhausted(reason);
            attempt.fail(reason, exhausted);
            return;
        }

        var info = reservation.orElseThrow();
        var next = attempt.retry().orElseThrow();
        current = next;
        releaseAttempt();
        pendingRetry = info;
        waiting = next;
        retryTimer = executors.dispatcher.schedule(() -> resume(next),
                info.delay().toNanos(), TimeUnit.NANOSECONDS);
        next.waitingToRetry(info);
    }

    private void recoverRejectedJoin(LiveSession.Attempt attempt) {
        var next = attempt.retry().orElseThrow();
        current = next;
        releaseAttempt();
        access.revalidate().whenCompleteAsync((ignored, error) -> {
            if (current != next) return;
            if (error != null) {
                var cause = error instanceof CompletionException ? error.getCause() : error;
                failed(next, cause instanceof LiveConnectionException failure ? failure.reason()
                        : LiveConnectionException.Reason.LOGIN_UNVERIFIED);
                return;
            }
            // Separate from the network retry budget. Never re-use the rejected token.
            totalRetries++;
            begin(next, policy.consecutiveRetries());
        }, executors.dispatcher);
    }

    /** Timer and manual retry compete for exactly one reserved attempt. */
    private boolean resume(LiveSession.Attempt expected) {
        if (expected == null || expected != waiting || expected != current) return false;
        waiting = null;
        pendingRetry = null;
        retryTimer.cancel(false);
        retryTimer = null;
        totalRetries++;
        begin(expected, policy.consecutiveRetries());
        return true;
    }

    public synchronized CompletionStage<Boolean> retryNow() {
        var expected = waiting;
        if (closed || expected == null) return CompletableFuture.completedStage(false);
        return CompletableFuture.supplyAsync(() -> resume(expected), executors.dispatcher).minimalCompletionStage();
    }

    private void releaseAttempt() {
        loginJoins.released();
        if (initialization != null) initialization.cancel();
        if (socket != null) {
            socket.close();
            completedTraffic = completedTraffic.plus(socket.traffic());
        }
        initialization = null;
        socket = null;
    }

    private boolean authenticated() {
        return request != null && request.mode() == LiveConnectionRequest.Mode.AUTHENTICATED;
    }

    /** Called by the login owner on the same dispatcher, including during a retry wait. */
    public void loginEnded(boolean expired) {
        if (!authenticated() || current == null) return;
        loginJoins.stopped();
        if (!expired) {
            stop();
            return;
        }
        clearRetry();
        failed(current, LiveConnectionException.Reason.LOGIN_EXPIRED);
    }

    private void clearRetry() {
        waiting = null;
        pendingRetry = null;
        if (retryTimer != null) retryTimer.cancel(false);
        retryTimer = null;
    }

    private void stop() {
        if (session == null) return;
        current = null;
        // All prior inputs have run on this dispatcher. Drain before invalidating membership.
        commands.close();
        session.beginDisconnect();
        clearRetry();
        releaseAttempt();
        session.disconnected();
        disconnectedSnapshot = snapshot();
        session = null;
        request = null;
    }

    public synchronized CompletionStage<Void> disconnect() {
        if (closed) return shutdown;
        return CompletableFuture.runAsync(this::stop, executors.dispatcher).minimalCompletionStage();
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        shutdown = CompletableFuture.runAsync(() -> {
            try {
                stop();
            } finally {
                initializer.close();
                executors.close();
            }
        }, executors.dispatcher).minimalCompletionStage();
    }
}
