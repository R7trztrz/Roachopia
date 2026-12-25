package com.r7trztrz.roachopia.core.economy;

/**
 * Outcome of a single purchase request, independent of presentation and localization.
 *
 * @author Simon Tian
 */
public enum PurchaseStatus {
    SUCCESS,
    ALREADY_OWNED,
    PREREQUISITE_NOT_MET,
    INSUFFICIENT_FUNDS
}
