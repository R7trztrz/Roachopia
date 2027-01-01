package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.account.AccountRoomDiscovery;
import com.r7trztrz.roachopia.bilibili.auth.account.AvatarLoader;
import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollStatus;
import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollingPolicy;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.auth.*;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.core.live.auth.LoginState.*;
import static java.util.concurrent.TimeUnit.NANOSECONDS;

/**
 * Single dispatcher for authentication. The QR service supplies the same worker and
 * credentials from issuance to verification. No listener sees raw provider data.
 *
 * @author Simon Tian
 */
public final class LoginCoordinator implements LiveAuthenticator {
    /**
     * Optional profile data is independent of the authenticated channel.
     *
     * @author Simon Tian
     */
    interface Profiles {
        Optional<String> room(long uid) throws InterruptedException;
        Optional<byte[]> avatar(java.net.URI uri) throws InterruptedException;
    }

    /**
     * Anonymous supplementary requests, independent of login cookies.
     *
     * @author Simon Tian
     */
    private static final class PublicProfiles implements Profiles {
        private final AccountRoomDiscovery rooms = new AccountRoomDiscovery();
        private final AvatarLoader avatars = new AvatarLoader();

        public Optional<String> room(long uid) throws InterruptedException { return rooms.find(uid); }
        public Optional<byte[]> avatar(java.net.URI uri) throws InterruptedException { return avatars.load(uri); }
    }

    private final ScheduledExecutorService serial;
    private final LongSupplier clock;
    private final QrPollingPolicy policy;
    private final QrChallengeService challenges;
    private final QrLoginApi api;
    private final AccountVerifier verifier;
    private final Profiles profiles;
    private final LoginMetrics metrics = new LoginMetrics();
    private volatile LoginSnapshot state = LoginSnapshot.of(LOGGED_OUT);
    private volatile LoginAttempt current;
    private volatile byte[] avatar;
    private volatile boolean closed;

    public LoginCoordinator() {
        this(new LoginHttpClient(), QrPollingPolicy.DEFAULT, System::nanoTime, new PublicProfiles(), null);
    }

    LoginCoordinator(LoginHttpClient http, QrPollingPolicy policy, LongSupplier clock, Profiles profiles,
                     ScheduledExecutorService shared) {
        this.policy = policy;
        this.clock = clock;
        this.profiles = profiles;
        challenges = new QrChallengeService(http, clock, shared);
        serial = challenges.executors().serial;
        api = new QrLoginApi(http);
        verifier = new AccountVerifier(http);
        metrics.reset(clock.getAsLong());
    }

    @Override public LivePlatform platform() { return LivePlatform.BILIBILI; }
    @Override public LoginSnapshot snapshot() { return state; }

    public Duration remaining(UUID id) {
        return challenges.remaining(id);
    }

    public Optional<byte[]> avatar(UUID id) {
        var task = current;
        byte[] image = avatar;
        if (closed || task == null || !task.id.equals(id) || current != task || image == null) return Optional.empty();
        return Optional.of(image.clone());
    }

    public synchronized CompletionStage<LoginDiagnostics> diagnostics() {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        return CompletableFuture.supplyAsync(() -> metrics.snapshot(clock.getAsLong()), serial).minimalCompletionStage();
    }

    @Override public CompletionStage<LoginIdentity> login(LoginListener listener) {
        return start(listener, false);
    }

    @Override public CompletionStage<LoginIdentity> refresh(LoginListener listener) {
        return start(listener, true);
    }

    private synchronized CompletionStage<LoginIdentity> start(LoginListener listener, boolean replace) {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        var task = new LoginAttempt(Objects.requireNonNull(listener));
        serial.execute(() -> {
            if (closed || state.state() == LOGGED_IN || current != null && !replace) {
                task.verified.completeExceptionally(new IllegalStateException("Login unavailable"));
                return;
            }
            if (current != null) {
                var old = current;
                release(old);
                old.verified.cancel(false);
            }
            current = task;
            metrics.reset(clock.getAsLong());
            task.pollState = new QrPollingSession(metrics, clock);
            transition(task, LoginSnapshot.of(GENERATING_QR));
            challenges.issue(task, () -> deadline(task)).code().whenComplete((code, error) ->
                    post(() -> issued(task, code, error)));
        });
        return task.verified.minimalCompletionStage();
    }

