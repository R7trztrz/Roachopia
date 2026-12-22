package com.r7trztrz.roachopia.core.tool;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies complete, independent upgrade paths regardless of input or enum order.
 *
 * @author Simon Tian
 */
class ToolCatalogTest {
    private static final List<List<ToolId>> PATHS = List.of(
            List.of(SLIPPER, SWATTER, ELECTRIC_SWATTER, INSECTICIDE, CHAIN_STUN_GUN),
            List.of(TISSUE, SPONGE, BRUSH, CLEANING_SPRAY, ELECTRIC_SCRUBBER),
            List.of(TWEEZERS, TONGS, SCOOP, HAND_VACUUM, POWER_VACUUM));

    private static ToolDefinition definition(ToolId id, int level) {
        return new ToolDefinition(id, level, (level - 1) * 100L, ToolFixtures.specFor(id));
    }

    private static List<ToolDefinition> definitions() {
        List<ToolDefinition> result = new ArrayList<>();
        for (var path : PATHS) {
            for (int i = 0; i < path.size(); i++) {
                result.add(definition(path.get(i), i + 1));
            }
        }
        return result;
    }

    @Test
    void indexesEveryDefinitionAndStopsAtTheEndOfEachPath() {
        var source = definitions();
        Collections.reverse(source);
        var catalog = new ToolCatalog(source);
        for (var tool : source) {
            assertSame(tool, catalog.get(tool.id()));
        }
        for (var path : PATHS) {
            var category = path.get(0).category();
            assertEquals(path, catalog.toolsIn(category).stream().map(ToolDefinition::id).toList());
            var current = catalog.starter(category);
            assertEquals(0, current.price());
            for (var id : path) {
                assertEquals(id, current.id());
                if (current.level() < path.size()) {
                    current = catalog.nextUpgrade(id).orElseThrow();
                }
            }
            assertTrue(catalog.nextUpgrade(current.id()).isEmpty());
        }
    }

    @Test
    void configuredLevelsOverrideDeclarationOrder() {
        var source = definitions();
        source.removeIf(tool -> tool.id() == SPONGE || tool.id() == BRUSH);
        source.add(definition(BRUSH, 2));
        source.add(definition(SPONGE, 3));
        var catalog = new ToolCatalog(source);

        assertEquals(BRUSH, catalog.nextUpgrade(TISSUE).orElseThrow().id());
        assertEquals(SPONGE, catalog.nextUpgrade(BRUSH).orElseThrow().id());
    }

    @Test
    void isolatesTheCatalogFromChangesToInputsAndReturnedLists() {
        var source = definitions();
        var catalog = new ToolCatalog(source);
        source.clear();

        var combat = catalog.toolsIn(ToolCategory.COMBAT);
        assertThrows(UnsupportedOperationException.class, combat::clear);
        assertSame(catalog.get(SLIPPER), catalog.starter(ToolCategory.COMBAT));
        assertEquals(5, combat.size());
    }

    @ParameterizedTest
    @EnumSource(ToolId.class)
    void reportsTheMissingId(ToolId missing) {
        var source = definitions();
        source.removeIf(tool -> tool.id() == missing);
        var error = assertThrows(IllegalArgumentException.class, () -> new ToolCatalog(source));
        assertTrue(error.getMessage().contains(missing.name()));
    }

    @Test
    void rejectsDuplicateIdsEvenWhenTheDefinitionsAreIdentical() {
        var source = definitions();
        source.add(source.get(0));
        var error = assertThrows(IllegalArgumentException.class, () -> new ToolCatalog(source));
        assertTrue(error.getMessage().contains(SLIPPER.name()));
    }

    @ParameterizedTest
    @CsvSource({"SLIPPER,6", "ELECTRIC_SWATTER,2", "TONGS,6", "ELECTRIC_SCRUBBER,2147483647"})
    void rejectsMissingStartersDuplicateLevelsAndGaps(ToolId id, int level) {
        var source = definitions();
        source.removeIf(tool -> tool.id() == id);
        source.add(definition(id, level));
        var error = assertThrows(IllegalArgumentException.class, () -> new ToolCatalog(source));
        assertTrue(error.getMessage().contains(id.category().name()));
    }

    @Test
    void rejectsAbsentInputAndNullLookups() {
        assertThrows(NullPointerException.class, () -> new ToolCatalog(null));
        assertThrows(IllegalArgumentException.class, () -> new ToolCatalog(List.of()));
        var source = definitions();
        var catalog = new ToolCatalog(source);
        source.add(null);
        assertThrows(NullPointerException.class, () -> new ToolCatalog(source));
        assertThrows(NullPointerException.class, () -> catalog.get(null));
        assertThrows(NullPointerException.class, () -> catalog.toolsIn(null));
        assertThrows(NullPointerException.class, () -> catalog.nextUpgrade(null));
    }
}
