package com.r7trztrz.roachopia.core.live.auth;

import java.util.Objects;
import java.util.Optional;

/**
 * Atomic view of authentication. QR material is transient and never stored here.
 * Expiration has dedicated states, distinct from a failed login attempt.
 *
 * @author Simon Tian
 */
public record LoginSnapshot(LoginState state, Optional<LoginIdentity> identity,
                            Optional<LoginException.Reason> failure) {
    public LoginSnapshot {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(failure, "failure");
        if ((state == LoginState.LOGGED_IN) != identity.isPresent()
                || (state == LoginState.FAILED) != failure.isPresent()
                || failure.orElse(null) == LoginException.Reason.QR_EXPIRED) {
            throw new IllegalArgumentException("Inconsistent login snapshot");
        }
    }

    public static LoginSnapshot of(LoginState state) {
        return new LoginSnapshot(state, Optional.empty(), Optional.empty());
    }

    public static LoginSnapshot loggedIn(LoginIdentity identity) {
        return new LoginSnapshot(LoginState.LOGGED_IN, Optional.of(identity), Optional.empty());
    }

    public static LoginSnapshot failed(LoginException.Reason reason) {
        return new LoginSnapshot(LoginState.FAILED, Optional.empty(), Optional.of(reason));
    }
}
