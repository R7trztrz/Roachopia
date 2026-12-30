package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Commands;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.HashMap;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.Map;

/**
 * Session-scoped routing and bounded counters. Only the serial dispatcher
 * mutates this object after verifying that the attempt is still joined.
 *
 * @author Simon Tian
 */
public final class CommandDispatcher {
    private static final int MAX_UNKNOWN_NAMES = 64;
    private final Map<String, Long> known = new HashMap<>();
    private final Map<String, Long> unknown = new HashMap<>();
    private long unknownCount;
    private long malformed;

    private long danmakuEvents;
    private long anonymousDanmaku;
    private long invalidDanmaku;
    private long timestampFallbacks;

    public void accept(BilibiliCommand command, String roomId, Consumer<LiveEvent> publish) {
        switch (command.type()) {
            case MALFORMED -> malformed++;
            case UNKNOWN -> {
                unknownCount++;
                String name = command.name();
                if (!name.isEmpty() && (unknown.size() < MAX_UNKNOWN_NAMES || unknown.containsKey(name))) {
                    unknown.merge(name, 1L, Long::sum);
                }
            }
            default -> {
                known.merge(command.name(), 1L, Long::sum);
                if (command.type() == BilibiliCommand.Type.DANMAKU) {
                    publishChat(command, roomId, publish);
                }
            }
        }
    }

    private void publishChat(BilibiliCommand command, String roomId, Consumer<LiveEvent> publish) {
        if (command.chat().isEmpty()) {
            invalidDanmaku++;
            return;
        }
        var chat = command.chat().orElseThrow();
        // No verified stable chat identifier is available from this envelope.
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, roomId, Optional.empty(), chat.user(),
                chat.occurredAt().orElse(command.receivedAt()), command.receivedAt());
        var event = new DanmakuEvent(metadata, chat.content());
        danmakuEvents++;
        if (chat.user().isAnonymous()) anonymousDanmaku++;
        if (chat.occurredAt().isEmpty()) timestampFallbacks++;
        publish.accept(event);
    }

    public Commands snapshot() {
        return new Commands(known, unknown, unknownCount, malformed,
                danmakuEvents, anonymousDanmaku, invalidDanmaku, timestampFallbacks);
    }
}
