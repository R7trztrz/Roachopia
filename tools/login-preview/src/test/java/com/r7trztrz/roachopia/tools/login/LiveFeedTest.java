package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.core.interaction.event.*;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Synthetic display overflow cannot change event counts or corrected income.
 *
 * @author Simon Tian
 */
class LiveFeedTest {
    private final UUID id = UUID.randomUUID();
    private final LiveEventMetadata metadata = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.empty(),
            LiveUser.identified("uid:213", "viewer"), Instant.EPOCH, Instant.EPOCH);

    @Test void boundedDisplayDropsOldestAndDrainsInBatches() {
        var feed = new LiveFeed();
        for (int i = 0; i < 1250; i++) feed.onEvent(id, new DanmakuEvent(metadata, "message " + i));
        assertEquals(250, feed.counts().dropped());
        assertEquals(1000, feed.counts().pending());
        var batch = feed.drain();
        assertEquals(50, batch.size());
        var first = LiveReadout.event(batch.get(0));
        assertTrue(first.contains("message 250"));
        assertTrue(first.contains("UID 213"));
        assertTrue(first.contains("viewer"));
        feed.clear();
        assertTrue(feed.drain().isEmpty());
        assertEquals(1250, feed.counts().identified());
        feed.close();
        feed.onEvent(id, batch.get(0));
        assertTrue(feed.drain().isEmpty());
    }

    @Test void paidDisplayUsesTotalAndRevenueKeepsCorrections() {
        var gift = new GiftEvent(metadata, "1", "sample", 2, 200, GiftPaymentType.PAID);
        var line = LiveReadout.event(gift);
        assertTrue(line.contains("sample ×2"));
        assertTrue(line.contains("200"));
        var revenue = new LiveDiagnostics.Revenue(Map.of(GiftKind.NORMAL, BigInteger.valueOf(200)),
                Map.of(GiftKind.NORMAL, BigInteger.valueOf(250)));
        assertTrue(LiveReadout.revenue(revenue).contains("200/250"));
    }
}
