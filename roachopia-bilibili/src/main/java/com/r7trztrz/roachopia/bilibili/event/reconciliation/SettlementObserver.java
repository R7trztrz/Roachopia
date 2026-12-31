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
    /** A pending interactive candidate has been replaced before delivery. */
    default void takenOver() {}

    /** Move a delivered interactive value to confirmed guard revenue without another callback. */
    default void reclassified(long originalValue, long guardValue) {}

    default void conflict(GiftKind kind) {}
    default void corrected(GiftKind kind, long difference) {}
}
