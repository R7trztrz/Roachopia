package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;

/**
 * Permitted transitions for a verified common order ID. Unrelated gift kinds
 * never gain priority just because enum constants happen to be adjacent.
 *
 * @author Simon Tian
 */
enum OrderEvidence {
    INTERACTIVE_DISPLAY, GUARD_PURCHASE, GUARD_RECEIPT, OTHER;

    static OrderEvidence of(GiftEvent event, boolean receipt) {
        if (event.kind() == GiftKind.GUARD) return receipt ? GUARD_RECEIPT : GUARD_PURCHASE;
        if (event.kind() == GiftKind.INTERACTIVE) return INTERACTIVE_DISPLAY;
        return OTHER;
    }

    boolean supersedes(OrderEvidence previous) {
        return switch (this) {
            case GUARD_PURCHASE -> previous == INTERACTIVE_DISPLAY;
            case GUARD_RECEIPT -> previous == INTERACTIVE_DISPLAY || previous == GUARD_PURCHASE;
            default -> false;
        };
    }
}
