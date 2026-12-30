package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.EventKey;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.BlindBoxInfo;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.BlindBoxes;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Gifts;

import java.util.OptionalLong;
import java.util.function.Consumer;

import static com.r7trztrz.roachopia.core.interaction.event.GiftKind.*;

/**
 * Serial admission of validated gifts, independent of the wire format.
 *
 * @author Simon Tian
 */
final class GiftEventMapper {
    private final SessionOrders orders;

    /**
     * Track wire entries separately from admitted events for each gift kind.
     *
     * @author Simon Tian
     */
    private static final class Counts {
        private long items, paid, free, unknown, invalidItems;

        void delivered(GiftEvent event) {
            switch (event.paymentType()) {
                case PAID -> paid++;
                case FREE -> free++;
                case UNKNOWN -> unknown++;
            }
        }
    }

    private final Counts ordinary = new Counts();
    private final Counts rewards = new Counts();
    private long missingIds, missingRewardPrices, missingBoxMetadata;
    private long decodeFailures, timestampFallbacks, blindBatches;

    Gifts snapshot(long v1, long v2) {
        return new Gifts(v1, v2, ordinary.items, ordinary.paid, ordinary.free, ordinary.unknown,
                missingIds, ordinary.invalidItems,
                decodeFailures, orders.amountConflicts(), timestampFallbacks, blindBatches);
    }

    BlindBoxes blindBoxes() {
        return new BlindBoxes(blindBatches, rewards.items, rewards.paid, rewards.free, rewards.unknown,
                missingRewardPrices, missingBoxMetadata, rewards.invalidItems);
    }

    GiftEventMapper(SessionOrders orders) {
        this.orders = orders;
    }

    void accept(BilibiliCommand command, String room, Consumer<LiveEvent> publish) {
        if (!(command.payload() instanceof GiftBatch batch)) {
            decodeFailures++;
            return;
        }
        var counts = batch.blind() ? rewards : ordinary;
        if (batch.blind()) {
            blindBatches++;
            if (batch.blindBox().orElseThrow().equals(BlindBoxInfo.EMPTY)) missingBoxMetadata++;
        }
        counts.items += batch.items().size() + batch.invalidItems();
        counts.invalidItems += batch.invalidItems();
        for (var item : batch.items()) {
            if (batch.blind() && item.price().isEmpty()) missingRewardPrices++;
            var valuation = GiftValuation.calculate(item, batch.blind(), orders);
            if (valuation.isEmpty()) {
                counts.invalidItems++;
                continue;
            }
            var amount = valuation.orElseThrow();
            // No verified cross-version transaction relationship yet.
            var key = item.transaction().map(tid ->
                    new EventKey(EventKey.Domain.GIFT, command.name() + ":" + tid, item.index()));
            var messageId = key.map(id -> id.transactionId() + ":" + id.itemIndex());
            var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, room, messageId, batch.user(),
                    batch.occurredAt().orElse(command.receivedAt()), command.receivedAt());
            String id = item.id() > 0 ? Long.toString(item.id()) : "unknown";
            String name = item.name() == null || item.name().isBlank() ? "Unknown gift" : item.name();
            var gift = new GiftEvent(metadata, id, name, item.quantity(), amount.value(), amount.type(),
                    batch.blind() ? BLIND_BOX : NORMAL, OptionalLong.empty(), batch.blindBox().map(box -> box));
            boolean admitted = key.isPresent() ? orders.admitGift(gift, key.orElseThrow()) : orders.admit(gift);
            if (!admitted) continue;
            if (key.isEmpty()) missingIds++;
            if (batch.occurredAt().isEmpty()) timestampFallbacks++;
            counts.delivered(gift);
            publish.accept(gift);
        }
    }
}
