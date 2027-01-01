package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.auth.room.SessionIdentitySnapshot;

import java.util.Objects;

/**
 * One attempt uses either an explicit guest or the verified account of one login lifetime.
 *
 * @author Simon Tian
 */
public sealed interface JoinIdentity {
    /**
     * Guest sessions have no account identifier.
     *
     * @author Simon Tian
     */
    record Anonymous() implements JoinIdentity {}

    /**
     * Device identifiers and credentials stay out of the plan.
     *
     * @author Simon Tian
     */
    record Authenticated(SessionIdentitySnapshot snapshot) implements JoinIdentity {
        public Authenticated {
            Objects.requireNonNull(snapshot);
            if (Long.parseLong(snapshot.userId()) <= 0) throw new IllegalArgumentException("Invalid account");
        }

        @Override public String toString() { return "Authenticated[redacted]"; }
    }
}
