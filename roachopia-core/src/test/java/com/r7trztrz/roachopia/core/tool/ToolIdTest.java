package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies equipment slot assignments and non-combat restrictions on kill records.
 *
 * @author Simon Tian
 */
class ToolIdTest {
    @ParameterizedTest
    @CsvSource({
            "SLIPPER, COMBAT",
            "SWATTER, COMBAT",
            "ELECTRIC_SWATTER, COMBAT",
            "INSECTICIDE, COMBAT",
            "CHAIN_STUN_GUN, COMBAT",
            "TISSUE, CLEANING",
            "SPONGE, CLEANING",
            "BRUSH, CLEANING",
            "CLEANING_SPRAY, CLEANING",
            "ELECTRIC_SCRUBBER, CLEANING",
            "TWEEZERS, COLLECTION",
            "TONGS, COLLECTION",
            "SCOOP, COLLECTION",
            "HAND_VACUUM, COLLECTION",
            "POWER_VACUUM, COLLECTION"
    })
    void assignsEachToolToItsEquipmentSlot(ToolId tool, ToolCategory expected) {
        assertEquals(expected, tool.category());
    }

    static Stream<ToolId> nonCombatTools() {
        return Arrays.stream(ToolId.values()).filter(tool -> tool.category() != ToolCategory.COMBAT);
    }

    @ParameterizedTest
    @MethodSource("nonCombatTools")
    void rejectsNonCombatKillsWithoutChangingTheWorld(ToolId tool) {
        GameWorld world = new GameWorld(800, 600);
        Roach roach = world.spawnRoach().orElseThrow();

        assertThrows(IllegalArgumentException.class, () -> Corpse.from(roach, tool, false, 0));
        assertThrows(IllegalArgumentException.class, () -> world.killRoach(roach.id(), tool, true));
        assertSame(roach, world.roaches().get(0));
        assertTrue(world.corpses().isEmpty());
        assertTrue(world.stains().isEmpty());

        world.removeRoach(roach.id());
        assertThrows(IllegalArgumentException.class, () -> world.killRoach(roach.id(), tool, false));
    }
}
