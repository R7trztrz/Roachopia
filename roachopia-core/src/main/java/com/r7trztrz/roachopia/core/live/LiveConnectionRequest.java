package com.r7trztrz.roachopia.core.live;

import java.util.Objects;

/**
 * A platform-local room reference. Credentials and ownership checks belong
 * to the adapter. An authenticated request must never silently become anonymous.
 *
 * @author Simon Tian
 */
public record LiveConnectionRequest(String roomId, Mode mode) {
    /**
     * Selects the identity used for joining, independent of the room's broadcast status.
     *
     * @author Simon Tian
     */
    public enum Mode {
        ANONYMOUS, AUTHENTICATED
    }

    public LiveConnectionRequest {
        roomId = Objects.requireNonNull(roomId, "roomId").strip();
        if (roomId.isEmpty()) {
            throw new IllegalArgumentException("Room ID must not be blank");
        }
        Objects.requireNonNull(mode, "mode");
    }
}
