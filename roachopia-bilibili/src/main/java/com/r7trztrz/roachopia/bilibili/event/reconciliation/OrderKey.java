package com.r7trztrz.roachopia.bilibili.event.reconciliation;

/**
 * Canonical ID shared by verified related notifications in a single session.
 * The caller must establish the relationship before constructing this key.
 *
 * @author Simon Tian
 */
public record OrderKey(String orderId) {
    public OrderKey {
        orderId = orderId.strip();
        if (orderId.isEmpty() || orderId.equals("0")) throw new IllegalArgumentException("Missing order ID");
    }

    EventKey settlementKey() {
        return new EventKey(EventKey.Domain.ORDER, orderId, 0);
    }

    @Override
    public String toString() {
        return "OrderKey[redacted]";
    }
}
