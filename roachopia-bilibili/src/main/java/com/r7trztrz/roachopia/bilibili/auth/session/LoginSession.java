package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.room.SessionIdentitySnapshot;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;
import com.r7trztrz.roachopia.core.live.auth.LoginListener;
import com.r7trztrz.roachopia.core.live.auth.SessionValidationResult;

import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;

/**
 * Owns the verified account until logout or explicit invalidation. No QR state survives handoff.
 *
 * @author Simon Tian
 */
final class LoginSession implements AutoCloseable {
    final UUID id;
    final LoginCredentials credentials;
    final LoginListener listener;
    volatile LoginIdentity identity;
    volatile byte[] avatar;
    volatile long avatarVersion;
    URI loadedAvatar;
    SessionMonitor monitor;
    Future<?> profileWork;
    long revision;
    final CompletableFuture<Optional<String>> initialRoom = new CompletableFuture<>();

    /** Only the serial dispatcher may inspect the session or join its validation round. */
    CompletionStage<SessionIdentitySnapshot> verifiedIdentity() {
        var snapshot = new SessionIdentitySnapshot(id, identity.userId());
        if (monitor.current()) return CompletableFuture.completedStage(snapshot);
        return monitor.validate(false).thenApply(result -> {
            if (result == SessionValidationResult.VALID) return snapshot;
            throw new LiveConnectionException(result.expiresSession()
                    ? LiveConnectionException.Reason.LOGIN_EXPIRED : LiveConnectionException.Reason.LOGIN_UNVERIFIED);
        });
    }

    LoginSession(UUID id, LoginCredentials credentials, LoginListener listener, LoginIdentity identity) {
        this.id = id;
        this.credentials = credentials;
        this.listener = listener;
        this.identity = identity;
    }

    void stopProfile() {
        revision++;
        if (profileWork != null) profileWork.cancel(true);
        profileWork = null;
    }

    @Override public void close() {
        initialRoom.cancel(false);
        if (monitor != null) monitor.close();
        stopProfile();
        credentials.close();
        avatar = null;
        loadedAvatar = null;
    }
}
