package com.r7trztrz.roachopia.core.interaction.event;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Context of one logical event. A reliable message ID must distinguish entries in a batch.
 * If the provider cannot supply one, leave it absent instead of guessing from text or time.
 * Source and receiver clocks are independent of each other and of the simulation clock.
 *
 * @author Simon Tian
 */
public record LiveEventMetadata(LivePlatform platform, String roomId, Optional<String> messageId,
                                LiveUser user, Instant occurredAt, Instant receivedAt) {
    public LiveEventMetadata {
        Objects.requireNonNull(platform, "platform");
        roomId = Objects.requireNonNull(roomId, "roomId").strip();
        if (roomId.isEmpty()) {
            throw new IllegalArgumentException("Room ID must not be blank");
        }
        messageId = Objects.requireNonNull(messageId, "messageId").map(String::strip)
                .filter(value -> !value.isEmpty() && !value.equals("0"));
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(receivedAt, "receivedAt");
    }
}
