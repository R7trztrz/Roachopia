package com.r7trztrz.roachopia.desktop.config;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks packaged configuration, translated labels and diagnostics for invalid resources.
 *
 * @author Simon Tian
 */
class ToolCatalogLoaderTest {
    private static final String COMBAT = "/config/tools/combat.json";

    @Test
    void loadsAllUpgradePathsAndPrices() throws IOException {
        var catalog = ToolCatalogLoader.load();
        long total = 0;
        for (var category : ToolCategory.values()) {
            var tools = catalog.toolsIn(category);
            assertEquals(5, tools.size());
            assertEquals(0, catalog.starter(category).price());
            total += tools.stream().mapToLong(ToolDefinition::price).sum();
        }
        assertEquals(330_000, total);
        assertEquals(ToolId.SLIPPER, catalog.starter(ToolCategory.COMBAT).id());
        assertEquals(ToolId.TISSUE, catalog.starter(ToolCategory.CLEANING).id());
        assertEquals(ToolId.TWEEZERS, catalog.starter(ToolCategory.COLLECTION).id());
    }

    @Test
    void preservesActionParametersInGameSeconds() throws IOException {
        var catalog = ToolCatalogLoader.load();
        assertEquals(new ToolSpec.StrikeSpec(32, .35, .08, 1, 96), catalog.get(ToolId.SLIPPER).spec());
        assertEquals(new ToolSpec.StrikeSpec(48, .28, .06, 1, 120), catalog.get(ToolId.SWATTER).spec());
        assertEquals(new ToolSpec.StrikeSpec(64, .22, .04, .5, 144), catalog.get(ToolId.ELECTRIC_SWATTER).spec());
        assertEquals(new ToolSpec.SprayAttackSpec(80, .25, .15, .5), catalog.get(ToolId.INSECTICIDE).spec());
        assertEquals(new ToolSpec.ChainLightningSpec(.8, 180, 25, .025), catalog.get(ToolId.CHAIN_STUN_GUN).spec());
        assertEquals(new ToolSpec.WipeSpec(36, 2, 24), catalog.get(ToolId.SPONGE).spec());
        assertEquals(new ToolSpec.SprayCleanSpec(96, 4), catalog.get(ToolId.CLEANING_SPRAY).spec());
        assertEquals(new ToolSpec.ScrubSpec(96, 5, .32), catalog.get(ToolId.ELECTRIC_SCRUBBER).spec());
        assertEquals(new ToolSpec.GrabSpec(24, 2), catalog.get(ToolId.TONGS).spec());
        assertEquals(new ToolSpec.ScoopSpec(40, 5), catalog.get(ToolId.SCOOP).spec());
        assertEquals(new ToolSpec.VacuumSpec(64, 10, .125, false), catalog.get(ToolId.HAND_VACUUM).spec());
        assertEquals(new ToolSpec.VacuumSpec(96, 20, .07, true), catalog.get(ToolId.POWER_VACUUM).spec());
    }

    @Test
    void resolvesChineseTextForEveryCategoryAndTool() throws IOException {
        var catalog = ToolCatalogLoader.load();
        for (var category : ToolCategory.values()) {
            assertFalse(ToolMessages.categoryName(category).isBlank());
            for (var tool : catalog.toolsIn(category)) {
                assertFalse(ToolMessages.name(tool.id()).isBlank());
                assertFalse(ToolMessages.description(tool).isBlank());
                String tip = ToolMessages.tooltip(tool, "F6", "Alt+Q");
                assertTrue(tip.contains(ToolMessages.name(tool.id())));
                assertTrue(tip.contains("Lv." + tool.level()));
                assertTrue(tip.contains("F6"));
                assertEquals(2, tip.lines().count());
                assertEquals(tool.id() == ToolId.POWER_VACUUM, tip.contains("Alt+Q"));
            }
        }
        assertEquals("链式电击枪", ToolMessages.name(ToolId.CHAIN_STUN_GUN));
        var changed = new ToolDefinition(ToolId.CHAIN_STUN_GUN, 5, 80000,
                new ToolSpec.ChainLightningSpec(.8, 180, 17, .025));
        assertTrue(ToolMessages.description(changed).contains("17 次"));
    }

    @Test
    void descriptionsAndLimitsMatchSupportedJawCapacity() throws IOException {
        var catalog = ToolCatalogLoader.load();
        assertTrue(ToolMessages.description(catalog.get(ToolId.TONGS)).contains("2 具"));
        var single = new ToolDefinition(ToolId.TONGS, 2, 600, new ToolSpec.GrabSpec(24, 1));
        assertTrue(ToolMessages.description(single).contains("1 具"));
        String file = "/config/tools/collection.json";
        try (var input = getClass().getResourceAsStream(file)) {
            String source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            for (int capacity : new int[]{1, 2}) {
                String invalid = source.replaceFirst("\"capacity\": " + capacity + "\\b", "\"capacity\": 3");
                assertNotEquals(source, invalid);
                var error = assertThrows(IOException.class, () -> ToolCatalogLoader.load(path -> file.equals(path)
                        ? new ByteArrayInputStream(invalid.getBytes(StandardCharsets.UTF_8))
                        : getClass().getResourceAsStream(path)));
                assertTrue(error.getMessage().contains(capacity == 1 ? "TWEEZERS" : "TONGS"));
            }
        }
    }

    @Test
    void reportsMissingFile() {
        var error = assertThrows(IOException.class, () -> ToolCatalogLoader.load(path ->
                path.endsWith("collection.json") ? null : getClass().getResourceAsStream(path)));
        assertTrue(error.getMessage().contains("/config/tools/collection.json"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"schemaVersion\": 1|\"schemaVersion\": 2",
            "\"SLIPPER\"|\"TISSUE\"",
            "\"SLIPPER\"|0",
            "\"SLIPPER\"|\"UNKNOWN\"",
            "\"STRIKE\"|\"UNKNOWN\"",
            "\"level\": 1|\"level\": 1.5",
            "\"radius\": 32|\"radius\": \"32\"",
            "\"radius\": 32|\"radius\": -1",
            "\"radius\": 32|\"radius\": 32, \"radius\": 32",
            "\"radius\": 32|\"radius\": 32, \"extra\": true",
            "\"impactDelaySeconds\": 0.08,|",
            "\"impactDelaySeconds\": 0.08|\"impactDelaySeconds\": 1",
            "\"splatterProbability\": 1|\"splatterProbability\": null"
    })
    void rejectsInvalidFilesWithTheirResourcePath(String mutation) throws IOException {
        var error = invalidCombatFile(mutation);
        assertTrue(error.getMessage().contains(COMBAT), error::getMessage);
    }

    @Test
    void exposesCatalogErrorsAsConfigurationFailures() throws IOException {
        var error = invalidCombatFile("\"SWATTER\"|\"SLIPPER\"");
        assertTrue(error.getMessage().contains("Duplicate tool ID: SLIPPER"));
    }

    private IOException invalidCombatFile(String mutation) throws IOException {
        String original;
        try (var input = getClass().getResourceAsStream(COMBAT)) {
            assertNotNull(input);
            original = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        int separator = mutation.indexOf('|');
        String invalid = original.replace(mutation.substring(0, separator), mutation.substring(separator + 1));
        assertNotEquals(original, invalid);
        return assertThrows(IOException.class, () -> ToolCatalogLoader.load(path -> COMBAT.equals(path)
                ? new ByteArrayInputStream(invalid.getBytes(StandardCharsets.UTF_8))
                : getClass().getResourceAsStream(path)));
    }
}
