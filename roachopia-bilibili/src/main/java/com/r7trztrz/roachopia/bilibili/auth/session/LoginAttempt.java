package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.*;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;

/**
 * Single resource owner from QR generation through logout. The serial dispatcher
 * owns transitions; the worker may only use the credentials for this attempt.
 *
 * @author Simon Tian
 */
final class LoginAttempt {
    final UUID id = UUID.randomUUID();
    final LoginCredentials credentials = new LoginCredentials();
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

    void release() {
        if (next != null) next.cancel(false);
        clearQr();
        credentials.close();
    }
}
