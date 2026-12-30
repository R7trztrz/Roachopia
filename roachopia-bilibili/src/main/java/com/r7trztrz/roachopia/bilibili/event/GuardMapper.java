package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.ReconciliationPolicy;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.SettlementObserver;
import com.r7trztrz.roachopia.core.interaction.event.*;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Guards;

import java.math.BigInteger;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.LongSupplier;

/**
 * Serial membership routing. Only completed settlements contribute to the delivered totals.
 *
 * @author Simon Tian
 */
final class GuardMapper implements SettlementObserver {
    private final GuardAssociation association;
    private long missingIds, ambiguous, invalid, echoes;
    private long captains, admirals, governors, confirmed, fallbacks, corrections;
    private BigInteger deliveredGold = BigInteger.ZERO;
    private BigInteger correction = BigInteger.ZERO;

    GuardMapper(boolean development, ReconciliationPolicy policy, LongSupplier clock) {
        association = new GuardAssociation(development, policy, clock);
    }

    void accept(BilibiliCommand command, CommandContext context) {
        if (!(command.payload() instanceof GuardPayload payload)) {
            invalid++;
            return;
        }
        var identity = association.identify(payload);
        if (identity.isEmpty()) {
            missingIds++;
            if (payload.source() != GuardPayload.Source.PURCHASE) ambiguous++;
            return;
        }

        var key = identity.orElseThrow();
        var original = context.fallback(key);
        if (original.isPresent() && conflicts(original.orElseThrow(), payload)) {
            ambiguous++;
            return;
        }
        boolean purchase = payload.source() == GuardPayload.Source.PURCHASE;
        var prior = original.flatMap(GiftEvent::guard);
        var info = new GuardInfo(payload.level(), payload.unit().or(() -> prior.flatMap(GuardInfo::unit)),
                prior.map(GuardInfo::listedUnitPrice).orElse(payload.listedUnitPrice()),
                purchase ? GuardSettlement.FALLBACK : GuardSettlement.CONFIRMED);
        var user = payload.user().isAnonymous()
                ? original.map(event -> event.metadata().user()).orElse(payload.user()) : payload.user();
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, context.roomId(), payload.identifier(),
                user, command.receivedAt(), command.receivedAt());
        String name = payload.level().name();
        var gift = new GiftEvent(metadata, "guard:" + name.toLowerCase(Locale.ROOT), name, payload.quantity(),
                payload.totalValue(), GiftPaymentType.PAID, GiftKind.GUARD, OptionalLong.empty(), Optional.of(info));
        if (purchase) context.register(key, Optional.of(gift));
        else context.confirm(key, gift);
    }

    private static boolean conflicts(GiftEvent original, GuardPayload payload) {
        var user = original.metadata().user();
        return original.guard().map(guard -> guard.level() != payload.level()).orElse(true)
                || (!user.isAnonymous() && !payload.user().isAnonymous() && !user.id().equals(payload.user().id()));
    }

    @Override
    public void delivered(GiftEvent event) {
        if (event.guard().isEmpty()) return;
        var info = event.guard().orElseThrow();
        switch (info.level()) {
            case CAPTAIN -> captains++;
            case ADMIRAL -> admirals++;
            case GOVERNOR -> governors++;
        }
        if (info.settlement() == GuardSettlement.CONFIRMED) confirmed++;
        else fallbacks++;
        deliveredGold = deliveredGold.add(BigInteger.valueOf(event.interactionValue()));
    }

    @Override
    public void conflict(GiftKind kind) {
        if (kind == GiftKind.GUARD) ambiguous++;
    }

    @Override
    public void corrected(GiftKind kind, long difference) {
        if (kind != GiftKind.GUARD) return;
        correction = correction.add(BigInteger.valueOf(difference));
        corrections++;
    }

    Guards snapshot(long purchases, long v1, long v2) {
        return new Guards(purchases, v1, v2, confirmed + fallbacks, captains, admirals, governors,
                confirmed, fallbacks, missingIds, invalid, ambiguous, corrections,
                association.potentialMatches(), echoes, deliveredGold, deliveredGold.add(correction));
    }

    void recordEcho() {
        echoes++;
    }

    void close() {
        association.close();
    }
}
