package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable command classification passed from the worker to the session.
 * Never retain the provider JSON or the suffix of a command name.
 *
 * @author Simon Tian
 */
public record BilibiliCommand(Type type, String name, Instant receivedAt, CommandPayload payload) {
    private static final Pattern SAFE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

    /**
     * Wire command families. Recognized does not imply a payable event.
     *
     * @author Simon Tian
     */
    public enum Type {
        DANMAKU, GIFT, COMBO, SUPER_CHAT, GUARD, INTERACTIVE, ROOM_STATUS, NOTICE, UNKNOWN, MALFORMED
    }

    /**
     * Transient parsed chat. An absent timestamp requires a counted fallback.
     *
     * @author Simon Tian
     */
    public record Chat(String content, LiveUser user, Optional<Instant> occurredAt) implements CommandPayload {
        @Override
        public String toString() {
            return "Chat[redacted]";
        }
    }

    /**
     * An absent room ID delegates routing to the acknowledged transport.
     *
     * @author Simon Tian
     */
    public record RoomStatus(LiveRoomStatus status, Optional<String> roomId) implements CommandPayload {}

    public BilibiliCommand {
        Objects.requireNonNull(payload);
        if (payload instanceof Chat && type != Type.DANMAKU
                || payload instanceof GiftBatch && type != Type.GIFT
                || payload instanceof SuperChatPayload && type != Type.SUPER_CHAT
                || payload instanceof GuardPayload && type != Type.GUARD
                || payload instanceof RoomStatus && type != Type.ROOM_STATUS
                || payload instanceof DisplayOrder && type != Type.INTERACTIVE) {
            throw new IllegalArgumentException("Unexpected command payload");
        }
        Objects.requireNonNull(type);
        Objects.requireNonNull(receivedAt);
        if (!SAFE.matcher(name).matches()) name = "";
    }
}