    private void issued(LoginAttempt task, LoginQrCode code, Throwable error) {
        if (!active(task)) return;
        if (error != null) {
            fail(task, reason(error));
            return;
        }
        metrics.issued = clock.getAsLong();
        metrics.issueMillis = millis(metrics.start);
        if (ended(task)) {
            fail(task, LoginException.Reason.QR_EXPIRED);
            return;
        }
        transition(task, LoginSnapshot.of(WAITING_FOR_SCAN));
        task.listener.onQrCode(task.id, code);
        schedule(task, policy.interval(), () -> poll(task));
    }

    private void schedule(LoginAttempt task, Duration delay, Runnable action) {
        task.next = serial.schedule(() -> {
            if (current != task || closed) return;
            metrics.retry = 0;
            action.run();
        }, delay.toNanos(), NANOSECONDS);
    }

    private boolean ended(LoginAttempt task) {
        return task.elapsed || remaining(task.id).isZero();
    }

    private void deadline(LoginAttempt task) {
        if (current != task || task.challenge == null) return;
        task.elapsed = true;
        // Only the already issued request can win this grace period.
        if (task.polling) metrics.finishing = true;
        else fail(task, LoginException.Reason.QR_EXPIRED);
    }

    private void poll(LoginAttempt task) {
        if (ended(task)) {
            fail(task, LoginException.Reason.QR_EXPIRED);
            return;
        }
        task.polling = true;
        metrics.polls++;
        var challenge = task.challenge;
        work(task, () -> api.poll(challenge.pollingKey(clock.getAsLong()), task.credentials),
                (reply, failure) -> received(task, reply, failure));
    }

    private void received(LoginAttempt task, QrPollStatus reply, Throwable failure) {
        task.polling = metrics.finishing = false;
        if (reply != QrPollStatus.CONFIRMED && ended(task)) {
            fail(task, LoginException.Reason.QR_EXPIRED);
            return;
        }
        if (failure != null) {
            retry(task, failure, () -> poll(task));
            return;
        }
        task.failures = 0;
        switch (task.pollState.accept(reply)) {
            case VERIFY -> {
                beginVerification(task);
                return;
            }
            case EXPIRE -> {
                fail(task, LoginException.Reason.QR_EXPIRED);
                return;
            }
            case REJECT -> {
                fail(task, LoginException.Reason.PROTOCOL);
                return;
            }
            case SHOW_CODE -> {
                transition(task, LoginSnapshot.of(WAITING_FOR_SCAN));
                task.listener.onQrCode(task.id, task.result.getNow(null));
            }
            case HIDE_CODE -> transition(task, LoginSnapshot.of(WAITING_FOR_CONFIRMATION));
            case UNCHANGED -> { /* Repeated notices count but never trigger duplicate callbacks. */ }
        }
        schedule(task, policy.interval(), () -> poll(task));
    }

    private void beginVerification(LoginAttempt task) {
        task.clearQr();
        task.result = null;
        task.verificationDeadline = clock.getAsLong() + policy.verificationBudget().toNanos();
        transition(task, LoginSnapshot.of(VERIFYING));
        task.expiry = serial.schedule(() -> {
            if (current == task && state.state() == VERIFYING) fail(task, LoginException.Reason.TIMEOUT);
        }, task.verificationDeadline - clock.getAsLong(), NANOSECONDS);
        verify(task);
    }

    private void retry(LoginAttempt task, Throwable error, Runnable action) {
        var reason = reason(error);
        var delay = policy.retry(reason, ++task.failures);
        if (delay.isEmpty()) {
            fail(task, reason);
            return;
        }
        if (state.state() == VERIFYING && task.verificationDeadline - clock.getAsLong() <= delay.get().toNanos()) {
            // The deadline timer is already armed. Never launch another request beyond it.
            metrics.retry = 0;
            return;
        }
        metrics.retry = task.failures;
        metrics.retries++;
        metrics.retryAt = clock.getAsLong() + delay.get().toNanos();
        schedule(task, delay.get(), action);
    }

