package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import java.util.Objects;

/**
 * A verified provider identifier and its stable position within a batch.
 * Names, values, times and viewers must never participate in identity.
 *
 * @author Simon Tian
 */
public record EventKey(Domain domain, String transactionId, int itemIndex) {
    /**
     * Distinct ID namespaces. Normal and blind gifts share the gift namespace.
     *
     * @author Simon Tian
     */
    public enum Domain { DANMAKU, GIFT, SUPER_CHAT, GUARD, INTERACTIVE, ORDER }

    public EventKey {
        Objects.requireNonNull(domain);
        transactionId = transactionId.strip();
        if (transactionId.isEmpty() || transactionId.equals("0") || itemIndex < 0) {
            throw new IllegalArgumentException("Invalid event identity");
        }
    }

    @Override
    public String toString() {
        return "EventKey[domain=" + domain + ", itemIndex=" + itemIndex + "]";
    }
}
