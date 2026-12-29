package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Objects;

/**
 * One chat message. Preserve the exact text for in-memory rules while keeping it out of diagnostics.
 *
 * @author Simon Tian
 */
public record DanmakuEvent(LiveEventMetadata metadata, String content) implements LiveEvent {
    public DanmakuEvent {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(content, "content");
    }

    @Override
    public String toString() {
        return "DanmakuEvent[platform=" + metadata.platform() + ", roomId=" + metadata.roomId() + "]";
    }
}
