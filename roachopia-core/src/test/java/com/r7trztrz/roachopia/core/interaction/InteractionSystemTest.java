package com.r7trztrz.roachopia.core.interaction;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises independent counters, crossing attribution and large gift values without a live connection.
 *
 * @author Simon Tian
 */
class InteractionSystemTest {
    private final LiveEventMetadata viewer = metadata(LiveUser.identified("uid:10", null));
    private final DanmakuEvent chat = new DanmakuEvent(viewer, "hello");

    private LiveEventMetadata metadata(LiveUser user) {
        return new LiveEventMetadata(LivePlatform.SIMULATOR, "room", Optional.empty(), user, Instant.EPOCH, Instant.EPOCH);
    }

    private GiftEvent paid(long amount) {
        return new GiftEvent(viewer, "ticket", "ticket", 2, amount, GiftPaymentType.PAID);
    }

    @Test
    void defaultsConvertOneChatOrOneGoldSeedToOneRequestUnit() {
        var system = new InteractionSystem(InteractionRules.DEFAULT);
        assertEquals(1, system.accept(chat).orElseThrow().count());
        assertEquals(1, system.accept(chat).orElseThrow().count());
        assertEquals(1, system.accept(paid(1)).orElseThrow().count());
        assertEquals(200, system.accept(paid(200)).orElseThrow().count());
        assertEquals(Long.MAX_VALUE, system.accept(paid(Long.MAX_VALUE)).orElseThrow().count());
    }

    @Test
    void onlyTheCrossingViewerReceivesCreditAndCountersKeepIndependentRemainders() {
        var system = new InteractionSystem(new InteractionRules(2, 100));
        assertTrue(system.accept(chat).isEmpty());
        assertTrue(system.accept(paid(90)).isEmpty());
        var anonymous = metadata(LiveUser.anonymous());
        var trigger = new DanmakuEvent(anonymous, "hello");
        var request = system.accept(trigger).orElseThrow();
        assertEquals(SpawnOrigin.from(trigger), request.origin());
        assertTrue(request.origin().userId().isEmpty());
        var gift = new GiftEvent(anonymous, "g", "gift", 1, 211, GiftPaymentType.PAID);
        var batch = system.accept(gift).orElseThrow();
        assertEquals(3, batch.count());
        assertEquals(SpawnOrigin.from(gift), batch.origin());
        assertTrue(system.accept(chat).isEmpty());
        assertTrue(system.accept(paid(98)).isEmpty());
        assertEquals(1, system.accept(paid(1)).orElseThrow().count());
    }

    @Test
    void creditsHostValueOnceEvenWhenTheViewerPaidLess() {
        var system = new InteractionSystem(new InteractionRules(1, 100));
        var gift = new GiftEvent(viewer, "flower", "flower", 2, 2_000, GiftPaymentType.PAID,
                GiftKind.NORMAL, OptionalLong.of(1_200));
        assertEquals(1_200, gift.actualPaidAmount().orElseThrow());
        assertEquals(20, system.accept(gift).orElseThrow().count());
    }

    @Test
    void blindBoxCreditsTheRewardRegardlessOfPurchaseCost() {
        var system = new InteractionSystem(new InteractionRules(1, 1_000));
        var reward = new GiftEvent(viewer, "reward", "reward", 1, 50_000, GiftPaymentType.PAID,
                GiftKind.BLIND_BOX, OptionalLong.of(1_000));
        assertEquals(50, system.accept(reward).orElseThrow().count());
        var lowValue = new GiftEvent(viewer, "reward", "reward", 1, 50, GiftPaymentType.PAID,
                GiftKind.BLIND_BOX, OptionalLong.of(1_000));
        assertTrue(system.accept(lowValue).isEmpty());
        assertEquals(1, system.accept(paid(950)).orElseThrow().count());
    }

    @Test
    void allGiftKindsShareProgressAndOnlyTheCrossingViewerGetsCredit() {
        var system = new InteractionSystem(new InteractionRules(1, 1_000));
        for (var kind : new GiftKind[]{GiftKind.NORMAL, GiftKind.BLIND_BOX, GiftKind.SUPER_CHAT, GiftKind.GUARD}) {
            var gift = new GiftEvent(viewer, "g", "gift", 1, 225, GiftPaymentType.PAID, kind, OptionalLong.empty());
            assertTrue(system.accept(gift).isEmpty());
        }
        var anonymous = metadata(LiveUser.anonymous());
        var trigger = new GiftEvent(anonymous, "g", "gift", 1, 150, GiftPaymentType.PAID,
                GiftKind.INTERACTIVE, OptionalLong.empty());
        var request = system.accept(trigger).orElseThrow();
        assertEquals(1, request.count());
        assertEquals(SpawnOrigin.from(trigger), request.origin());
        assertTrue(request.origin().userId().isEmpty());
        assertEquals(1, system.accept(paid(950)).orElseThrow().count());
    }

    @Test
    void actualPaymentIsNeverAFallbackForMissingInteractionValue() {
        var system = new InteractionSystem(InteractionRules.DEFAULT);
        var gift = new GiftEvent(viewer, "g", "gift", 1, 0, GiftPaymentType.PAID,
                GiftKind.BLIND_BOX, OptionalLong.of(Long.MAX_VALUE));
        assertTrue(system.accept(gift).isEmpty());
    }

    @Test
    void ignoresNonPaymentsWithoutResettingProgress() {
        var system = new InteractionSystem(new InteractionRules(1, 5));
        assertTrue(system.accept(paid(4)).isEmpty());
        for (var type : new GiftPaymentType[]{GiftPaymentType.FREE, GiftPaymentType.UNKNOWN}) {
            assertTrue(system.accept(new GiftEvent(viewer, "ticket", "ticket", 1, 100, type)).isEmpty());
        }
        assertEquals(1, system.accept(paid(1)).orElseThrow().count());
    }

    @Test
    void changingOneThresholdOnlyResetsItsOwnProgress() {
        var system = new InteractionSystem(new InteractionRules(3, 100));
        assertTrue(system.accept(chat).isEmpty());
        assertTrue(system.accept(paid(90)).isEmpty());
        system.configure(new InteractionRules(2, 100));
        assertTrue(system.accept(chat).isEmpty());
        assertEquals(1, system.accept(paid(11)).orElseThrow().count());
        system.configure(new InteractionRules(2, 2));
        assertTrue(system.accept(paid(1)).isEmpty());
        assertEquals(1, system.accept(chat).orElseThrow().count());
    }

    @Test
    void avoidsOverflowWhenCombiningLargeGiftAndEarlierRemainder() {
        var system = new InteractionSystem(new InteractionRules(1, Long.MAX_VALUE));
        assertTrue(system.accept(paid(Long.MAX_VALUE - 1)).isEmpty());
        assertEquals(1, system.accept(paid(Long.MAX_VALUE)).orElseThrow().count());
        assertEquals(1, system.accept(paid(1)).orElseThrow().count());
    }

    @Test
    void requiresPositiveThresholds() {
        assertThrows(IllegalArgumentException.class, () -> new InteractionRules(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new InteractionRules(1, -1));
    }
}
