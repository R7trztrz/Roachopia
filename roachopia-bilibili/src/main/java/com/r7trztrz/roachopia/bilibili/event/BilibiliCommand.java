package com.r7trztrz.roachopia.bilibili.event;

import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable command classification passed from the worker to the session.
 * Never retain the provider JSON or the suffix of a command name.
 *
 * @author Simon Tian
 */
public record BilibiliCommand(Type type, String name, Instant receivedAt) {
    private static final Pattern SAFE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

    /**
     * Wire command families. Recognized does not imply a payable event.
     *
     * @author Simon Tian
     */
    public enum Type {
        DANMAKU, GIFT, COMBO, SUPER_CHAT, GUARD, INTERACTIVE, ROOM_STATUS, NOTICE, UNKNOWN, MALFORMED
    }

    public BilibiliCommand {
        Objects.requireNonNull(type);
        Objects.requireNonNull(receivedAt);
        if (!SAFE.matcher(name).matches()) name = "";
    }
}
