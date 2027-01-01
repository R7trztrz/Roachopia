package com.r7trztrz.roachopia.core.live.auth;

import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.concurrent.CompletionStage;

/**
 * One in-memory account per authenticator, independent of room connections.
 * Implementations serialize operations without blocking callers or exposing credentials.
 *
 * @author Simon Tian
 */
public interface LiveAuthenticator extends AutoCloseable {
    LivePlatform platform();

    /** Thread-safe, initially LOGGED_OUT. Read state and identity together. */
    LoginSnapshot snapshot();

    /**
     * Begin a fresh challenge, including a manual retry after expiration or failure.
     * Complete after identity verification, independently of any room change. Retain the
     * listener until logout or session expiration. Reject overlapping logins, a second
     * account or use after close with a failed stage. Expiration fails with QR_EXPIRED.
     */
    CompletionStage<LoginIdentity> login(LoginListener listener);

    /**
     * Replace the current challenge with a new login ID and cancel its pending stage.
     * Never refresh automatically or replace an already authenticated account.
     */
    CompletionStage<LoginIdentity> refresh(LoginListener listener);

    /** Cancel unfinished work only. A cancelled login completes with CancellationException. */
    CompletionStage<Void> cancel();

    /** Join any active validation. Only VALID permits a new account-bound connection. */
    CompletionStage<SessionValidationResult> validateNow();

    /** Also request a new room suggestion after a successful check. */
    CompletionStage<SessionValidationResult> refreshProfile();

    /** Present while logged in and after confirmed expiration until logout or another login. */
    CompletionStage<java.util.Optional<SessionDiagnostics>> sessionDiagnostics();

    /** Idempotently cancel login, release credentials and stop only account-bound connections. */
    CompletionStage<Void> logout();

    /** Permanently stop authentication and release owned resources. Repeated calls are safe. */
    @Override
    void close();
}
