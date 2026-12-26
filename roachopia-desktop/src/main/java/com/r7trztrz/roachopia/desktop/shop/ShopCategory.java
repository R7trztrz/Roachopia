package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;

import java.util.Optional;

/**
 * Store tabs in display order. Future departments do not create equipment slots.
 *
 * @author Simon Tian
 */
public enum ShopCategory {
    COMBAT(ToolCategory.COMBAT),
    CLEANING(ToolCategory.CLEANING),
    COLLECTION(ToolCategory.COLLECTION),
    CAPTURE(null),
    BREEDING(null),
    SPECIAL(null);

    private final ToolCategory slot;

    ShopCategory(ToolCategory slot) {
        this.slot = slot;
    }

    public Optional<ToolCategory> slot() {
        return Optional.ofNullable(slot);
    }

    public String title() {
        return slot == null ? ShopText.label("category", this) : ToolMessages.categoryName(slot);
    }
}
