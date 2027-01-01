package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.core.live.auth.SessionHealth.*;
import static com.r7trztrz.roachopia.core.live.auth.SessionValidationResult.*;
import static java.util.concurrent.TimeUnit.NANOSECONDS;

/**
 * Dispatcher-confined, single-flight monitor. Its caller owns both executors. Only the
 * checker runs on the worker. Wall time detects sleep while monotonic time bounds requests.
 *
 * @author Simon Tian
 */
public final class SessionMonitor implements AutoCloseable {
    /**
     * The adapter supplies account evidence, never a credential or provider response.
     *
     * @author Simon Tian
     */
    @FunctionalInterface
    public interface Checker {
        Reply check(Duration timeout) throws InterruptedException;
    }

    /**
     * A profile is available only for a positive identity check.
     *
     * @author Simon Tian
     */
    public record Reply(SessionValidationResult result, Optional<LoginIdentity> profile) {
        public Reply {
            if (result == null || (result == VALID) != profile.isPresent()) throw new IllegalArgumentException();
        }

        public static Reply success(LoginIdentity identity) { return new Reply(VALID, Optional.of(identity)); }
        public static Reply failure(SessionValidationResult reason) { return new Reply(reason, Optional.empty()); }
    }

    /**
     * Callbacks run on the same dispatcher that owns session transitions.
     *
     * @author Simon Tian
     */
    public interface Observer {
        void checking();
        void completed(Reply reply, boolean refreshProfile);
    }

    private final UUID id;
    private final ScheduledExecutorService serial;
    private final ExecutorService worker;
    private final Checker checker;
    private final Observer observer;
    private final Clock wall;
    private final LongSupplier nanos;
    private final Instant created;
    private final long createdTick;
    private SessionValidationPolicy policy;
    private SessionHealth health = HEALTHY;
    private Instant lastSuccess, next, started, retryAt;
    private long nextTick, startTick, retryTick;
    private Duration lastDuration;
    private SessionValidationResult lastFailure;
    private long manual, automatic, merged, failures, consecutive, retries;
    private long successes = 1;
    private int attempts;
    private boolean refresh, closed;
    private ScheduledFuture<?> alarm;
    private Future<?> request;
    private CompletableFuture<SessionValidationResult> round;

    public SessionMonitor(UUID id, ScheduledExecutorService serial, ExecutorService worker,
                          SessionValidationPolicy policy, Duration initialDuration, Checker checker, Observer observer) {
        this(id, serial, worker, policy, initialDuration, checker, observer, Clock.systemUTC(), System::nanoTime);
    }

    SessionMonitor(UUID id, ScheduledExecutorService serial, ExecutorService worker,
                   SessionValidationPolicy policy, Duration initialDuration, Checker checker, Observer observer,
                   Clock wall, LongSupplier nanos) {
        this.id = id;
        this.serial = serial;
        this.worker = worker;
        this.policy = policy;
        this.checker = checker;
        this.observer = observer;
        this.wall = wall;
        this.nanos = nanos;
        created = lastSuccess = wall.instant();
        createdTick = nanos.getAsLong();
        lastDuration = initialDuration;
        plan(policy.interval());
    }

    public SessionDiagnostics snapshot() {
        Duration uptime = elapsed(created, createdTick);
        return new SessionDiagnostics(id, health, created, uptime, lastSuccess, Optional.ofNullable(next),
                lastDuration, manual, automatic, merged, successes, failures, consecutive,
                health == EXPIRED ? 1 : 0, Optional.ofNullable(lastFailure), retries, policy.interval());
    }

    /** Check both clocks even before the first scheduled pulse after resume. */
    boolean current() {
        return !closed && health == HEALTHY && until(next, nextTick).compareTo(Duration.ZERO) > 0;
    }

    public void interval(SessionValidationPolicy replacement) {
        policy = replacement;
        if (!closed && health == HEALTHY) {
            Duration left = policy.interval().minus(Duration.between(lastSuccess, wall.instant()));
            plan(left.isNegative() ? Duration.ZERO : left.compareTo(policy.interval()) > 0 ? policy.interval() : left);
        }
    }

    /** A cancelled caller cannot cancel another caller's shared validation. */
    public CompletionStage<SessionValidationResult> validate(boolean refreshProfile) {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Session closed"));
        manual++;
        if (round != null) {
            merged++;
            refresh |= refreshProfile;
        } else begin(refreshProfile);
        return round.minimalCompletionStage();
    }

    private void plan(Duration delay) {
        next = wall.instant().plus(delay);
        nextTick = nanos.getAsLong() + delay.toNanos();
        arm(delay);
    }

