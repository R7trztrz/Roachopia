package com.r7trztrz.roachopia.desktop.settings;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.r7trztrz.roachopia.desktop.settings.InputAction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises first launch, conflicting shortcuts and file recovery in isolated game directories.
 *
 * @author Simon Tian
 */
class SettingsStoreTest {
    @Test
    void versionFiveClampsOnlyOversizedPreferences() throws Exception {
        var json = new JsonMapper();
        var settings = DesktopSettings.defaults().withInteraction(new InteractionRules(4, 300));
        var store = new SettingsStore(gameRoot, false);
        store.save(settings);
        ObjectNode old = json.valueToTree(settings);
        old.put("schemaVersion", 5);
        var spawn = (ObjectNode) old.get("spawn");
        spawn.remove("maxRoaches");
        spawn.put("capacity", Long.MAX_VALUE).put("perSecond", 101).put("instant", true);
        json.writeValue(file().toFile(), old);
        var migrated = new SettingsStore(gameRoot, false);
        assertFalse(migrated.isReadOnly());
        assertEquals(settings.withSpawn(new SpawnPolicy(100_000, 100, true, 100)), migrated.current());
        assertEquals(migrated.current(), new SettingsStore(gameRoot, false).current());
    }

    @Test
    void versionFourKeepsThresholdsAndAddsPacing() throws Exception {
        var store = new SettingsStore(gameRoot, false);
        var rules = new InteractionRules(8, 500);
        store.save(store.current().withInteraction(rules));
        var json = new JsonMapper();
        var old = (ObjectNode) json.readTree(Files.readAllBytes(file()));
        old.put("schemaVersion", 4);
        old.remove("spawn");
        json.writeValue(file().toFile(), old);

        var migrated = new SettingsStore(gameRoot, false);
        assertFalse(migrated.isReadOnly());
        assertEquals(rules, migrated.current().interaction());
        assertEquals(SpawnPolicy.DEFAULT, migrated.current().spawn());
        assertEquals(6, json.readTree(file().toFile()).path("schemaVersion").asInt());
    }

    @TempDir
    Path gameRoot;

    private Path file() {
        return gameRoot.resolve("config/settings.json");
    }

