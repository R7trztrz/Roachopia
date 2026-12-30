package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.ReconciliationPolicy;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Commands;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.SuperChats;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.BlindBoxes;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Gifts;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Reconciliation;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;

/**
 * Session-scoped routing and bounded counters. Only the serial dispatcher
 * mutates this object after verifying that the attempt is still joined.
 *
 * @author Simon Tian
 */
public final class CommandDispatcher implements AutoCloseable {
    private static final int MAX_UNKNOWN_NAMES = 64;
    private final SessionOrders orders;
    private final GiftEventMapper gifts;
    private final SuperChatMapper superChats;
    private final Map<String, Long> known = new HashMap<>();
    private final Map<String, Long> unknown = new HashMap<>();
    private long unknownCount;
    private long malformed;

    private long danmakuEvents;
    private long anonymousDanmaku;
    private long invalidDanmaku;
    private long timestampFallbacks;

    public CommandDispatcher(ScheduledExecutorService dispatcher) {
        orders = new SessionOrders(ReconciliationPolicy.DEFAULT, System::nanoTime, dispatcher);
        gifts = new GiftEventMapper(orders);
        superChats = new SuperChatMapper(orders);
    }

    public Gifts gifts() {
        return gifts.snapshot(known.getOrDefault("SEND_GIFT", 0L), known.getOrDefault("SEND_GIFT_V2", 0L));
    }

    public BlindBoxes blindBoxes() {
        return gifts.blindBoxes();
    }

    public SuperChats superChats() {
        return superChats.snapshot(known.getOrDefault("SUPER_CHAT_MESSAGE", 0L),
                known.getOrDefault("SUPER_CHAT_MESSAGE_JPN", 0L), known.getOrDefault(SuperChatDecoder.DELETE, 0L));
    }

    public Reconciliation reconciliation() {
        return orders.snapshot();
    }

    @Override
    public void close() {
        orders.close();
    }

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
                } else if (command.type() == BilibiliCommand.Type.GIFT) {
                    gifts.accept(command, roomId, publish);
                } else if (command.type() == BilibiliCommand.Type.SUPER_CHAT) {
                    superChats.accept(command, roomId, publish);
                }
            }
        }
    }

    private void publishChat(BilibiliCommand command, String roomId, Consumer<LiveEvent> publish) {
        if (!(command.payload() instanceof BilibiliCommand.Chat chat)) {
            invalidDanmaku++;
            return;
        }
        // No verified stable chat identifier is available from this envelope.
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, roomId, Optional.empty(), chat.user(),
                chat.occurredAt().orElse(command.receivedAt()), command.receivedAt());
        var event = new DanmakuEvent(metadata, chat.content());
        if (!orders.admit(event)) return;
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
