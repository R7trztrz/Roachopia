package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.interaction.event.BlindBoxInfo;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A complete envelope with original positions preserved across rejected entries.
 *
 * @author Simon Tian
 */
record GiftBatch(LiveUser user, Optional<Instant> occurredAt, Optional<BlindBoxInfo> blindBox,
                 List<GiftItem> items, int invalidItems) implements CommandPayload {
    GiftBatch {
        items = List.copyOf(items);
    }

    boolean blind() {
        return blindBox.isPresent();
    }

    @Override
    public String toString() {
        return "GiftBatch[items=" + items.size() + ", invalid=" + invalidItems + "]";
    }
}
