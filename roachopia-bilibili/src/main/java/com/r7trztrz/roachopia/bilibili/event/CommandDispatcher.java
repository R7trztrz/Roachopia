package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.ReconciliationPolicy;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Commands;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.RoomStatuses;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.SuperChats;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.BlindBoxes;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Gifts;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Guards;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.InteractiveGifts;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Revenue;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Reconciliation;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.live.LiveSession;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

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
    private final GuardMapper guards;
    private final RevenueTracker revenue;
    private final InteractiveMapper interactive = new InteractiveMapper();
    private final Map<String, Long> known = new HashMap<>();
    private final Map<String, Long> unknown = new HashMap<>();
    private long unknownCount;
    private long malformed;
    private long transitions;
    private long duplicateStatuses;
    private long roomMismatches;
    private long invalidStatuses;
    private boolean closed;

    private long danmakuEvents;
    private long anonymousDanmaku;
    private long invalidDanmaku;
    private long timestampFallbacks;

    public CommandDispatcher(ScheduledExecutorService dispatcher) {
        this(dispatcher, ReconciliationPolicy.DEFAULT, System::nanoTime, Boolean.getBoolean("roachopia.dev"));
    }

    CommandDispatcher(ScheduledExecutorService dispatcher, ReconciliationPolicy policy, LongSupplier clock,
                      boolean development) {
        guards = new GuardMapper(development, policy, clock);
        revenue = new RevenueTracker(guards, interactive);
        orders = new SessionOrders(policy, clock, dispatcher, revenue);
        gifts = new GiftEventMapper(orders);
        superChats = new SuperChatMapper(orders);
    }

    public RoomStatuses roomStatuses(long synchronizations) {
        return new RoomStatuses(known.getOrDefault("LIVE", 0L), known.getOrDefault("PREPARING", 0L),
                transitions, duplicateStatuses, roomMismatches, invalidStatuses, synchronizations);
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

    public Guards guards() {
        return guards.snapshot(known.getOrDefault("GUARD_BUY", 0L), known.getOrDefault("USER_TOAST_MSG", 0L),
                known.getOrDefault("USER_TOAST_MSG_V2", 0L), revenue());
    }

    public InteractiveGifts interactiveGifts() {
        return interactive.snapshot(known.getOrDefault("REVENUE_DISPLAY_EFFECT", 0L), guards.displayEchoes());
    }

    public Revenue revenue() {
        return revenue.snapshot();
    }

    public Reconciliation reconciliation() {
        return orders.snapshot();
    }

    @Override
    public void close() {
        closed = true;
        orders.close();
        guards.close();
    }

    /** Bind once per successful join, never once per packet. */
    public Consumer<BilibiliCommand> bind(LiveSession.Attempt attempt) {
        var context = new CommandContext(attempt, orders, revenue);
        return command -> accept(command, context);
    }

    private void accept(BilibiliCommand command, CommandContext context) {
        if (closed || !context.active()) return;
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
                if (command.type() == BilibiliCommand.Type.ROOM_STATUS) {
                    updateRoom(command.payload(), context);
                } else if (command.type() == BilibiliCommand.Type.DANMAKU) {
                    publishChat(command, context);
                } else if (command.type() == BilibiliCommand.Type.GIFT) {
                    gifts.accept(command, context);
                } else if (command.type() == BilibiliCommand.Type.SUPER_CHAT) {
                    superChats.accept(command, context);
                } else if (command.type() == BilibiliCommand.Type.GUARD) {
                    guards.accept(command, context);
                } else if (command.payload() instanceof DisplayOrder effect) {
                    boolean guardDisplay = effect.key().filter(orders::knownGuard).isPresent();
                    if (guardDisplay) guards.recordEcho();
                    interactive.accept(command, effect, context, guardDisplay);
                }
            }
        }
    }

    private void updateRoom(CommandPayload payload, CommandContext context) {
        if (!(payload instanceof BilibiliCommand.RoomStatus room)) {
            invalidStatuses++;
        } else if (!room.roomId().orElse(context.roomId()).equals(context.roomId())) {
            roomMismatches++;
        } else if (context.updateRoomStatus(room.status())) {
            transitions++;
        } else {
            duplicateStatuses++;
        }
    }

    private void publishChat(BilibiliCommand command, CommandContext context) {
        if (!(command.payload() instanceof BilibiliCommand.Chat chat)) {
            invalidDanmaku++;
            return;
        }
        // No verified stable chat identifier is available from this envelope.
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, context.roomId(), Optional.empty(), chat.user(),
                chat.occurredAt().orElse(command.receivedAt()), command.receivedAt());
        var event = new DanmakuEvent(metadata, chat.content());
        if (!orders.admit(event)) return;
        danmakuEvents++;
        if (chat.user().isAnonymous()) anonymousDanmaku++;
        if (chat.occurredAt().isEmpty()) timestampFallbacks++;
        context.publish(event);
    }

    public Commands snapshot() {
        return new Commands(known, unknown, unknownCount, malformed,
                danmakuEvents, anonymousDanmaku, invalidDanmaku, timestampFallbacks);
    }
}
