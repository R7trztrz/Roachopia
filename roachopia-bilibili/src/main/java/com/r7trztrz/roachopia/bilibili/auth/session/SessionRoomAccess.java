package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomAccessPolicy;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnershipVerifier;
import com.r7trztrz.roachopia.bilibili.auth.room.SessionIdentitySnapshot;
import com.r7trztrz.roachopia.bilibili.connection.AuthenticatedRoomAccess;
import com.r7trztrz.roachopia.bilibili.connection.ConnectionPlan;
import com.r7trztrz.roachopia.bilibili.connection.JoinIdentity;
import com.r7trztrz.roachopia.bilibili.connection.RoomHandshake;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.room.ChannelInfo;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.SessionValidationResult;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;

/**
 * Bind room operations to one verified login without giving the caller access to its credentials.
 *
 * @author Simon Tian
 */
final class SessionRoomAccess implements AuthenticatedRoomAccess {
    private final Supplier<LoginSession> current;
    private final BooleanSupplier expired;
    private final RoomAccessPolicy policy;
    private final Executor dispatcher;
    private final AuthenticatedChannelDiscovery channels;

    SessionRoomAccess(Supplier<LoginSession> current, BooleanSupplier expired, RoomAccessPolicy policy,
                      Executor dispatcher, AuthenticatedChannelDiscovery channels) {
        this.channels = channels;
        this.dispatcher = dispatcher;
        this.current = current;
        this.expired = expired;
        this.policy = Objects.requireNonNull(policy);
    }

    @Override public CompletionStage<SessionIdentitySnapshot> requireIdentity() {
        var owner = current.get();
        if (owner == null) return CompletableFuture.failedStage(unavailable());
        return owner.verifiedIdentity().thenApply(identity -> {
            verified(identity);
            return identity;
        });
    }

    @Override public CompletionStage<Void> revalidate() {
        var owner = current.get();
        if (owner == null) return CompletableFuture.failedStage(unavailable());
        return owner.monitor.validate(false).thenApply(result -> {
            if (owner != current.get() || result.expiresSession()) throw new LiveConnectionException(LOGIN_EXPIRED);
            if (result != SessionValidationResult.VALID) throw new LiveConnectionException(LOGIN_UNVERIFIED);
            return null;
        });
    }

    private LiveConnectionException unavailable() {
        return new LiveConnectionException(expired.getAsBoolean() ? LOGIN_EXPIRED : LOGIN_REQUIRED);
    }

    private LoginSession bound(SessionIdentitySnapshot identity) {
        var owner = current.get();
        if (owner == null) throw unavailable();
        if (!owner.id.equals(identity.sessionId()) || !owner.identity.userId().equals(identity.userId())) {
            throw new LiveConnectionException(LOGIN_EXPIRED);
        }
        if (!owner.credentials.hasSession()) {
            invalidate(owner, SessionValidationResult.CREDENTIALS_MISSING);
            throw new LiveConnectionException(LOGIN_EXPIRED);
        }
        return owner;
    }

    private LoginSession verified(SessionIdentitySnapshot identity) {
        var owner = bound(identity);
        if (!owner.monitor.current()) throw new LiveConnectionException(LOGIN_UNVERIFIED);
        return owner;
    }

    private void checkRoom(SessionIdentitySnapshot identity, RoomInfo room) {
        var result = RoomOwnershipVerifier.verify(identity, room);
        var denied = policy.rejection(result.ownership());
        if (denied.isPresent()) throw new LiveConnectionException(denied.get());
    }

    @Override public byte[] joinPacket(ConnectionPlan plan) {
        if (!(plan.identity() instanceof JoinIdentity.Authenticated account)) {
            throw new LiveConnectionException(LOGIN_REQUIRED);
        }
        var identity = account.snapshot();
        var owner = verified(identity);
        checkRoom(identity, plan.room());
        return RoomHandshake.authenticated(plan, owner.credentials.joinDevice());
    }

    @Override public ChannelInfo resolveChannel(SessionIdentitySnapshot identity, RoomInfo room,
                                                Supplier<Duration> remaining)
            throws BilibiliApiException, InterruptedException {
        var owner = bound(identity);
        checkRoom(identity, room);
        try {
            var channel = channels.resolve(owner.credentials, identity.userId(), room.roomId(), remaining);
            bound(identity);
            return channel;
        } catch (LoginException error) {
            if (error.reason() != LoginException.Reason.IDENTITY_MISMATCH) throw new LiveConnectionException(PROTOCOL);
            invalidate(owner, SessionValidationResult.IDENTITY_MISMATCH);
            throw new LiveConnectionException(LOGIN_EXPIRED);
        } catch (LiveConnectionException failure) {
            if (failure.reason() == LOGIN_EXPIRED) invalidate(owner, SessionValidationResult.SIGNED_OUT);
            throw failure;
        }
    }

    private void invalidate(LoginSession owner, SessionValidationResult reason) {
        dispatcher.execute(() -> {
            if (current.get() == owner) owner.monitor.invalidate(reason);
        });
    }

    @Override public void authorize(SessionIdentitySnapshot identity, RoomInfo room) {
        verified(identity);
        checkRoom(identity, room);
    }
}
