package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * One outstanding QR challenge. Issuance never authenticates an account.
 * UI consumers must recheck the ID before rendering a queued result and discard it on expiry.
 *
 * @author Simon Tian
 */
public final class QrChallengeService implements AutoCloseable {
    /**
     * A read-only result scoped to one attempt. No URL or polling key is exposed.
     *
     * @author Simon Tian
     */
    public record Request(UUID loginId, CompletionStage<LoginQrCode> code) {}

    /**
     * All fields except the worker-owned HTTP exchange are guarded by the service monitor.
     *
     * @author Simon Tian
     */
    private static final class Attempt {
        final UUID id = UUID.randomUUID();
        final LoginCredentials credentials = new LoginCredentials();
        final CompletableFuture<LoginQrCode> result = new CompletableFuture<>();
        QrChallenge challenge;
        ScheduledFuture<?> expiry;
        Future<?> work;

        void release() {
            if (expiry != null) expiry.cancel(false);
            if (challenge != null) challenge.close();
            credentials.close();
        }
    }

    private final QrLoginApi api;
    private final LongSupplier clock;
    private final ScheduledExecutorService scheduler;
    private final boolean ownsScheduler;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), r -> new Thread(r, "bilibili-login"));
    private Attempt current;
    private boolean closed;

    /** Standalone preview owns its timer. The integrated client supplies its serial dispatcher. */
    public QrChallengeService() {
        this(new LoginHttpClient(), System::nanoTime, null);
    }

    QrChallengeService(LoginHttpClient http, LongSupplier clock, ScheduledExecutorService shared) {
        api = new QrLoginApi(http);
        this.clock = clock;
        ownsScheduler = shared == null;
        if (ownsScheduler) {
            var timer = new ScheduledThreadPoolExecutor(1, r -> new Thread(r, "bilibili-qr-expiry"));
            timer.setRemoveOnCancelPolicy(true);
            scheduler = timer;
        } else {
            scheduler = shared;
        }
    }

    /** Replace the previous attempt immediately. UI refresh throttling is independent of cancellation. */
    public Request issue() {
        Attempt next = new Attempt();
        Attempt previous;
        synchronized (this) {
            if (closed) throw new IllegalStateException("QR service closed");
            previous = detach();
            current = next;
            next.work = worker.submit(() -> generate(next));
        }
        cancelResult(previous);
        return new Request(next.id, next.result.minimalCompletionStage());
    }

    private void generate(Attempt attempt) {
        try {
            var challenge = api.issue(attempt.id, attempt.credentials, clock);
            LoginQrCode code;
            synchronized (this) {
                if (current != attempt) {
                    challenge.close();
                    return;
                }
                long now = clock.getAsLong();
                code = challenge.code(now);
                attempt.challenge = challenge;
                UUID loginId = attempt.id;
                attempt.expiry = scheduler.schedule(() -> cancel(loginId),
                        challenge.remainingNanos(now), TimeUnit.NANOSECONDS);
            }
            // Never invoke user continuations while holding the lifecycle lock.
            attempt.result.complete(code);
        } catch (InterruptedException | CancellationException cancelled) {
            cancel(attempt.id);
        } catch (RuntimeException error) {
            synchronized (this) {
                if (current != attempt) return;
                current = null;
                attempt.release();
            }
            attempt.result.completeExceptionally(error instanceof LoginException ? error
                    : new LoginException(LoginException.Reason.PROTOCOL));
        }
    }

    /** Zero for pending, replaced, expired or cancelled attempts. */
    public synchronized Duration remaining(UUID loginId) {
        if (current == null || !current.id.equals(loginId) || current.challenge == null) return Duration.ZERO;
        return Duration.ofNanos(current.challenge.remainingNanos(clock.getAsLong()));
    }

    /** A delayed cancel from an older preview cannot affect a newer one. */
    public void cancel(UUID loginId) {
        Attempt previous;
        synchronized (this) {
            if (current == null || !current.id.equals(loginId)) return;
            previous = detach();
        }
        cancelResult(previous);
    }

    private Attempt detach() {
        var previous = current;
        current = null;
        if (previous != null) {
            previous.release();
            previous.work.cancel(false);
            worker.purge();
        }
        return previous;
    }

    private static void cancelResult(Attempt previous) {
        if (previous != null) previous.result.cancel(false);
    }

    @Override
    public void close() {
        Attempt previous;
        synchronized (this) {
            if (closed) return;
            closed = true;
            previous = detach();
            worker.shutdown();
            if (ownsScheduler) scheduler.shutdownNow();
        }
        cancelResult(previous);
    }
}
