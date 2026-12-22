package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.Set;

import static com.r7trztrz.roachopia.core.tool.ToolCategory.*;
import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises independent upgrade paths, ownership checks and equipment changes.
 *
 * @author Simon Tian
 */
class EquipmentTest {
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final Equipment equipment = new Equipment(catalog);

    @Test
    void startsWithOnlyTheThreeFreeToolsEquipped() {
        assertEquals(Set.of(SLIPPER, TISSUE, TWEEZERS), equipment.ownedTools());
        assertEquals(Map.of(COMBAT, SLIPPER, CLEANING, TISSUE, COLLECTION, TWEEZERS),
                equipment.equippedTools());
        assertSame(catalog.get(SLIPPER), equipment.equipped(COMBAT));
    }

    @ParameterizedTest
    @EnumSource(ToolCategory.class)
    void unlocksInOrderAndEquipsEachUpgradeWithoutChangingOtherSlots(ToolCategory category) {
        var path = catalog.toolsIn(category);
        for (var upgrade : path.subList(1, path.size())) {
            assertSame(upgrade, equipment.nextUnlock(category).orElseThrow());
            assertTrue(equipment.canUnlock(upgrade.id()));
            assertTrue(equipment.unlock(upgrade.id()));
            assertTrue(equipment.owns(upgrade.id()));
            assertSame(upgrade, equipment.equipped(category));
            assertFalse(equipment.canUnlock(upgrade.id()));
            for (var other : ToolCategory.values()) {
                if (other != category) {
                    assertSame(catalog.starter(other), equipment.equipped(other));
                    assertSame(catalog.toolsIn(other).get(1), equipment.nextUnlock(other).orElseThrow());
                }
            }
        }
        assertTrue(equipment.nextUnlock(category).isEmpty());
        assertTrue(equipment.equip(path.get(0).id()));
        assertTrue(equipment.nextUnlock(category).isEmpty());
        for (var tool : path) {
            assertTrue(equipment.owns(tool.id()));
            assertFalse(equipment.unlock(tool.id()));
        }
    }

    @ParameterizedTest
    @EnumSource(ToolCategory.class)
    void rejectsSkippingOrEquippingUnownedToolsWithoutSideEffects(ToolCategory category) {
        var owned = equipment.ownedTools();
        var slots = equipment.equippedTools();
        var path = catalog.toolsIn(category);
        assertFalse(equipment.equip(path.get(1).id()));
        for (var locked : path.subList(2, path.size())) {
            assertFalse(equipment.canUnlock(locked.id()));
            assertFalse(equipment.unlock(locked.id()));
            assertFalse(equipment.equip(locked.id()));
        }
        assertEquals(owned, equipment.ownedTools());
        assertEquals(slots, equipment.equippedTools());
    }

    @Test
    void switchingBackPreservesProgressAndDuplicateUnlockDoesNotReequip() {
        assertTrue(equipment.unlock(SWATTER));
        assertTrue(equipment.unlock(ELECTRIC_SWATTER));
        assertTrue(equipment.equip(SLIPPER));
        assertTrue(equipment.equip(SLIPPER));
        assertFalse(equipment.unlock(ELECTRIC_SWATTER));
        assertEquals(SLIPPER, equipment.equipped(COMBAT).id());
        assertTrue(equipment.unlock(INSECTICIDE));
        assertTrue(equipment.equip(SWATTER));
        assertEquals(CHAIN_STUN_GUN, equipment.nextUnlock(COMBAT).orElseThrow().id());
    }

    @Test
    void usesConfiguredLevelsInsteadOfEnumOrder() {
        var definitions = ToolFixtures.definitions();
        definitions.removeIf(tool -> tool.id() == SPONGE || tool.id() == TISSUE);
        definitions.add(new ToolDefinition(SPONGE, 1, 0, catalog.get(SPONGE).spec()));
        definitions.add(new ToolDefinition(TISSUE, 2, 400, catalog.get(TISSUE).spec()));
        var reordered = new Equipment(new ToolCatalog(definitions));

        assertEquals(SPONGE, reordered.equipped(CLEANING).id());
        assertTrue(reordered.unlock(TISSUE));
        assertEquals(BRUSH, reordered.nextUnlock(CLEANING).orElseThrow().id());
    }

    @Test
    void snapshotsAreImmutableAndPlayersDoNotShareProgress() {
        var owned = equipment.ownedTools();
        var slots = equipment.equippedTools();
        var another = new Equipment(catalog);
        assertThrows(UnsupportedOperationException.class, () -> owned.add(SWATTER));
        assertThrows(UnsupportedOperationException.class, () -> slots.put(COMBAT, SWATTER));
        assertTrue(equipment.unlock(SWATTER));
        assertFalse(owned.contains(SWATTER));
        assertEquals(SLIPPER, slots.get(COMBAT));
        assertEquals(owned, another.ownedTools());
        assertEquals(slots, another.equippedTools());
    }

    @Test
    void rejectsMissingCatalogToolsAndCategories() {
        assertThrows(NullPointerException.class, () -> new Equipment(null));
        assertThrows(NullPointerException.class, () -> equipment.equipped(null));
        assertThrows(NullPointerException.class, () -> equipment.nextUnlock(null));
        assertThrows(NullPointerException.class, () -> equipment.equip(null));
        assertThrows(NullPointerException.class, () -> equipment.unlock(null));
    }
}
