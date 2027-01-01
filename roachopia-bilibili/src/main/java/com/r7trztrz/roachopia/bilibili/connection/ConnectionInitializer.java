package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.AnonymousChannelRequests;
import com.r7trztrz.roachopia.bilibili.room.ChannelDiscovery;
import com.r7trztrz.roachopia.bilibili.room.ChannelEndpoint;
import com.r7trztrz.roachopia.bilibili.room.RoomDiscovery;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import com.r7trztrz.roachopia.core.live.ConnectionPhase;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveConnectionRequest;
import com.r7trztrz.roachopia.core.live.LiveSession;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;

/**
 * Coordinates one outstanding room lookup per client. All phase notifications and
 * result publication run on the serial dispatcher. The owner controls session
 * transitions, transport startup and retries; a plan never acknowledges a join.
 *
 * @author Simon Tian
 */
public final class ConnectionInitializer implements AutoCloseable {
    private final AuthenticatedRoomAccess access;
    private final RoomDiscovery rooms;
    private final ChannelDiscovery channels;
    private final Duration timeout;
    private final LongSupplier clock;
    private final ConnectionExecutors owned;
    private final ScheduledThreadPoolExecutor dispatcher;
    private final ThreadPoolExecutor network;
    private volatile InitializationTask active;
    private boolean closed;

    /** Prepare an anonymous connection without starting a WebSocket or logging in. */
    public static ConnectionInitializer anonymous() {
        var http = new BilibiliHttpClient();
        return new ConnectionInitializer(http, new AnonymousChannelRequests(http));
    }

    /** Use one transport for both lookups. The trusted adapter supplies a fresh authorized request. */
    public ConnectionInitializer(BilibiliHttpClient http, ChannelDiscovery.RequestFactory requests) {
        this(new RoomDiscovery(http), new ChannelDiscovery(http, requests));
    }

    public ConnectionInitializer(RoomDiscovery rooms, ChannelDiscovery channels) {
        this(rooms, channels, Deadline.DEFAULT, System::nanoTime);
    }

    ConnectionInitializer(RoomDiscovery rooms, ChannelDiscovery channels, Duration timeout, LongSupplier clock) {
        this(rooms, channels, timeout, clock, new ConnectionExecutors(), true);
    }

    ConnectionInitializer(RoomDiscovery rooms, ChannelDiscovery channels, ConnectionExecutors shared) {
        this(rooms, channels, Deadline.DEFAULT, System::nanoTime, shared, false);
    }

    private ConnectionInitializer(RoomDiscovery rooms, ChannelDiscovery channels, Duration timeout,
                                  LongSupplier clock, ConnectionExecutors threads, boolean standalone) {
        this(rooms, channels, timeout, clock, threads, standalone, null);
    }

    ConnectionInitializer(RoomDiscovery rooms, ChannelDiscovery channels, Duration timeout,
                          LongSupplier clock, ConnectionExecutors threads, boolean standalone,
                          AuthenticatedRoomAccess access) {
        this.access = access;
        owned = standalone ? threads : null;
        dispatcher = threads.dispatcher;
        network = threads.network;
        this.rooms = Objects.requireNonNull(rooms);
        this.channels = Objects.requireNonNull(channels);
        this.timeout = Objects.requireNonNull(timeout);
        this.clock = Objects.requireNonNull(clock);
    }

    /** Reuse the same serial dispatcher and idle network worker after HTTP preparation. */
    RoomConnection connection(LiveSession.Attempt attempt, HttpClient http) {
        return new RoomConnection(attempt, http, network, dispatcher);
    }

    /** Session commands must share the dispatch thread with initialization notifications. */
    public synchronized void dispatch(Runnable command) {
        if (closed) throw new IllegalStateException("Initializer closed");
        dispatcher.execute(command);
    }

    /** The caller must cancel the previous task before switching rooms. */
    public synchronized InitializationTask start(LiveConnectionRequest request, LiveSession.Attempt attempt,
                                                 int attemptIndex) {
        return start(request, attempt, attemptIndex, null);
    }

    synchronized InitializationTask start(LiveConnectionRequest request, LiveSession.Attempt attempt,
                                          int attemptIndex, ChannelEndpoint previous) {
        Objects.requireNonNull(request);
        Objects.requireNonNull(attempt);
        if (closed || active != null) throw new IllegalStateException("Initializer closed or busy");
        if (attemptIndex < 0) throw new IllegalArgumentException("Negative attempt index");
        var task = new InitializationTask(this, attempt, new Deadline(timeout, clock));
        active = task;
        task.timer = dispatcher.schedule(() -> finish(task, null, new LiveConnectionException(TIMEOUT)),
                timeout.toNanos(), TimeUnit.NANOSECONDS);
        dispatcher.execute(() -> begin(task, request, attemptIndex, previous));
        return task;
    }

