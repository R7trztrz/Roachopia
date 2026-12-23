package com.r7trztrz.roachopia.desktop.settings;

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
        assertTrue(Files.readString(file()).contains("schemaVersion"));
        assertThrows(UnsupportedOperationException.class, () -> store.current().keyBindings().clear());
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
            case "future" -> valid.replaceFirst("1", "2");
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
