package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import com.r7trztrz.roachopia.core.interaction.event.SuperChatInfo;

import java.time.Instant;
import java.util.Optional;

/**
 * A paid message on the worker side, before conversion to gold seeds.
 *
 * @author Simon Tian
 */
record SuperChatPayload(Optional<String> id, long yuan, LiveUser user, Optional<Instant> occurredAt,
                        SuperChatInfo info) implements CommandPayload {
    @Override
    public String toString() {
        return "SuperChatPayload[redacted]";
    }
}
