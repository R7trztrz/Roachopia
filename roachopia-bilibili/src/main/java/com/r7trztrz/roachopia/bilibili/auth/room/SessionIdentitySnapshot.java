package com.r7trztrz.roachopia.bilibili.auth.room;

import java.util.Objects;
import java.util.UUID;

/**
 * Credential-free identity bound to exactly one login lifetime.
 *
 * @author Simon Tian
 */
public record SessionIdentitySnapshot(UUID sessionId, String userId) {
    public SessionIdentitySnapshot {
        Objects.requireNonNull(sessionId);
        if (!userId.matches("[1-9][0-9]*")) throw new IllegalArgumentException("Invalid account");
    }

    @Override public String toString() { return "SessionIdentitySnapshot[redacted]"; }
}
