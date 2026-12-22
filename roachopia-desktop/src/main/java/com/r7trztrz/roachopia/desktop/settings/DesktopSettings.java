package com.r7trztrz.roachopia.desktop.settings;

import javafx.scene.input.KeyCodeCombination;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable desktop preferences. Progress and temporary tool state are stored separately.
 *
 * @author Simon Tian
 */
public record DesktopSettings(int schemaVersion, Toolbar toolbar, Map<InputAction, String> keyBindings) {
    public static final int VERSION = 1;

    /**
     * Preferred center as fractions of the usable screen, before edge clamping.
     *
     * @author Simon Tian
     */
    public record Anchor(double x, double y) {
        public Anchor {
            if (!(x >= 0 && x <= 1 && y >= 0 && y <= 1)) {
                throw new IllegalArgumentException("Toolbar anchor must be within the screen");
            }
        }
    }

    /**
     * A null anchor means bottom center, independent of the current screen size.
     *
     * @author Simon Tian
     */
    public record Toolbar(Anchor anchor, boolean collapsed) {
    }

    public DesktopSettings {
        if (schemaVersion != VERSION) {
            throw new IllegalArgumentException("Unsupported settings version: " + schemaVersion);
        }
        Objects.requireNonNull(toolbar, "toolbar");
        var bindings = new EnumMap<InputAction, String>(InputAction.class);
        bindings.putAll(keyBindings);
        var used = new HashSet<KeyCodeCombination>();
        for (var action : InputAction.values()) {
            String binding = Objects.requireNonNull(bindings.get(action), action.name());
            if (!used.add(InputAction.parse(binding))) {
                throw new IllegalArgumentException("Duplicate shortcut: " + binding);
            }
        }
        keyBindings = Map.copyOf(bindings);
    }

    public static DesktopSettings defaults() {
        var bindings = new EnumMap<InputAction, String>(InputAction.class);
        for (var action : InputAction.values()) {
            bindings.put(action, action.defaultBinding());
        }
        return new DesktopSettings(VERSION, new Toolbar(null, false), bindings);
    }

    public KeyCodeCombination shortcut(InputAction action) {
        return InputAction.parse(keyBindings.get(action));
    }

    public DesktopSettings withToolbar(Toolbar replacement) {
        return new DesktopSettings(schemaVersion, replacement, keyBindings);
    }

    public DesktopSettings withBinding(InputAction action, String binding) {
        var updated = new EnumMap<>(keyBindings);
        updated.put(action, binding);
        return new DesktopSettings(schemaVersion, toolbar, updated);
    }
}
