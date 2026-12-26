package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Objects;

/**
 * One gift entry, possibly one of several in a single platform message.
 * Total value is already aggregated across the quantity, in thousandths of a yuan.
 * Non-monetary currencies are not convertible by default.
 *
 * @author Simon Tian
 */
public record GiftEvent(LiveEventMetadata metadata, String giftId, String giftName, long quantity,
                        long totalValue, GiftPaymentType paymentType) implements LiveEvent {
    public GiftEvent {
        Objects.requireNonNull(metadata, "metadata");
        giftId = Objects.requireNonNull(giftId, "giftId").strip();
        Objects.requireNonNull(giftName, "giftName");
        Objects.requireNonNull(paymentType, "paymentType");
        if (giftId.isEmpty() || giftName.isBlank()) {
            throw new IllegalArgumentException("Gift ID and name must not be blank");
        }
        if (quantity <= 0 || totalValue < 0) {
            throw new IllegalArgumentException("Expected positive quantity and non-negative total value");
        }
    }

    /** Only confirmed payments contribute to the default monetary threshold. */
    public long paidValue() {
        return paymentType == GiftPaymentType.PAID ? totalValue : 0;
    }
}
