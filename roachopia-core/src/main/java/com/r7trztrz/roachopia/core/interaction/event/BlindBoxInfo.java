package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Original box metadata, independent of the reward and any actual payment.
 * An empty descriptor still identifies a blind-box result.
 *
 * @author Simon Tian
 */
public record BlindBoxInfo(Optional<String> giftId, Optional<String> giftName, OptionalLong unitPrice) implements GiftDetails {
    public static final BlindBoxInfo EMPTY = new BlindBoxInfo(Optional.empty(), Optional.empty(), OptionalLong.empty());

    public BlindBoxInfo {
        giftId = giftId.map(String::strip).filter(id -> !id.isEmpty() && !id.equals("0"));
        giftName = giftName.map(String::strip).filter(name -> !name.isEmpty());
        if (Objects.requireNonNull(unitPrice).orElse(0) < 0) {
            throw new IllegalArgumentException("Negative box unit price");
        }
    }
}
