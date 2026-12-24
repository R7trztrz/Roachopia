package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.roach.Roach;

/**
 * Evaluates a living individual once, immediately before its death snapshot is created.
 *
 * @author Simon Tian
 */
@FunctionalInterface
public interface CorpsePricing {
    CorpsePricing STANDARD = roach -> Corpse.DEFAULT_SALE_VALUE;

    long evaluate(Roach roach);
}
