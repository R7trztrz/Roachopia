package com.r7trztrz.roachopia.core.economy;

import java.util.Objects;

/**
 * Receipt for a completed transfer, independent of later changes to the balance.
 *
 * @author Simon Tian
 */
public record SaleResult(int quantity, long proceeds, Source source) {
    /**
     * Storage from which the sold cargo was removed.
     *
     * @author Simon Tian
     */
    public enum Source {
        CARRIED, VACUUM, CANISTER
    }

    public SaleResult {
        Objects.requireNonNull(source);
        if (quantity <= 0 || proceeds < 0) {
            throw new IllegalArgumentException("Invalid sale");
        }
    }
}