    @Test
    void firstLaunchCreatesCompleteDefaults() throws IOException {
        var store = new SettingsStore(gameRoot, false);
        assertFalse(store.isReadOnly());
        assertTrue(Files.exists(file()));
        assertFalse(Files.exists(gameRoot.resolve("config/dev")));
        assertNull(store.current().toolbar().anchor());
        assertFalse(store.current().toolbar().collapsed());
        assertEquals("DIGIT1", store.current().keyBindings().get(SELECT_COMBAT));
        assertEquals("DIGIT2", store.current().keyBindings().get(SELECT_CLEANING));
        assertEquals("DIGIT3", store.current().keyBindings().get(SELECT_COLLECTION));
        assertEquals("ESCAPE", store.current().keyBindings().get(CANCEL_TOOL));
        assertEquals("E", store.current().keyBindings().get(EJECT_CANISTER));
        assertEquals("B", store.current().keyBindings().get(TOGGLE_SHOP));
        assertNull(store.current().shop().anchor());
        assertTrue(Files.readString(file()).contains("schemaVersion"));
        assertThrows(UnsupportedOperationException.class, () -> store.current().keyBindings().clear());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIGIT1", "B"})
    void upgradePreservesToolbarAndAvoidsReusingTheShopKey(String combat) throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), """
                {"schemaVersion":1,"toolbar":{"anchor":{"x":0.3,"y":0.8},"collapsed":true},
                 "keyBindings":{"SELECT_COMBAT":"%s","SELECT_CLEANING":"DIGIT2","SELECT_COLLECTION":"DIGIT3",
                                "CANCEL_TOOL":"ESCAPE","EJECT_CANISTER":"R"}}
                """.formatted(combat));
        var store = new SettingsStore(gameRoot, false);
        assertFalse(store.isReadOnly());
        var migrated = store.current();
        assertEquals(DesktopSettings.VERSION, migrated.schemaVersion());
        assertEquals(new DesktopSettings.Toolbar(new DesktopSettings.Anchor(.3, .8), true), migrated.toolbar());
        assertEquals(DesktopSettings.defaults().shop(), migrated.shop());
        assertEquals(combat, migrated.keyBindings().get(SELECT_COMBAT));
        assertEquals("R", migrated.keyBindings().get(EJECT_CANISTER));
        assertEquals(combat.equals("B") ? "CTRL+B" : "B", migrated.keyBindings().get(TOGGLE_SHOP));
        assertTrue(Files.readString(file()).contains("TOGGLE_SHOP"));
        assertEquals(migrated, new SettingsStore(gameRoot, false).current());
    }

    @Test
    void upgradesV2WithoutChangingShopPreferences() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), """
                {"schemaVersion":2,"toolbar":{"anchor":null,"collapsed":true},
                 "shop":{"anchor":{"x":0.3,"y":0.6},"category":"CLEANING"},
                 "keyBindings":{"SELECT_COMBAT":"DIGIT1","SELECT_CLEANING":"DIGIT2","SELECT_COLLECTION":"DIGIT3",
                                "CANCEL_TOOL":"ESCAPE","EJECT_CANISTER":"E","TOGGLE_SHOP":"F7"}}
                """);
        var store = new SettingsStore(gameRoot, false);
        var shop = store.current().shop();
        assertFalse(store.isReadOnly());
        assertTrue(shop.animationsEnabled());
        assertEquals(new DesktopSettings.Anchor(.3, .6), shop.anchor());
        assertEquals("CLEANING", shop.category().name());
        assertEquals("F7", store.current().keyBindings().get(TOGGLE_SHOP));
        store.save(store.current().withShop(new DesktopSettings.Shop(shop.anchor(), shop.category(), false)));
        assertFalse(new SettingsStore(gameRoot, false).current().shop().animationsEnabled());
    }

    @Test
    void addsDefaultInteractionRulesToVersionThreeAndPreservesOtherEdits() throws IOException {
        var store = new SettingsStore(gameRoot, false);
        var original = store.current().withToolbar(new DesktopSettings.Toolbar(new DesktopSettings.Anchor(.2, .8), true))
                .withBinding(TOGGLE_SHOP, "F7")
                .withShop(new DesktopSettings.Shop(null, store.current().shop().category(), false));
        var json = new JsonMapper();
        ObjectNode old = json.valueToTree(original);
        old.put("schemaVersion", 3);
        old.remove("interaction");
        old.remove("spawn");
        Files.write(file(), json.writeValueAsBytes(old));

        var migrated = new SettingsStore(gameRoot, false);
        assertFalse(migrated.isReadOnly());
        assertEquals(original, migrated.current());
        assertEquals(new InteractionRules(1, 1), migrated.current().interaction());
        assertEquals(6, json.readTree(Files.readAllBytes(file())).path("schemaVersion").asInt());
        var custom = new InteractionRules(5, 5000);
        migrated.save(migrated.current().withInteraction(custom).withBinding(TOGGLE_SHOP, "B")
                .withToolbar(store.current().toolbar()).withShop(store.current().shop()));
        assertEquals(custom, new SettingsStore(gameRoot, false).current().interaction());
    }

    @Test
    void invalidThresholdsDoNotOverwriteTheSettingsFile() throws IOException {
        var json = new JsonMapper();
        new SettingsStore(gameRoot, false);
        var document = (ObjectNode) json.readTree(Files.readAllBytes(file()));
        ((ObjectNode) document.path("interaction")).put("goldSeedsPerRoach", 0);
        var bytes = json.writeValueAsBytes(document);
        Files.write(file(), bytes);
        var loaded = new SettingsStore(gameRoot, false);
        assertTrue(loaded.isReadOnly());
        assertEquals(InteractionRules.DEFAULT, loaded.current().interaction());
        assertArrayEquals(bytes, Files.readAllBytes(file()));
    }

    @Test
    void invalidLegacyBindingsCannotBePublishedDuringUpgrade() throws IOException {
        Files.createDirectories(file().getParent());
        String broken = """
                {"schemaVersion":1,"toolbar":{"anchor":null,"collapsed":false},
                 "keyBindings":{"SELECT_COMBAT":"B","SELECT_CLEANING":"B","SELECT_COLLECTION":"DIGIT3",
                                "CANCEL_TOOL":"ESCAPE","EJECT_CANISTER":"E"}}
                """;
        Files.writeString(file(), broken);
        assertTrue(new SettingsStore(gameRoot, false).isReadOnly());
        assertEquals(broken, Files.readString(file()));
    }

    @Test
    void restoresPositionAndShortcutAfterRestartThenResets() throws IOException {
        var store = new SettingsStore(gameRoot, false);
        var toolbar = new DesktopSettings.Toolbar(new DesktopSettings.Anchor(.25, .91), true);
        var changed = store.current().withToolbar(toolbar).withBinding(SELECT_COMBAT, "Ctrl + Shift + F6");
        store.save(changed);
        var restarted = new SettingsStore(gameRoot, false);
        assertEquals(changed, restarted.current());
        assertEquals(new KeyCodeCombination(KeyCode.F6, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN),
                restarted.current().shortcut(SELECT_COMBAT));
        restarted.reset();
        var restored = new SettingsStore(gameRoot, false);
        assertFalse(restored.isReadOnly());
        assertEquals(DesktopSettings.defaults(), restored.current());
        try (var files = Files.list(file().getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void developerProfileHasIndependentStorageAndReservesDeveloperKeys() throws IOException {
        var normal = new SettingsStore(gameRoot, false);
        var developer = new SettingsStore(gameRoot, true);
        normal.save(normal.current().withBinding(CANCEL_TOOL, "F3"));
        assertThrows(IllegalArgumentException.class, () -> developer.save(normal.current()));
        normal.save(normal.current().withBinding(CANCEL_TOOL, "F4"));
        assertThrows(IllegalArgumentException.class, () -> developer.save(normal.current()));
        developer.save(developer.current().withBinding(CANCEL_TOOL, "ALT+Q"));
        assertTrue(Files.isRegularFile(gameRoot.resolve("config/dev/settings.json")));
        assertEquals(normal.current(), new SettingsStore(gameRoot, false).current());
        assertEquals(developer.current(), new SettingsStore(gameRoot, true).current());
    }

    @Test
    void equivalentCombinationsCannotBeAssignedTwice() {
        var settings = DesktopSettings.defaults().withBinding(SELECT_COMBAT, "CTRL+SHIFT+Q");
        assertThrows(IllegalArgumentException.class, () -> settings.withBinding(CANCEL_TOOL, "shift+control+q"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "CTRL", "SHIFT+A+B", "SHIFT+SHIFT+J", "ALT+", "UNDEFINED", "NO_SUCH_KEY", "DIGIT2"})
    void rejectsInvalidBindings(String binding) {
        assertThrows(IllegalArgumentException.class, () -> DesktopSettings.defaults().withBinding(CANCEL_TOOL, binding));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "null", "{}", "{\"schemaVersion\":2}", "duplicate", "unknownKey",
            "future", "invalidAnchor", "wrongType", "trailing", "duplicateField"})
    void preservesUnusableFilesAndUsesSafeDefaults(String scenario) throws IOException {
        new SettingsStore(gameRoot, false);
        String valid = Files.readString(file());
        String broken = switch (scenario) {
            case "duplicate" -> valid.replace("DIGIT1", "DIGIT2");
            case "unknownKey" -> valid.replace("DIGIT1", "UNKNOWN_KEY");
            case "future" -> valid.replaceFirst("6", "7");
            case "invalidAnchor" -> valid.replace("null", "{\"x\":1.1,\"y\":0}");
            case "wrongType" -> valid.replace("false", "\"false\"");
            case "trailing" -> valid + "{}";
            case "duplicateField" -> "{\"schemaVersion\":1," + valid.substring(1);
            default -> scenario;
        };
        assertNotEquals(valid, broken);
        Files.writeString(file(), broken);
        var store = new SettingsStore(gameRoot, false);
        assertTrue(store.isReadOnly());
        assertEquals(DesktopSettings.defaults(), store.current());
        assertThrows(IOException.class, () -> store.save(store.current()));
        assertEquals(broken, Files.readString(file()));
    }

    @Test
    void failureToCreateDirectoryDoesNotPreventStartup() throws IOException {
        Files.writeString(gameRoot.resolve("config"), "occupied");
        var store = new SettingsStore(gameRoot, false);
        assertTrue(store.isReadOnly());
        assertEquals(DesktopSettings.defaults(), store.current());
    }

    @Test
    void failedSaveDoesNotPublishChanges() throws IOException {
        var store = new SettingsStore(gameRoot, false);
        Files.move(file().getParent(), gameRoot.resolve("previous"));
        Files.writeString(file().getParent(), "occupied");
        assertThrows(IOException.class, () -> store.save(store.current().withBinding(CANCEL_TOOL, "Q")));
        assertEquals(DesktopSettings.defaults(), store.current());
    }
}
