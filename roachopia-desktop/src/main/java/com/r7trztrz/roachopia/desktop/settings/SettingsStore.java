package com.r7trztrz.roachopia.desktop.settings;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;

/**
 * Owns one settings file per desktop session. A failed load must never silently
 * replace a user's unreadable file or settings written by a newer release.
 *
 * @author Simon Tian
 */
public final class SettingsStore {
    private static final System.Logger LOG = System.getLogger(SettingsStore.class.getName());
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    private final Path gameRoot;
    private final Path file;
    private final boolean developer;
    private DesktopSettings current = DesktopSettings.defaults();
    private boolean readOnly;

    public SettingsStore(Path gameRoot, boolean developer) {
        this.gameRoot = gameRoot;
        this.developer = developer;
        Path root = gameRoot.resolve("config");
        file = (developer ? root.resolve("dev") : root).resolve("settings.json");
        try {
            var document = JSON.readTree(Files.readAllBytes(file));
            var version = document.path("schemaVersion");
            boolean legacy = version.isInt() && version.intValue() >= 1 && version.intValue() < DesktopSettings.VERSION;
            if (legacy && version.intValue() == 1) {
                upgradeV1((ObjectNode) document);
            } else if (legacy && version.intValue() == 2) {
                if (!(document.get("shop") instanceof ObjectNode shop) || shop.has("animationsEnabled")) {
                    throw new IOException("Invalid version-two shop preferences");
                }
                shop.put("animationsEnabled", true);
            }
            if (legacy) {
                if ((version.intValue() < 5 && document.has("spawn")) || (version.intValue() < 4 && document.has("interaction"))) {
                    throw new IOException("Unexpected live preferences in legacy settings");
                }
                var upgraded = (ObjectNode) document;
                if (version.intValue() < 4) {
                    upgraded.set("interaction", JSON.valueToTree(DesktopSettings.defaults().interaction()));
                }
                if (version.intValue() < 5) {
                    upgraded.set("spawn", JSON.valueToTree(SpawnPolicy.DEFAULT));
                } else {
                    upgradeSpawnPolicy(upgraded);
                }
                upgraded.put("schemaVersion", DesktopSettings.VERSION);
            }
            var loaded = JSON.treeToValue(document, DesktopSettings.class);
            validate(loaded);
            current = loaded;
            if (legacy) {
                try {
                    write(loaded, true);
                } catch (IOException failure) {
                    readOnly = true;
                    LOG.log(System.Logger.Level.WARNING, "Cannot persist upgraded settings", failure);
                }
            }
        } catch (NoSuchFileException missing) {
            try {
                // Do not replace a file created by another instance during startup.
                write(current, false);
            } catch (IOException error) {
                fallback(error);
            }
        } catch (IOException | IllegalArgumentException error) {
            fallback(error);
        }
    }

    /** Version five accepted positive longs without an upper bound. */
    private static void upgradeSpawnPolicy(ObjectNode document) throws IOException {
        if (!(document.get("spawn") instanceof ObjectNode spawn) || spawn.has("maxRoaches")) {
            throw new IOException("Invalid version-five spawn settings");
        }
        clampLegacyValue(spawn, "capacity", SpawnPolicy.MAX_CAPACITY);
        clampLegacyValue(spawn, "perSecond", SpawnPolicy.MAX_RATE);
        spawn.put("maxRoaches", SpawnPolicy.DEFAULT.maxRoaches());
    }

    private static void clampLegacyValue(ObjectNode spawn, String field, int maximum) throws IOException {
        var value = spawn.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw new IOException("Invalid legacy spawn setting: " + field);
        }
        spawn.put(field, Math.min(maximum, value.longValue()));
    }

    /** Preserve all five legacy shortcuts, including custom assignments of the new default. */
    private static void upgradeV1(ObjectNode document) throws IOException {
        if (document.has("shop") || !(document.get("keyBindings") instanceof ObjectNode keys)
                || keys.has(InputAction.TOGGLE_SHOP.name())) {
            throw new IOException("Invalid version-one settings");
        }
        var used = new HashSet<KeyCodeCombination>();
        for (var key : keys) {
            if (!key.isTextual()) {
                throw new IOException("Invalid shortcut in version-one settings");
            }
            used.add(InputAction.parse(key.textValue()));
        }
        var candidates = List.of(InputAction.TOGGLE_SHOP.defaultBinding(), "CTRL+B", "SHIFT+B",
                "ALT+B", "CTRL+SHIFT+B", "CTRL+ALT+B");
        var binding = candidates.stream().filter(key -> !used.contains(InputAction.parse(key)))
                .findFirst().orElseThrow(() -> new IOException("No available shop shortcut"));
        keys.put(InputAction.TOGGLE_SHOP.name(), binding);
        document.set("shop", JSON.valueToTree(DesktopSettings.defaults().shop()));
    }

    private void fallback(Exception error) {
        readOnly = true;
        LOG.log(System.Logger.Level.WARNING, "Using read-only defaults for {0}: {1}", file, error.getMessage());
    }

    private void validate(DesktopSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("Empty settings");
        }
        if (developer) {
            var metrics = new KeyCodeCombination(KeyCode.F3);
            var tools = new KeyCodeCombination(KeyCode.F4);
            for (var action : InputAction.values()) {
                var key = settings.shortcut(action);
                if (metrics.equals(key) || tools.equals(key)) {
                    throw new IllegalArgumentException("F3 and F4 are reserved for developer controls");
                }
            }
        }
    }

    public Path gameRoot() {
        return gameRoot;
    }

    public boolean developer() {
        return developer;
    }

    public DesktopSettings current() {
        return current;
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    /** Publish changes only after the new file has been written successfully. */
    public void save(DesktopSettings settings) throws IOException {
        if (readOnly) {
            throw new IOException("Settings file is read-only: " + file);
        }
        validate(settings);
        write(settings, true);
        current = settings;
    }

    public void reset() throws IOException {
        save(DesktopSettings.defaults());
    }

    private void write(DesktopSettings settings, boolean replace) throws IOException {
        Path directory = Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(directory, "settings-", ".tmp");
        try {
            JSON.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), settings);
            if (!replace) {
                Files.move(temp, file);
            } else {
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
