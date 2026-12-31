package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SettlementObserver;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.InteractiveGifts;

import java.util.EnumMap;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Reserves one validated display per payment ID. Only the order book may release its value.
 *
 * @author Simon Tian
 */
final class InteractiveMapper implements SettlementObserver {
    private final EnumMap<DisplayOrder.Status, Long> statuses = new EnumMap<>(DisplayOrder.Status.class);
    private long delivered, reclassified, lateReclassifications;

    @Override
    public void delivered(GiftEvent event) {
        if (event.kind() == GiftKind.INTERACTIVE) delivered++;
    }

    @Override
    public void takenOver() {
        reclassified++;
    }

    @Override
    public void reclassified(long originalValue, long guardValue) {
        lateReclassifications++;
    }

    private long count(DisplayOrder.Status status) {
        return statuses.getOrDefault(status, 0L);
    }

    InteractiveGifts snapshot(long notifications, long guardDisplays) {
        return new InteractiveGifts(notifications, count(DisplayOrder.Status.SINGLE), delivered,
                count(DisplayOrder.Status.INVALID), count(DisplayOrder.Status.MISSING_ID),
                count(DisplayOrder.Status.IDENTITY_CONFLICT), count(DisplayOrder.Status.AMOUNT_CONFLICT),
                count(DisplayOrder.Status.COMBO), count(DisplayOrder.Status.BATCH),
                count(DisplayOrder.Status.MULTIPLE), count(DisplayOrder.Status.BLIND),
                guardDisplays, reclassified, lateReclassifications);
    }

    void accept(BilibiliCommand command, DisplayOrder display, CommandContext context, boolean guardDisplay) {
        statuses.merge(display.status(), 1L, Long::sum);
        if (guardDisplay || display.item().isEmpty()) return;
        var item = display.item().orElseThrow();
        var key = display.key().orElseThrow();
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, context.roomId(),
                Optional.of(key.orderId()), item.user(), command.receivedAt(), command.receivedAt());
        var gift = new GiftEvent(metadata, Long.toString(item.giftId()), item.name(), 1, item.value(),
                GiftPaymentType.PAID, GiftKind.INTERACTIVE, OptionalLong.empty());
        context.register(key, Optional.of(gift));
    }
}
