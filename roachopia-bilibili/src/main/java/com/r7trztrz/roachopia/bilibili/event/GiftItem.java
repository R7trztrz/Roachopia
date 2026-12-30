package com.r7trztrz.roachopia.bilibili.event;

import java.util.Optional;
import java.util.OptionalLong;

/**
 * One wire entry. A missing price is distinct from an explicit zero.
 *
 * @author Simon Tian
 */
record GiftItem(int index, long id, String name, long quantity, OptionalLong price,
                OptionalLong total, String currency, Optional<String> transaction) {
    GiftItem {
        if (quantity <= 0 || price.orElse(0) < 0 || total.orElse(0) < 0) {
            throw new IllegalArgumentException("Invalid gift values");
        }
        transaction = transaction.map(String::strip)
                .filter(idText -> !idText.isEmpty() && !idText.equals("0") && idText.length() <= 256);
    }

    @Override
    public String toString() {
        return "GiftItem[index=" + index + "]";
    }
}