    private void verify(LoginAttempt task) {
        if (task.verificationDeadline - clock.getAsLong() <= 0) {
            fail(task, LoginException.Reason.TIMEOUT);
            return;
        }
        work(task, () -> {
            long left = task.verificationDeadline - clock.getAsLong();
            if (left <= 0) throw new LoginException(LoginException.Reason.TIMEOUT);
            return verifier.verify(task.credentials, Duration.ofNanos(left));
        }, (identity, error) -> {
            if (task.verificationDeadline - clock.getAsLong() <= 0) {
                fail(task, LoginException.Reason.TIMEOUT);
            } else if (error != null) {
                retry(task, error, () -> verify(task));
            } else {
                task.expiry.cancel(false);
                metrics.verifyMillis = millis(metrics.confirmation);
                metrics.room = true;
                transition(task, LoginSnapshot.loggedIn(identity));
                task.verified.complete(identity);
                enrich(task, identity);
            }
        });
    }

    private void enrich(LoginAttempt task, LoginIdentity account) {
        work(task, () -> profiles.room(Long.parseLong(account.userId())), (room, error) -> {
            metrics.room = false;
            if (error == null && room.isPresent()) {
                var updated = new LoginIdentity(account.userId(), account.nickname(), account.avatar(), room);
                state = LoginSnapshot.loggedIn(updated);
                task.listener.onIdentityUpdated(task.id, updated);
            }
            account.avatar().ifPresent(uri -> {
                metrics.avatar = true;
                work(task, () -> profiles.avatar(uri), (bytes, failure) -> {
                    metrics.avatar = false;
                    if (failure == null) avatar = bytes.orElse(null);
                });
            });
        });
    }

    private <T> void work(LoginAttempt task, Callable<T> operation, BiConsumer<T, Throwable> accept) {
        task.work = challenges.executors().worker.submit(() -> {
            T value;
            try {
                value = operation.call();
            } catch (Exception failure) {
                post(() -> { if (active(task)) accept.accept(null, failure); });
                return;
            }
            post(() -> { if (active(task)) accept.accept(value, null); });
        });
    }

    private void post(Runnable action) {
        try {
            serial.execute(action);
        } catch (RejectedExecutionException stopped) {
            if (!closed) throw stopped;
        }
    }

    private boolean active(LoginAttempt task) {
        if (!closed && current == task) return true;
        metrics.discarded++;
        return false;
    }

    private long millis(long since) {
        return NANOSECONDS.toMillis(clock.getAsLong() - since);
    }

    private static LoginException.Reason reason(Throwable error) {
        if (error instanceof CompletionException) error = error.getCause();
        return error instanceof LoginException login ? login.reason() : LoginException.Reason.PROTOCOL;
    }

    private void transition(LoginAttempt task, LoginSnapshot snapshot) {
        state = snapshot;
        metrics.transitions++;
        task.listener.onStateChanged(task.id, snapshot);
    }

    private void fail(LoginAttempt task, LoginException.Reason reason) {
        boolean expired = reason == LoginException.Reason.QR_EXPIRED;
        if (expired) metrics.expired++;
        release(task);
        transition(task, expired ? LoginSnapshot.of(QR_EXPIRED) : LoginSnapshot.failed(reason));
        task.verified.completeExceptionally(new LoginException(reason));
    }

    private void release(LoginAttempt task) {
        current = null;
        avatar = null;
        metrics.retry = 0;
        metrics.finishing = metrics.room = metrics.avatar = false;
        challenges.cancel(task.id);
    }

    private void stop() {
        var task = current;
        if (task == null) {
            state = LoginSnapshot.of(LOGGED_OUT);
            return;
        }
        release(task);
        transition(task, LoginSnapshot.of(LOGGED_OUT));
        task.verified.cancel(false);
    }

    @Override public synchronized CompletionStage<Void> cancel() {
        if (closed) return CompletableFuture.completedStage(null);
        return CompletableFuture.runAsync(() -> { if (state.state() != LOGGED_IN) stop(); }, serial)
                .minimalCompletionStage();
    }

    @Override public synchronized CompletionStage<Void> logout() {
        if (closed) return CompletableFuture.completedStage(null);
        return CompletableFuture.runAsync(this::stop, serial).minimalCompletionStage();
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        serial.execute(() -> {
            stop();
            challenges.close();
        });
    }
}
