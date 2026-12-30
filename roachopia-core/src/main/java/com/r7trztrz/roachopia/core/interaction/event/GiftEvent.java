package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * One normalized gift entry. Both amounts are totals for the entire quantity,
 * in thousandths of a yuan. The adapter supplies the host-side value (for a
 * blind box, the opened reward) and resolves any receipts before submission.
 * Actual payment is optional and must never be inferred from the gift value.
 *
 * @author Simon Tian
 */
public record GiftEvent(LiveEventMetadata metadata, String giftId, String giftName, long quantity,
                        long totalValue, GiftPaymentType paymentType, GiftKind kind,
                        OptionalLong actualPaidAmount, Optional<GiftDetails> details) implements LiveEvent {

    /** Preserve callers that only know the event kind. */
    public GiftEvent(LiveEventMetadata metadata, String giftId, String giftName, long quantity,
                     long totalValue, GiftPaymentType paymentType, GiftKind kind, OptionalLong actualPaidAmount) {
        this(metadata, giftId, giftName, quantity, totalValue, paymentType, kind, actualPaidAmount,
                switch (kind) {
                    case BLIND_BOX -> Optional.of(BlindBoxInfo.EMPTY);
                    case SUPER_CHAT -> Optional.of(SuperChatInfo.EMPTY);
                    default -> Optional.empty();
                });
    }

    /** Ordinary gift without independent evidence of the amount paid. */
    public GiftEvent(LiveEventMetadata metadata, String giftId, String giftName, long quantity,
                     long totalValue, GiftPaymentType paymentType) {
        this(metadata, giftId, giftName, quantity, totalValue, paymentType, GiftKind.NORMAL, OptionalLong.empty());
    }

    public GiftEvent {
        Objects.requireNonNull(metadata, "metadata");
        giftId = Objects.requireNonNull(giftId, "giftId").strip();
        Objects.requireNonNull(giftName, "giftName");
        Objects.requireNonNull(paymentType, "paymentType");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(actualPaidAmount, "actualPaidAmount");
        Objects.requireNonNull(details, "details");
        boolean matches = switch (kind) {
            case BLIND_BOX -> details.orElse(null) instanceof BlindBoxInfo;
            case SUPER_CHAT -> details.orElse(null) instanceof SuperChatInfo;
            // Kind-only callers have no verified tier or settlement source.
            case GUARD -> details.isEmpty() || details.orElseThrow() instanceof GuardInfo;
            default -> details.isEmpty();
        };
        if (!matches) throw new IllegalArgumentException("Gift details must match the gift kind");
        if (giftId.isEmpty() || giftName.isBlank()) {
            throw new IllegalArgumentException("Gift ID and name must not be blank");
        }
        if (quantity <= 0 || totalValue < 0 || actualPaidAmount.orElse(0) < 0) {
            throw new IllegalArgumentException("Expected positive quantity and non-negative amounts");
        }
        if (paymentType == GiftPaymentType.FREE && actualPaidAmount.orElse(0) > 0) {
            throw new IllegalArgumentException("A free gift cannot have a positive payment");
        }
    }

    public Optional<BlindBoxInfo> blindBox() {
        return details.filter(BlindBoxInfo.class::isInstance).map(BlindBoxInfo.class::cast);
    }

    public Optional<SuperChatInfo> superChat() {
        return details.filter(SuperChatInfo.class::isInstance).map(SuperChatInfo.class::cast);
    }

    public Optional<GuardInfo> guard() {
        return details.filter(GuardInfo.class::isInstance).map(GuardInfo.class::cast);
    }

    /** Only confirmed paid gifts contribute their normalized value to the shared threshold. */
    public long interactionValue() {
        return paymentType == GiftPaymentType.PAID ? totalValue : 0;
    }
}
