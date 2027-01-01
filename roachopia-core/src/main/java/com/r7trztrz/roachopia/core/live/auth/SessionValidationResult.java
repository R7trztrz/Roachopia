package com.r7trztrz.roachopia.core.live.auth;

/**
 * Only VALID authorizes a new authenticated connection. Ambiguous failures leave
 * an established session intact until there is explicit evidence of invalidation.
 *
 * @author Simon Tian
 */
public enum SessionValidationResult {
    VALID, NETWORK, TIMEOUT, RATE_LIMITED, ACCESS_DENIED, PROTOCOL,
    SIGNED_OUT, CREDENTIALS_MISSING, IDENTITY_MISMATCH;

    public boolean expiresSession() {
        return this == SIGNED_OUT || this == CREDENTIALS_MISSING || this == IDENTITY_MISMATCH;
    }
}
