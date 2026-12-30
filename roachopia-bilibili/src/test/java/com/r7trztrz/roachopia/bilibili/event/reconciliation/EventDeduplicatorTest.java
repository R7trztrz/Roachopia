package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.*;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static com.r7trztrz.roachopia.bilibili.event.reconciliation.EventKey.Domain.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers ID namespaces, missing IDs, batch replay and diagnostic redaction.
 *
 * @author Simon Tian
 */
class EventDeduplicatorTest {
    private final EventDeduplicator history = new EventDeduplicator(ReconciliationPolicy.DEFAULT, () -> 0);

    private DanmakuEvent chat(String id) {
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.ofNullable(id),
                LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
        return new DanmakuEvent(metadata, "same");
    }

    @Test
    void requiresReliableIdentity() {
        assertTrue(history.admit(chat(null)));
        assertTrue(history.admit(chat("0")));
        assertTrue(history.admit(chat("abc")));
        assertFalse(history.admit(chat("abc")));
        assertEquals(2, history.missingIds());
        assertEquals(1, history.duplicateDanmaku());
    }

    @Test
    void retainsIndependentBatchPositionsAndNamespaces() {
        for (int index = 0; index < 2; index++) {
            assertTrue(history.admit(new EventKey(GIFT, "order", index)));
            assertFalse(history.admit(new EventKey(GIFT, "order", index)));
        }
        assertTrue(history.admit(new EventKey(SUPER_CHAT, "order", 0)));
        assertTrue(history.admit(chat("order")));
        assertEquals(2, history.duplicateGifts());
    }

    @Test
    void sharesGiftCapacityWithoutEvictingChat() {
        var ttl = Duration.ofSeconds(10);
        var tiny = new EventDeduplicator(new ReconciliationPolicy(1, ttl, 1, ttl, 1, ttl, 1, ttl), () -> 0);
        tiny.admit(chat("a"));
        tiny.admit(new EventKey(GIFT, "a", 0));
        tiny.admit(new EventKey(GUARD, "a", 0));
        assertEquals(1, tiny.evicted());
        assertFalse(tiny.admit(chat("a")));
        assertTrue(tiny.admit(new EventKey(GIFT, "a", 0)));
    }

    @Test
    void rejectsPlaceholderKeysAndRedactsOrderIds() {
        assertThrows(IllegalArgumentException.class, () -> new OrderKey("0"));
        assertThrows(IllegalArgumentException.class, () -> new EventKey(GIFT, "id", -1));
        var order = new OrderKey("secret");
        assertFalse(order.toString().contains("secret"));
        assertFalse(order.settlementKey().toString().contains("secret"));
    }
}