    private void begin(InitializationTask task, LiveConnectionRequest request, int index,
                       ChannelEndpoint previous) {
        if (active != task) return;
        if (!task.attempt.isConnecting()) {
            cancel(task);
            return;
        }
        if (request.mode() == LiveConnectionRequest.Mode.AUTHENTICATED) {
            if (access == null) {
                finish(task, null, new LiveConnectionException(LOGIN_REQUIRED));
                return;
            }
            access.requireIdentity().whenComplete((identity, failure) -> post(task, () -> {
                if (failure != null) {
                    var cause = failure instanceof CompletionException
                            ? failure.getCause() : failure;
                    finish(task, null, cause instanceof LiveConnectionException reason ? reason
                            : new LiveConnectionException(LOGIN_UNVERIFIED));
                    return;
                }
                // The independent verification budget must not consume the HTTP initialization budget.
                synchronized (this) {
                    if (active != task) return;
                    task.timer.cancel(false);
                    task.deadline = new Deadline(timeout, clock);
                    task.timer = dispatcher.schedule(() -> finish(task, null, new LiveConnectionException(TIMEOUT)),
                            timeout.toNanos(), TimeUnit.NANOSECONDS);
                }
                resolve(task, request, index, previous, new JoinIdentity.Authenticated(identity));
            }));
            return;
        }
        resolve(task, request, index, previous, new JoinIdentity.Anonymous());
    }

    private void resolve(InitializationTask task, LiveConnectionRequest request, int index,
                         ChannelEndpoint previous, JoinIdentity identity) {
        submit(task, ConnectionPhase.RESOLVING_ROOM, () -> {
            var room = rooms.resolve(RoomReference.normalize(request.roomId()), remaining(task));
            return () -> {
                try {
                    if (identity instanceof JoinIdentity.Authenticated account) {
                        access.authorize(account.snapshot(), room);
                    }
                } catch (LiveConnectionException rejected) {
                    finish(task, null, rejected);
                    return;
                }
                submit(task, ConnectionPhase.PREPARING_CHANNEL, () -> {
                    var channel = identity instanceof JoinIdentity.Authenticated account
                            ? access.resolveChannel(account.snapshot(), room, () -> remaining(task))
                            : channels.resolve(room, () -> remaining(task));
                    var plan = new ConnectionPlan(room, channel, channel.endpointForAttempt(index, previous), identity);
                    return () -> finish(task, plan, null);
                });
            };
        });
    }

    private Duration remaining(InitializationTask task) {
        if (active != task || Thread.currentThread().isInterrupted()) throw new CancellationException();
        return task.deadline.remaining();
    }

    /**
     * One blocking network stage returning the continuation for the serial dispatcher.
     *
     * @author Simon Tian
     */
    @FunctionalInterface
    private interface Stage {
        Runnable run() throws BilibiliApiException, InterruptedException;
    }

    private void submit(InitializationTask task, ConnectionPhase phase, Stage stage) {
        if (active != task) return;
        if (!task.attempt.isConnecting()) {
            cancel(task);
            return;
        }
        try {
            task.deadline.remaining();
            task.attempt.phase(phase);
        } catch (LiveConnectionException expired) {
            finish(task, null, expired);
            return;
        } catch (RuntimeException listenerFailure) {
            finish(task, null, new LiveConnectionException(PROTOCOL));
            return;
        }
        synchronized (this) {
            if (active == task) {
                task.worker = network.submit(() -> runStage(task, stage));
            }
        }
    }

    private void runStage(InitializationTask task, Stage stage) {
        try {
            remaining(task);
            Runnable next = stage.run();
            remaining(task);
            post(task, next);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            cancel(task);
        } catch (CancellationException cancelled) {
            cancel(task);
        } catch (BilibiliApiException failure) {
            post(task, () -> finish(task, null, new LiveConnectionException(failure.reason())));
        } catch (LiveConnectionException failure) {
            post(task, () -> finish(task, null, failure));
        } catch (RuntimeException invalid) {
            post(task, () -> finish(task, null, new LiveConnectionException(PROTOCOL)));
        }
    }

    private synchronized void post(InitializationTask task, Runnable action) {
        if (active == task) {
            dispatcher.execute(() -> {
                if (active == task) action.run();
            });
        }
    }

    /** Claim the outcome exactly once, including when cancellation races a queued success. */
    private synchronized boolean claim(InitializationTask task, boolean interrupt) {
        if (active != task) return false;
        active = null;
        task.timer.cancel(false);
        if (interrupt && task.worker != null) {
            task.worker.cancel(true);
            network.purge();
        }
        return true;
    }

    private void finish(InitializationTask task, ConnectionPlan plan, LiveConnectionException failure) {
        if (!task.attempt.isConnecting()) {
            cancel(task);
            return;
        }
        try {
            task.deadline.remaining();
        } catch (LiveConnectionException expired) {
            failure = expired;
        }
        if (!claim(task, failure != null)) return;
        if (failure == null) {
            task.result.complete(plan);
        } else {
            task.result.completeExceptionally(failure);
        }
    }

    synchronized boolean cancel(InitializationTask task) {
        if (!claim(task, true)) return false;
        dispatcher.execute(() -> task.result.cancel(false));
        return true;
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        if (active != null) cancel(active);
        if (owned != null) owned.close();
    }
}
