package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.SuperChats;

import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Converts each valid paid message once on the serial session dispatcher.
 *
 * @author Simon Tian
 */
final class SuperChatMapper {
    private static final long GOLD_PER_YUAN = 1_000L;
    private final SessionOrders orders;
    private long delivered, anonymous, missingIds, missingMessages, invalidMessages, timestampFallbacks;

    SuperChats snapshot(long standard, long japanese, long deletions) {
        return new SuperChats(standard, japanese, deletions, delivered, anonymous, missingIds,
                missingMessages, invalidMessages, timestampFallbacks);
    }

    SuperChatMapper(SessionOrders orders) {
        this.orders = orders;
    }

    void accept(BilibiliCommand command, String room, Consumer<LiveEvent> publish) {
        // Removing a displayed message is not a payment reversal.
        if (SuperChatDecoder.DELETE.equals(command.name())) return;
        if (!(command.payload() instanceof SuperChatPayload sc)) {
            invalidMessages++;
            return;
        }
        var value = orders.checkedTotal(sc.yuan(), GOLD_PER_YUAN);
        if (value.isEmpty()) {
            invalidMessages++;
            return;
        }

        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, room, sc.id(), sc.user(),
                sc.occurredAt().orElse(command.receivedAt()), command.receivedAt());
        var event = new GiftEvent(metadata, "super_chat", "Super Chat", 1, value.getAsLong(),
                GiftPaymentType.PAID, GiftKind.SUPER_CHAT, OptionalLong.empty(), Optional.of(sc.info()));
        // The kind selects a shared identity domain for both language variants.
        if (!orders.admit(event)) return;
        delivered++;
        if (sc.user().isAnonymous()) anonymous++;
        if (sc.id().isEmpty()) missingIds++;
        if (sc.info().message().isEmpty()) missingMessages++;
        if (sc.occurredAt().isEmpty()) timestampFallbacks++;
        publish.accept(event);
    }
}
