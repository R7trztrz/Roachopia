package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks domain invariants independently of the save format or a JavaFX runtime.
 *
 * @author Simon Tian
 */
class PlayerStateTest {
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final PlayerState fresh = new PlayerState(catalog);
    private final Set<ToolId> starters = fresh.equipment().ownedTools();
    private final Map<ToolCategory, ToolId> slots = fresh.equipment().equippedTools();

    private PlayerState restore(Set<ToolId> owned, Map<ToolId, List<Corpse>> loads) {
        return PlayerState.restore(catalog, fresh.playerId(), fresh.createdAt(), 55, owned, slots, loads);
    }

    private Corpse body(long value) {
        return new Corpse(UUID.randomUUID(), 0, 0, 42, RoachAppearance.DEFAULT, SLIPPER, true, value, 0);
    }

    @Test
    void newPlayersHaveSeparateIdentitiesAndCannotRestoreNegativeBalances() {
        assertNotEquals(fresh.playerId(), new PlayerState(catalog).playerId());
        assertThrows(IllegalArgumentException.class, () -> PlayerState.restore(catalog, fresh.playerId(),
                Instant.EPOCH, -1, starters, slots, Map.of()));
    }

    @Test
    void rejectsGapsMissingStartersAndInvalidSlots() {
        var gap = EnumSet.copyOf(starters);
        gap.add(BRUSH);
        assertThrows(IllegalArgumentException.class, () -> restore(gap, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> restore(Set.of(TISSUE, SLIPPER), Map.of()));
        var invalid = new EnumMap<>(slots);
        for (var id : List.of(SPONGE, SLIPPER)) {
            invalid.put(ToolCategory.CLEANING, id);
            assertThrows(IllegalArgumentException.class, () -> Equipment.restore(catalog, starters, invalid));
        }
        invalid.remove(ToolCategory.CLEANING);
        assertThrows(IllegalArgumentException.class, () -> Equipment.restore(catalog, starters, invalid));
    }

    @Test
    void rejectsForeignStorageAndDuplicateIdsEvenAcrossDifferentVacuums() {
        var all = EnumSet.allOf(ToolId.class);
        var body = body(19);
        assertThrows(IllegalArgumentException.class, () -> restore(starters, Map.of(HAND_VACUUM, List.of(body))));
        assertThrows(IllegalArgumentException.class, () -> restore(all, Map.of(TONGS, List.of(body))));
        assertThrows(IllegalArgumentException.class, () -> restore(all, Map.of(HAND_VACUUM, List.of(body, body))));
        assertThrows(IllegalArgumentException.class, () -> restore(all,
                Map.of(HAND_VACUUM, List.of(body), POWER_VACUUM, List.of(body))));
        assertThrows(ArithmeticException.class, () -> restore(all,
                Map.of(POWER_VACUUM, List.of(body(Long.MAX_VALUE), body))));
    }

    @ParameterizedTest
    @CsvSource({"HAND_VACUUM,10", "POWER_VACUUM,19"})
    void acceptsOnlyReachableLoadsBetweenTransfers(ToolId vacuum, int limit) {
        var all = EnumSet.allOf(ToolId.class);
        var bodies = IntStream.rangeClosed(0, limit).mapToObj(i -> body(i + 1)).toList();
        var accepted = bodies.subList(0, limit);
        var restored = restore(all, Map.of(vacuum, accepted));
        assertEquals(accepted, restored.vacuums().contents(vacuum));
        assertEquals(slots, restored.equipment().equippedTools());
        assertThrows(IllegalArgumentException.class, () -> restore(all, Map.of(vacuum, bodies)));
    }
}
