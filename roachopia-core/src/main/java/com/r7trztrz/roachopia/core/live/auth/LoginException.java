package com.r7trztrz.roachopia.core.live.auth;

import java.util.Objects;

/**
 * Stable, localizable login failure without provider messages, request URLs or causes.
 *
 * @author Simon Tian
 */
public final class LoginException extends RuntimeException {
    /**
     * Exhausted retries retain the original failure category.
     *
     * @author Simon Tian
     */
    public enum Reason {
        NETWORK,
        TIMEOUT,
        RATE_LIMITED,
        ACCESS_DENIED,
        QR_EXPIRED,
        IDENTITY_MISMATCH,
        PROTOCOL
    }

    private final Reason reason;

    public LoginException(Reason reason) {
        super(Objects.requireNonNull(reason, "reason").name(), null);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
