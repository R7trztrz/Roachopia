package com.r7trztrz.roachopia.core.interaction.event;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the live interaction contract without network access or a desktop.
 *
 * @author Simon Tian
 */
class LiveEventTest {
    private static final Instant RECEIVED = Instant.parse("2026-01-01T00:00:00Z");
    private static final LiveUser VIEWER = LiveUser.identified("uid:123", "Simon");
    private static final LiveEventMetadata METADATA = new LiveEventMetadata(
            LivePlatform.BILIBILI, "4000000001", Optional.of("batch:1"), VIEWER, RECEIVED, RECEIVED);

    @ParameterizedTest
    @EnumSource(GuardLevel.class)
    void guardDetailsDoNotOverrideTheOrderTotal(GuardLevel level) {
        var info = new GuardInfo(level, Optional.of(" month "), OptionalLong.of(198000), GuardSettlement.CONFIRMED);
        var gift = new GiftEvent(METADATA, "guard", "Guard", 12, 2016000, GiftPaymentType.PAID,
                GiftKind.GUARD, OptionalLong.empty(), Optional.of(info));
        assertEquals(info, gift.guard().orElseThrow());
        assertEquals("month", info.unit().orElseThrow());
        assertEquals(2016000, gift.interactionValue());
        assertTrue(gift.actualPaidAmount().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new GiftEvent(METADATA, "sc", "SC", 1, 100,
                GiftPaymentType.PAID, GiftKind.SUPER_CHAT, OptionalLong.empty(), Optional.of(info)));
    }

    @Test
    void guardMetadataCanBePartialWithoutInventingATier() {
        var info = new GuardInfo(GuardLevel.CAPTAIN, Optional.of(" "), OptionalLong.empty(), GuardSettlement.FALLBACK);
        assertTrue(info.unit().isEmpty());
        assertTrue(new GiftEvent(METADATA, "guard", "Guard", 1, 100, GiftPaymentType.PAID,
                GiftKind.GUARD, OptionalLong.empty()).guard().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new GuardInfo(GuardLevel.CAPTAIN, Optional.empty(),
                OptionalLong.of(-1), GuardSettlement.FALLBACK));
        assertThrows(IllegalArgumentException.class, () -> new GiftEvent(METADATA, "guard", "Guard", 1, 100,
                GiftPaymentType.PAID, GiftKind.GUARD, OptionalLong.empty(), Optional.of(SuperChatInfo.EMPTY)));
    }

    @Test
    void paidMessageIsTransientAndMustMatchTheKind() {
        var info = new SuperChatInfo(Optional.of("private message"));
        var gift = new GiftEvent(METADATA, "sc", "SC", 1, 30000, GiftPaymentType.PAID,
                GiftKind.SUPER_CHAT, OptionalLong.empty(), Optional.of(info));
        assertEquals(info, gift.superChat().orElseThrow());
        assertTrue(gift.blindBox().isEmpty());
        assertFalse(gift.toString().contains("private message"));
        assertEquals(SuperChatInfo.EMPTY, new SuperChatInfo(Optional.of(" ")));
        assertThrows(IllegalArgumentException.class, () -> new GiftEvent(METADATA, "sc", "SC", 1, 30000,
                GiftPaymentType.PAID, GiftKind.BLIND_BOX, OptionalLong.empty(), Optional.of(info)));
    }