    private void arm(Duration delay) {
        if (alarm != null) alarm.cancel(false);
        // One local wake-up at most a second apart; no catch-up burst after a long suspend.
        long wait = Math.max(0, Math.min(delay.toNanos(), TimeUnit.SECONDS.toNanos(1)));
        alarm = serial.schedule(this::pulse, wait, NANOSECONDS);
    }

    private Duration elapsed(Instant since, long tick) {
        Duration monotonic = Duration.ofNanos(nanos.getAsLong() - tick);
        Duration calendar = Duration.between(since, wall.instant());
        return monotonic.compareTo(calendar) >= 0 ? monotonic : calendar;
    }

    private Duration until(Instant due, long tick) {
        Duration real = Duration.between(wall.instant(), due);
        Duration local = Duration.ofNanos(tick - nanos.getAsLong());
        return local.compareTo(real) <= 0 ? local : real;
    }

    private Duration budget() {
        return SessionValidationPolicy.BUDGET.minus(elapsed(started, startTick));
    }

    void pulse() {
        if (closed) return;
        if (round == null) {
            var left = until(next, nextTick);
            if (left.isNegative() || left.isZero()) {
                automatic++;
                begin(false);
            } else arm(left);
            return;
        }
        var left = budget();
        if (left.isNegative() || left.isZero()) {
            if (request != null) request.cancel(true);
            finish(Reply.failure(TIMEOUT));
        } else if (retryAt != null) {
            var delay = until(retryAt, retryTick);
            if (delay.isNegative() || delay.isZero()) {
                retries++;
                send();
            } else arm(delay.compareTo(left) < 0 ? delay : left);
        } else arm(left);
    }

    private void begin(boolean refreshProfile) {
        round = new CompletableFuture<>();
        refresh = refreshProfile;
        next = null;
        started = wall.instant();
        startTick = nanos.getAsLong();
        attempts = 0;
        health = CHECKING;
        observer.checking();
        send();
    }

    private void send() {
        attempts++;
        retryAt = null;
        var token = round;
        var origin = started;
        long tick = startTick;
        arm(budget());
        request = worker.submit(() -> {
            Reply reply;
            try {
                var left = SessionValidationPolicy.BUDGET.minus(elapsed(origin, tick));
                reply = left.isNegative() || left.isZero() ? Reply.failure(TIMEOUT)
                        : checker.check(left.compareTo(SessionValidationPolicy.REQUEST_LIMIT) < 0
                            ? left : SessionValidationPolicy.REQUEST_LIMIT);
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
                reply = Reply.failure(NETWORK);
            } catch (RuntimeException unexpected) {
                reply = Reply.failure(PROTOCOL);
            }
            var value = reply;
            try {
                serial.execute(() -> {
                    if (!closed && token == round) receive(value);
                });
            } catch (RejectedExecutionException stopped) {
                // The owning dispatcher was stopped while the exchange was in flight.
            }
        });
    }

    private void receive(Reply reply) {
        request = null;
        var left = budget();
        if (reply.result().expiresSession()) {
            finish(reply);
        } else if (left.isZero() || left.isNegative()) {
            finish(Reply.failure(TIMEOUT));
        } else {
            var retry = policy.retry(reply.result(), attempts);
            if (retry.isEmpty()) {
                finish(reply);
                return;
            }
            var delay = retry.get();
            retryAt = wall.instant().plus(delay);
            retryTick = nanos.getAsLong() + delay.toNanos();
            arm(delay.compareTo(left) < 0 ? delay : left);
        }
    }

    /** A channel response can supply explicit invalidation evidence between scheduled checks. */
    void invalidate(SessionValidationResult reason) {
        if (!reason.expiresSession()) throw new IllegalArgumentException("Expected terminal evidence");
        if (closed) return;
        if (request != null) request.cancel(true);
        if (round == null) {
            round = new CompletableFuture<>();
            started = wall.instant();
            startTick = nanos.getAsLong();
        }
        next = null;
        finish(Reply.failure(reason));
    }

    private void finish(Reply reply) {
        var completed = round;
        round = null;
        request = null;
        retryAt = null;
        lastDuration = elapsed(started, startTick);
        if (reply.result() == VALID) {
            successes++;
            consecutive = 0;
            lastSuccess = wall.instant();
            health = HEALTHY;
            plan(policy.interval());
        } else {
            failures++;
            consecutive++;
            lastFailure = reply.result();
            if (lastFailure.expiresSession()) {
                health = EXPIRED;
                closed = true;
                alarm.cancel(false);
            } else {
                health = DEGRADED;
                plan(policy.recovery(lastFailure, consecutive));
            }
        }
        try {
            observer.completed(reply, refresh);
        } finally {
            completed.complete(reply.result());
        }
    }

    @Override public void close() {
        closed = true;
        if (alarm != null) alarm.cancel(false);
        if (request != null) request.cancel(true);
        if (round != null) round.cancel(false);
        round = null;
        next = null;
    }
}
