package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Optional;

/**
 * Optional in-memory paid message. Keep the original nonblank text out of logs.
 *
 * @author Simon Tian
 */
public record SuperChatInfo(Optional<String> message) implements GiftDetails {
    public static final SuperChatInfo EMPTY = new SuperChatInfo(Optional.empty());

    public SuperChatInfo {
        message = message.filter(text -> !text.isBlank());
    }

    @Override
    public String toString() {
        return "SuperChatInfo[redacted]";
    }
}
