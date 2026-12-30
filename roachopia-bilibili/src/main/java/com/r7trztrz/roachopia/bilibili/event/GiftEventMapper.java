package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.EventKey;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.function.Consumer;

/**
 * Serial admission of validated ordinary gifts, independent of the wire format.
 *
 * @author Simon Tian
 */
final class GiftEventMapper {
    private final SessionOrders orders;

    GiftEventMapper(SessionOrders orders) {
        this.orders = orders;
    }

    void accept(BilibiliCommand command, String room, Consumer<LiveEvent> publish) {
        if (!(command.payload() instanceof GiftBatch batch) || batch.blind()) return;
        for (var item : batch.items()) {
            var valuation = GiftValuation.ordinary(item, orders);
            if (valuation.isEmpty()) continue;
            var amount = valuation.orElseThrow();
            // No verified cross-version transaction relationship yet.
            var key = item.transaction().map(tid ->
                    new EventKey(EventKey.Domain.GIFT, command.name() + ":" + tid, item.index()));
            var messageId = key.map(id -> id.transactionId() + ":" + id.itemIndex());
            var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, room, messageId, batch.user(),
                    batch.occurredAt().orElse(command.receivedAt()), command.receivedAt());
            String id = item.id() > 0 ? Long.toString(item.id()) : "unknown";
            String name = item.name() == null || item.name().isBlank() ? "Unknown gift" : item.name();
            var gift = new GiftEvent(metadata, id, name, item.quantity(), amount.value(), amount.type());
            boolean admitted = key.isPresent() ? orders.admitGift(gift, key.orElseThrow()) : orders.admit(gift);
            if (!admitted) continue;
            publish.accept(gift);
        }
    }
}
