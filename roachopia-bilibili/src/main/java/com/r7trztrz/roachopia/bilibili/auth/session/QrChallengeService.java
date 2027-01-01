package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * One outstanding QR challenge. Issuance never authenticates an account.
 * UI consumers must recheck the ID before rendering a queued result and discard it on expiry.
 *
 * @author Simon Tian
 */
final class QrChallengeService implements AutoCloseable {
    /**
     * A read-only result scoped to one attempt. No URL or polling key is exposed.
     *
     * @author Simon Tian
     */
    record Request(UUID loginId, CompletionStage<LoginQrCode> code) {}

    private final QrLoginApi api;
    private final LongSupplier clock;
    private final LoginExecutors threads;
    private LoginAttempt current;
    private boolean closed;

    QrChallengeService(LoginHttpClient http, LongSupplier clock, ScheduledExecutorService shared) {
        api = new QrLoginApi(http);
        this.clock = clock;
        threads = new LoginExecutors(shared);
    }

    LoginExecutors executors() { return threads; }

    /** Replace the previous attempt immediately. UI refresh throttling is independent of cancellation. */
    Request issue() {
        return issue(new LoginAttempt(null), null);
    }

    Request issue(LoginAttempt next, Runnable expire) {
        LoginAttempt previous;
        synchronized (this) {
            if (closed) throw new IllegalStateException("QR service closed");
            previous = detach();
            current = next;
            next.work = threads.worker.submit(() -> generate(next, expire));
        }
        cancelResult(previous);
        return new Request(next.id, next.result.minimalCompletionStage());
    }

    private void generate(LoginAttempt attempt, Runnable expire) {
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
                attempt.expiry = threads.serial.schedule(expire == null ? () -> cancel(loginId) : expire,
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
        if (current == null || !current.id.equals(loginId)) return Duration.ZERO;
        var challenge = current.challenge;
        return challenge == null ? Duration.ZERO : Duration.ofNanos(challenge.remainingNanos(clock.getAsLong()));
    }

    /** Remove the completed attempt without closing the credentials now owned by the session. */
    synchronized LoginSession transfer(LoginAttempt attempt, com.r7trztrz.roachopia.core.live.auth.LoginIdentity identity) {
        if (current != attempt || closed) throw new CancellationException();
        current = null;
        return attempt.transfer(identity);
    }

    /** A delayed cancel from an older preview cannot affect a newer one. */
    public void cancel(UUID loginId) {
        LoginAttempt previous;
        synchronized (this) {
            if (current == null || !current.id.equals(loginId)) return;
            previous = detach();
        }
        cancelResult(previous);
    }

    private LoginAttempt detach() {
        var previous = current;
        current = null;
        if (previous != null) {
            previous.release();
            previous.work.cancel(true);
            threads.worker.purge();
        }
        return previous;
    }

    private static void cancelResult(LoginAttempt previous) {
        if (previous != null && previous.result != null) previous.result.cancel(false);
    }

    @Override
    public void close() {
        LoginAttempt previous;
        synchronized (this) {
            if (closed) return;
            closed = true;
            previous = detach();
            threads.close();
        }
        cancelResult(previous);
    }
}
