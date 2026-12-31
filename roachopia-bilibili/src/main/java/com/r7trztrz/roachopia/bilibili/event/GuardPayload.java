package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.interaction.event.GuardLevel;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * One membership notification. The source identifies the namespace of its unverified ID.
 *
 * @author Simon Tian
 */
record GuardPayload(Source source, Optional<String> identifier, LiveUser user, GuardLevel level,
                    Optional<Instant> startTime, long quantity, Optional<String> unit,
                    OptionalLong listedUnitPrice, long totalValue) implements CommandPayload {
    /**
     * A purchase has an order ID, whereas receipts carry payment flow IDs.
     *
     * @author Simon Tian
     */
    enum Source { PURCHASE, RECEIPT_V1, RECEIPT_V2 }

    @Override
    public String toString() {
        return "GuardPayload[source=" + source + "]";
    }
}
