package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SettlementObserver;
import com.r7trztrz.roachopia.core.interaction.event.*;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies overflow-safe accounting and immutable snapshots.
 *
 * @author Simon Tian
 */
class RevenueTrackerTest {
    @Test
    void ignoresUnpaidValuesAndKeepsBothViewsIndependent() {
        var tracker = new RevenueTracker(SettlementObserver.NONE);
        var meta = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.empty(),
                LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
        for (var type : GiftPaymentType.values()) {
            tracker.delivered(new GiftEvent(meta, "1", "gift", 1, Long.MAX_VALUE, type));
        }
        var before = tracker.snapshot();
        tracker.delivered(new GiftEvent(meta, "1", "gift", 1, 1, GiftPaymentType.PAID));
        tracker.corrected(GiftKind.NORMAL, -1);
        var after = tracker.snapshot();
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE), before.deliveredGold());
        assertEquals(BigInteger.ONE.shiftLeft(63), after.deliveredGold());
        assertEquals(before.deliveredGold(), after.correctedGold());
        assertThrows(UnsupportedOperationException.class, () -> before.corrected().clear());
        assertEquals(BigInteger.ZERO, after.delivered().get(GiftKind.INTERACTIVE));
    }
}