    @Test
    void separatesRewardValueFromOptionalBoxFields() {
        var box = new BlindBoxInfo(Optional.of(" 42 "), Optional.of(" "), OptionalLong.of(5000));
        var event = new GiftEvent(METADATA, "1", "reward", 2, 500, GiftPaymentType.PAID,
                GiftKind.BLIND_BOX, OptionalLong.empty(), Optional.of(box));
        assertEquals("42", box.giftId().orElseThrow());
        assertTrue(box.giftName().isEmpty());
        assertTrue(event.actualPaidAmount().isEmpty());
        assertEquals(500, event.interactionValue());
        assertEquals(BlindBoxInfo.EMPTY, new GiftEvent(METADATA, "1", "reward", 1, 0,
                GiftPaymentType.UNKNOWN, GiftKind.BLIND_BOX, OptionalLong.empty()).blindBox().orElseThrow());
        assertThrows(IllegalArgumentException.class, () -> new BlindBoxInfo(
                Optional.empty(), Optional.empty(), OptionalLong.of(-1)));
        assertThrows(IllegalArgumentException.class, () -> new GiftEvent(METADATA, "1", "reward", 1,
                0, GiftPaymentType.UNKNOWN, GiftKind.NORMAL, OptionalLong.empty(), Optional.of(box)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "0", " 0 "})
    void missingIdentityDiscardsEvenAnUnmaskedName(String missing) {
        var viewer = LiveUser.identified(missing, "Display name");
        assertTrue(viewer.isAnonymous());
        assertEquals(LiveUser.anonymous(), viewer);
        assertTrue(viewer.name().isEmpty());
    }

    @Test
    void directConstructionCannotRetainAMaskedName() {
        var viewer = new LiveUser(Optional.empty(), Optional.of("S***n"));
        assertEquals(LiveUser.anonymous(), viewer);
        assertEquals(Optional.empty(), LiveUser.identified("uid:123", "S***n").name());
    }

    @Test
    void stableIdentityDoesNotRequireANickname() {
        var viewer = LiveUser.identified(" open:123 ", null);
        assertFalse(viewer.isAnonymous());
        assertEquals(Optional.of("open:123"), viewer.id());
        assertNotEquals(VIEWER.id(), viewer.id());
        assertTrue(viewer.name().isEmpty());
        assertEquals(Optional.of("Simon"), VIEWER.name());
    }

    @ParameterizedTest
    @EnumSource(LivePlatform.class)
    void preservesExactTextAndClockSkewWithoutSynthesizingMessageIds(LivePlatform platform) {
        var sent = RECEIVED.plusSeconds(1);
        var context = new LiveEventMetadata(platform, "room", Optional.empty(), VIEWER, sent, RECEIVED);
        var chat = new DanmakuEvent(context, "  小强来了！  ");
        assertEquals("  小强来了！  ", chat.content());
        assertEquals(platform, chat.metadata().platform());
        assertEquals(sent, chat.metadata().occurredAt());
        assertEquals(RECEIVED, chat.metadata().receivedAt());
        assertTrue(chat.metadata().messageId().isEmpty());
        assertFalse(chat.toString().contains("小强"));
        assertFalse(context.toString().contains("Simon"));
        assertFalse(context.toString().contains("uid:123"));
    }

    @Test
    void missingMessageIdDoesNotDiscardTheViewer() {
        var context = new LiveEventMetadata(LivePlatform.BILIBILI, " room ", Optional.of("  "),
                VIEWER, RECEIVED, RECEIVED);
        assertTrue(context.messageId().isEmpty());
        assertEquals("room", context.roomId());
        assertEquals(VIEWER, context.user());
    }

    @Test
    void normalGiftKeepsTheEntryTotalWithoutInferringPayment() {
        var gift = new GiftEvent(METADATA, "g1", "棒棒糖", 10, 2_000, GiftPaymentType.PAID);
        assertEquals(2_000, gift.interactionValue());
        assertEquals(GiftKind.NORMAL, gift.kind());
        assertTrue(gift.actualPaidAmount().isEmpty());
        assertEquals(10, gift.quantity());
        assertEquals(Optional.of("batch:1"), gift.metadata().messageId());
        var large = new GiftEvent(METADATA, "g2", "gift", 2, Long.MAX_VALUE, GiftPaymentType.PAID);
        assertEquals(Long.MAX_VALUE, large.interactionValue());
    }

    @ParameterizedTest
    @EnumSource(value = GiftPaymentType.class, names = {"FREE", "UNKNOWN"})
    void nonPaymentsAreRetainedWithoutCreditingTheirFaceValue(GiftPaymentType type) {
        var gift = new GiftEvent(METADATA, "ticket", "人气票", 1, 100, type);
        assertEquals(100, gift.totalValue());
        assertEquals(0, gift.interactionValue());
        assertEquals(type, gift.paymentType());
    }

    @Test
    void distinguishesKnownZeroFromMissingPayment() {
        var free = new GiftEvent(METADATA, "id", "name", 1, 200, GiftPaymentType.FREE,
                GiftKind.NORMAL, OptionalLong.of(0));
        assertEquals(OptionalLong.of(0), free.actualPaidAmount());
        assertEquals(200, free.totalValue());
        assertEquals(0, free.interactionValue());
    }

    @Test
    void rejectsInvalidPaymentOrMissingClassification() {
        assertThrows(IllegalArgumentException.class, () -> new GiftEvent(METADATA, "id", "name", 1,
                100, GiftPaymentType.PAID, GiftKind.NORMAL, OptionalLong.of(-1)));
        assertThrows(IllegalArgumentException.class, () -> new GiftEvent(METADATA, "id", "name", 1,
                100, GiftPaymentType.FREE, GiftKind.NORMAL, OptionalLong.of(1)));
        assertThrows(NullPointerException.class, () -> new GiftEvent(METADATA, "id", "name", 1,
                100, GiftPaymentType.PAID, null, OptionalLong.empty()));
        assertThrows(NullPointerException.class, () -> new GiftEvent(METADATA, "id", "name", 1,
                100, GiftPaymentType.PAID, GiftKind.NORMAL, null));
    }

    @Test
    void rejectsInvalidGiftData() {
        assertThrows(IllegalArgumentException.class,
                () -> new GiftEvent(METADATA, "id", "name", 0, 0, GiftPaymentType.FREE));
        assertThrows(IllegalArgumentException.class,
                () -> new GiftEvent(METADATA, "id", "name", 1, -1, GiftPaymentType.PAID));
        assertThrows(IllegalArgumentException.class,
                () -> new GiftEvent(METADATA, " ", "name", 1, 1, GiftPaymentType.UNKNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> new GiftEvent(METADATA, "id", " ", 1, 1, GiftPaymentType.UNKNOWN));
        assertThrows(NullPointerException.class, () -> new GiftEvent(METADATA, "id", "name", 1, 1, null));
    }

    @Test
    void rejectsMissingContextAndContent() {
        assertThrows(NullPointerException.class, () -> new DanmakuEvent(null, "chat"));
        assertThrows(NullPointerException.class, () -> new DanmakuEvent(METADATA, null));
        assertThrows(IllegalArgumentException.class, () -> new LiveEventMetadata(
                LivePlatform.SIMULATOR, " ", Optional.empty(), VIEWER, RECEIVED, RECEIVED));
    }
}
