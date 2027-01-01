package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.account.AccountRoomDiscovery;
import com.r7trztrz.roachopia.bilibili.auth.account.AvatarLoader;
import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollStatus;
import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollingPolicy;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomAccessPolicy;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnershipResult;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomVerificationDiagnostics;
import com.r7trztrz.roachopia.bilibili.connection.AuthenticatedRoomAccess;
import com.r7trztrz.roachopia.bilibili.connection.ConnectionCoordinator;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.RoomDiscovery;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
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
    private final RoomVerification rooms;
    private ConnectionCoordinator connections;
    private final LoginMetrics metrics = new LoginMetrics();
    private volatile LoginSnapshot state = LoginSnapshot.of(LOGGED_OUT);
    private volatile LoginAttempt current;
    private volatile LoginSession session;
    private SessionDiagnostics expiredSession;
    private SessionValidationPolicy validation = SessionValidationPolicy.real(SessionValidationPolicy.DEFAULT_INTERVAL);
    private volatile boolean closed;

    public LoginCoordinator() {
        this(null);
    }

    /** A runtime owns the shared dispatcher; the login worker remains independent. */
    public LoginCoordinator(ScheduledExecutorService dispatcher) {
        this(new LoginHttpClient(), QrPollingPolicy.DEFAULT, System::nanoTime, new PublicProfiles(), dispatcher);
    }

    LoginCoordinator(LoginHttpClient http, QrPollingPolicy policy, LongSupplier clock, Profiles profiles,
                     ScheduledExecutorService shared) {
        this(http, policy, clock, profiles, shared, new RoomDiscovery(new BilibiliHttpClient())::resolve);
    }

    LoginCoordinator(LoginHttpClient http, QrPollingPolicy policy, LongSupplier clock, Profiles profiles,
                     ScheduledExecutorService shared, RoomVerification.Lookup lookup) {
        this.policy = policy;
        this.clock = clock;
        this.profiles = profiles;
        challenges = new QrChallengeService(http, clock, shared);
        serial = challenges.executors().serial;
        rooms = new RoomVerification(serial, challenges.executors().worker, lookup, () -> closed);
        api = new QrLoginApi(http);
        verifier = new AccountVerifier(http);
        metrics.reset(clock.getAsLong());
    }

    /** Hand the restricted adapter directly to the room coordinator, never to the UI. */
    public synchronized ConnectionCoordinator attachRooms(ScheduledThreadPoolExecutor dispatcher, RoomAccessPolicy policy) {
        if (closed || dispatcher != serial || connections != null) throw new IllegalStateException("Invalid attachment");
        connections = ConnectionCoordinator.shared(dispatcher, roomAccess(policy));
        return connections;
    }

    AuthenticatedRoomAccess roomAccess(RoomAccessPolicy policy) {
        return roomAccess(policy, new AuthenticatedChannelDiscovery(new BilibiliHttpClient()));
    }

    AuthenticatedRoomAccess roomAccess(RoomAccessPolicy policy, AuthenticatedChannelDiscovery channels) {
        return new SessionRoomAccess(() -> closed ? null : session, () -> state.state() == SESSION_EXPIRED,
                policy, serial, channels);
    }

    @Override public LivePlatform platform() { return LivePlatform.BILIBILI; }
    @Override public LoginSnapshot snapshot() { return state; }

    /** Evaluate a public room without opening a socket or replacing an anonymous connection. */
    public synchronized CompletionStage<RoomOwnershipResult> verifyRoom(String input) {
        var owner = session;
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        if (owner == null) return CompletableFuture.failedStage(new LiveConnectionException(
                state.state() == SESSION_EXPIRED ? LiveConnectionException.Reason.LOGIN_EXPIRED
                        : LiveConnectionException.Reason.LOGIN_REQUIRED));
        return CompletableFuture.completedFuture(owner).thenComposeAsync(expected -> {
            if (closed || session != expected) return CompletableFuture.<RoomOwnershipResult>failedStage(
                    new CancellationException());
            return rooms.start(expected, input);
        }, serial).minimalCompletionStage();
    }

    public synchronized CompletionStage<Void> cancelRoomVerification() {
        if (closed) return CompletableFuture.completedStage(null);
        return CompletableFuture.runAsync(rooms::cancel, serial).minimalCompletionStage();
    }

    public synchronized CompletionStage<RoomVerificationDiagnostics> roomDiagnostics() {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        return CompletableFuture.supplyAsync(rooms::snapshot, serial).minimalCompletionStage();
    }

    public long avatarVersion(UUID id) {
        var owner = session;
        return owner != null && owner.id.equals(id) ? owner.avatarVersion : 0;
    }

    public Duration remaining(UUID id) {
        return challenges.remaining(id);
    }

    public Optional<byte[]> avatar(UUID id) {
        var owner = session;
        if (closed || owner == null || !owner.id.equals(id)) return Optional.empty();
        byte[] image = owner.avatar;
        if (session != owner || image == null) return Optional.empty();
        return Optional.of(image.clone());
    }

    public synchronized CompletionStage<LoginDiagnostics> diagnostics() {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        return CompletableFuture.supplyAsync(() -> metrics.snapshot(clock.getAsLong()), serial).minimalCompletionStage();
    }

    /** Reuse the preview's current QR challenge or start a fresh one on explicit user request. */
    public synchronized CompletionStage<LoginIdentity> signInForRoom(LoginListener listener) {
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        return CompletableFuture.completedFuture(listener).thenComposeAsync(next -> {
            if (closed) return CompletableFuture.<LoginIdentity>failedStage(new CancellationException());
            if (session != null) return CompletableFuture.completedStage(session.identity);
            if (current != null) return current.roomSignIn().minimalCompletionStage();
            // Do not enqueue another start behind an already queued disconnect.
            var task = new LoginAttempt(Objects.requireNonNull(next));
            var result = task.roomSignIn().minimalCompletionStage();
            beginLogin(task, false);
            return result;
        }, serial).minimalCompletionStage();
    }

    /** Await the initial optional lookup without polling or delaying successful authentication. */
    public CompletionStage<Optional<String>> accountRoom() {
        var owner = session;
        if (closed || owner == null) return CompletableFuture.failedStage(
                new LiveConnectionException(LiveConnectionException.Reason.LOGIN_REQUIRED));
        var known = owner.identity.roomId();
        return known.isPresent() ? CompletableFuture.completedStage(known) : owner.initialRoom.minimalCompletionStage();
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
        serial.execute(() -> beginLogin(task, replace));
        return task.verified.minimalCompletionStage();
    }

    private void beginLogin(LoginAttempt task, boolean replace) {
        if (closed || state.state() == LOGGED_IN || current != null && !replace) {
            task.verified.completeExceptionally(new IllegalStateException("Login unavailable"));
            return;
        }
        if (current != null) {
            var old = current;
            task.inheritRoomSignIn(old);
            release(old);
            old.verified.cancel(false);
        }
        expiredSession = null;
        current = task;
        metrics.reset(clock.getAsLong());
        task.pollState = new QrPollingSession(metrics, clock);
        transition(task, LoginSnapshot.of(GENERATING_QR));
        challenges.issue(task, () -> deadline(task)).code().whenComplete((code, error) ->
                post(() -> issued(task, code, error)));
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
                var owner = challenges.transfer(task, identity);
                session = owner;
                current = null;
                monitor(owner);
                transition(task, LoginSnapshot.loggedIn(identity));
                owner.listener.onSessionHealthChanged(owner.id, SessionHealth.HEALTHY);
                enrich(owner, true);
                task.verified.complete(identity);
            }
        });
    }

    private void monitor(LoginSession owner) {
        var threads = challenges.executors();
        String uid = owner.identity.userId();
        owner.monitor = new SessionMonitor(owner.id, serial, threads.worker, validation,
                Duration.ofMillis(metrics.verifyMillis), timeout -> verifier.revalidate(owner.credentials, uid, timeout),
                new SessionMonitor.Observer() {
                    @Override public void checking() {
                        owner.stopProfile();
                        owner.initialRoom.complete(Optional.empty());
                        threads.worker.purge();
                        metrics.room = metrics.avatar = false;
                        owner.listener.onSessionHealthChanged(owner.id, SessionHealth.CHECKING);
                    }

                    @Override public void completed(SessionMonitor.Reply reply, boolean refreshProfile) {
                        if (session != owner || closed) return;
                        if (reply.result().expiresSession()) {
                            expiredSession = owner.monitor.snapshot();
                            endSession(owner, SESSION_EXPIRED);
                            owner.listener.onSessionHealthChanged(owner.id, SessionHealth.EXPIRED);
                            return;
                        }
                        if (reply.result() == SessionValidationResult.VALID) {
                            var account = reply.profile().orElseThrow();
                            var previous = owner.identity;
                            var updated = new LoginIdentity(uid, account.nickname().or(previous::nickname),
                                    account.avatar().or(previous::avatar), previous.roomId());
                            if (!updated.equals(previous)) publishIdentity(owner, updated);
                            enrich(owner, refreshProfile || updated.roomId().isEmpty());
                        }
                        owner.listener.onSessionHealthChanged(owner.id, owner.monitor.snapshot().health());
                    }
                });
    }

    @Override public CompletionStage<SessionValidationResult> validateNow() {
        return validate(false);
    }

    @Override public CompletionStage<SessionValidationResult> refreshProfile() {
        return validate(true);
    }

    private synchronized CompletionStage<SessionValidationResult> validate(boolean refreshProfile) {
        var owner = session;
        if (closed || owner == null) return CompletableFuture.failedStage(new IllegalStateException("No login"));
        return CompletableFuture.completedFuture(owner).thenComposeAsync(active -> {
            if (closed || session != active) return CompletableFuture.<SessionValidationResult>failedStage(
                    new CancellationException());
            return active.monitor.validate(refreshProfile);
        }, serial).minimalCompletionStage();
    }

    /** Production scheduling is always bounded independently of the preview's isolated simulation. */
    public synchronized CompletionStage<Void> validationInterval(Duration interval) {
        var replacement = SessionValidationPolicy.real(interval);
        if (closed) return CompletableFuture.failedStage(new IllegalStateException("Closed"));
        return CompletableFuture.runAsync(() -> {
            validation = replacement;
            if (session != null) session.monitor.interval(replacement);
        }, serial).minimalCompletionStage();
    }

    @Override public synchronized CompletionStage<Optional<SessionDiagnostics>> sessionDiagnostics() {
        if (closed) return CompletableFuture.completedStage(Optional.empty());
        return CompletableFuture.supplyAsync(() -> Optional.ofNullable(session == null
                ? expiredSession : session.monitor.snapshot()), serial).minimalCompletionStage();
    }

    private void enrich(LoginSession owner, boolean queryRoom) {
        if (!queryRoom) {
            loadAvatar(owner);
            return;
        }
        metrics.room = true;
        long revision = owner.revision;
        long uid = Long.parseLong(owner.identity.userId());
        owner.profileWork = challenges.executors().worker.submit(() -> {
            Optional<String> suggestion;
            try {
                suggestion = profiles.room(uid);
            } catch (Exception unavailable) {
                suggestion = Optional.empty();
            }
            var room = suggestion;
            post(() -> {
                if (!matches(owner, revision)) return;
                metrics.room = false;
                var previous = owner.identity;
                if (room.isPresent() && !room.equals(previous.roomId())) {
                    publishIdentity(owner, new LoginIdentity(previous.userId(), previous.nickname(), previous.avatar(), room));
                }
                owner.initialRoom.complete(room);
                loadAvatar(owner);
            });
        });
    }

    private boolean matches(LoginSession owner, long revision) {
        return !closed && session == owner && owner.revision == revision;
    }

    private void publishIdentity(LoginSession owner, LoginIdentity updated) {
        owner.identity = updated;
        state = LoginSnapshot.loggedIn(updated);
        owner.listener.onIdentityUpdated(owner.id, updated);
    }

    private void loadAvatar(LoginSession owner) {
        var url = owner.identity.avatar().orElse(null);
        if (url == null || url.equals(owner.loadedAvatar)) return;
        metrics.avatar = true;
        long revision = owner.revision;
        owner.profileWork = challenges.executors().worker.submit(() -> {
            Optional<byte[]> result;
            try {
                result = profiles.avatar(url);
            } catch (Exception unavailable) {
                result = Optional.empty();
            }
            var picture = result;
            post(() -> {
                if (!matches(owner, revision)) return;
                metrics.avatar = false;
                picture.ifPresent(bytes -> {
                    owner.avatar = bytes;
                    owner.loadedAvatar = url;
                    owner.avatarVersion++;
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
        metrics.retry = 0;
        metrics.finishing = metrics.room = metrics.avatar = false;
        challenges.cancel(task.id);
    }

    private void endSession(LoginSession owner, LoginState next) {
        session = null;
        if (connections != null) connections.loginEnded(next == SESSION_EXPIRED);
        if (next == SESSION_EXPIRED) rooms.expire();
        else rooms.cancel();
        owner.close();
        challenges.executors().worker.purge();
        metrics.room = metrics.avatar = false;
        state = LoginSnapshot.of(next);
        metrics.transitions++;
        owner.listener.onStateChanged(owner.id, state);
    }

    private void stop() {
        expiredSession = null;
        var owner = session;
        if (owner != null) {
            endSession(owner, LOGGED_OUT);
            return;
        }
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
