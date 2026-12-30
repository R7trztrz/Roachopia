package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.interaction.event.*;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the aggregate-only listener used by opt-in live tests.
 *
 * @author Simon Tian
 */
class JoinProbeTest {
    @Test
    void separatesAllThreeSourcesAndSumsWithoutWrapping() {
        var probe = new JoinProbe();
        var id = UUID.randomUUID();
        probe.sessions.add(id);
        probe.resolvedRoom = "42";
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.empty(),
                LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
        probe.onEvent(id, new GiftEvent(metadata, "1", "normal", 1, 12000, GiftPaymentType.PAID));
        probe.onEvent(id, new GiftEvent(metadata, "2", "reward", 1, 53100, GiftPaymentType.PAID,
                GiftKind.BLIND_BOX, OptionalLong.empty()));
        probe.onEvent(id, new GiftEvent(metadata, "sc", "SC", 1, 80000, GiftPaymentType.PAID,
                GiftKind.SUPER_CHAT, OptionalLong.empty()));
        assertEquals(BigInteger.valueOf(12000), probe.gold);
        assertEquals(BigInteger.valueOf(53100), probe.boxGold);
        assertEquals(BigInteger.valueOf(80000), probe.superChatGold);
        assertEquals(BigInteger.valueOf(145100), probe.totalGold());
        probe.onEvent(id, new GiftEvent(metadata, "1", "normal", 1, Long.MAX_VALUE, GiftPaymentType.PAID));
        assertTrue(probe.totalGold().compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0);
        assertFalse(probe.invalidDelivery);
    }
}
