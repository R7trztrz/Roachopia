package com.r7trztrz.roachopia.core.live;

import java.util.Objects;

/**
 * Terminal connection failure. Only a stable reason crosses the adapter boundary,
 * keeping provider responses and session credentials out of UI diagnostics.
 *
 * @author Simon Tian
 */
public final class LiveConnectionException extends RuntimeException {
    /**
     * Platform-independent reasons for the presentation layer to localize.
     *
     * @author Simon Tian
     */
    public enum Reason {
        ROOM_NOT_FOUND,
        ACCESS_DENIED,
        RATE_LIMITED,
        LOGIN_REQUIRED,
        LOGIN_EXPIRED,
        LOGIN_UNVERIFIED,
        ROOM_NOT_OWNED,
        ROOM_OWNERSHIP_UNKNOWN,
        NETWORK,
        TIMEOUT,
        PROTOCOL
    }

    private final Reason reason;
    private final boolean retriesExhausted;

    public LiveConnectionException(Reason reason) {
        this(reason, false);
    }

    public LiveConnectionException(Reason reason, boolean retriesExhausted) {
        super(Objects.requireNonNull(reason, "reason").name());
        this.reason = reason;
        this.retriesExhausted = retriesExhausted;
    }

    public boolean retriesExhausted() {
        return retriesExhausted;
    }

    public Reason reason() {
        return reason;
    }
}
