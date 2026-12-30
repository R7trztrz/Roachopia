package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;

/**
 * Dispatcher-confined statistics hook. Corrections never enter the event stream.
 *
 * @author Simon Tian
 */
public interface SettlementObserver {
    SettlementObserver NONE = new SettlementObserver() {};

    default void delivered(GiftEvent event) {}
    default void conflict(GiftKind kind) {}
    default void corrected(GiftKind kind, long difference) {}
}
