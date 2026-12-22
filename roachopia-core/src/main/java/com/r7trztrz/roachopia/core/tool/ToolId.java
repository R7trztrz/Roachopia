package com.r7trztrz.roachopia.core.tool;

/**
 * Stable tool identifiers shared by configuration, equipment and kill records.
 * Declaration order does not determine upgrade levels.
 *
 * @author Simon Tian
 */
public enum ToolId {
    SLIPPER(ToolCategory.COMBAT),
    SWATTER(ToolCategory.COMBAT),
    ELECTRIC_SWATTER(ToolCategory.COMBAT),
    INSECTICIDE(ToolCategory.COMBAT),
    CHAIN_STUN_GUN(ToolCategory.COMBAT),

    TISSUE(ToolCategory.CLEANING),
    SPONGE(ToolCategory.CLEANING),
    BRUSH(ToolCategory.CLEANING),
    CLEANING_SPRAY(ToolCategory.CLEANING),
    ELECTRIC_SCRUBBER(ToolCategory.CLEANING),

    TWEEZERS(ToolCategory.COLLECTION),
    TONGS(ToolCategory.COLLECTION),
    SCOOP(ToolCategory.COLLECTION),
    HAND_VACUUM(ToolCategory.COLLECTION),
    POWER_VACUUM(ToolCategory.COLLECTION);

    private final ToolCategory category;

    ToolId(ToolCategory category) {
        this.category = category;
    }

    public ToolCategory category() {
        return category;
    }

    /** Rejects non-combat tools at the boundary of a kill operation. */
    public void requireCombat() {
        if (category != ToolCategory.COMBAT) {
            throw new IllegalArgumentException("Not a combat tool: " + this);
        }
    }
}
