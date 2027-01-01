package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.*;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;

/**
 * Owns resources until verification hands off the credentials. The serial dispatcher
 * owns transitions; the worker may only use the credentials for this attempt.
 *
 * @author Simon Tian
 */
final class LoginAttempt {
    final UUID id = UUID.randomUUID();
    LoginCredentials credentials = new LoginCredentials();
    final CompletableFuture<LoginIdentity> verified = new CompletableFuture<>();
    final LoginListener listener;
    CompletableFuture<LoginQrCode> result = new CompletableFuture<>();
    volatile QrChallenge challenge;
    ScheduledFuture<?> expiry;
    ScheduledFuture<?> next;
    Future<?> work;
    long verificationDeadline;
    QrPollingSession pollState;
    int failures;
    boolean polling;
    boolean elapsed;

    LoginAttempt(LoginListener listener) {
        this.listener = listener;
    }

    void clearQr() {
        if (expiry != null) expiry.cancel(false);
        if (challenge != null) challenge.close();
        challenge = null;
    }

    LoginSession transfer(LoginIdentity account) {
        if (credentials == null) throw new IllegalStateException("Credentials already released");
        var session = new LoginSession(id, credentials, listener, account);
        credentials = null;
        release();
        return session;
    }

    void release() {
        if (next != null) next.cancel(false);
        clearQr();
        if (credentials != null) credentials.close();
    }
}
