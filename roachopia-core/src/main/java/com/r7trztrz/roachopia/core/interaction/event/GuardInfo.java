package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Membership details. Quantity and the total value belong to the enclosing gift.
 *
 * @author Simon Tian
 */
public record GuardInfo(GuardLevel level, Optional<String> unit, OptionalLong listedUnitPrice,
                        GuardSettlement settlement) implements GiftDetails {
    public GuardInfo {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(settlement, "settlement");
        unit = unit.map(String::strip).filter(value -> !value.isEmpty());
        if (listedUnitPrice.isPresent() && listedUnitPrice.getAsLong() <= 0) {
            throw new IllegalArgumentException("Expected a positive listed unit price");
        }
    }
}
