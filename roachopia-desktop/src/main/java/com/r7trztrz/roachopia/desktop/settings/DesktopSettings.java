package com.r7trztrz.roachopia.desktop.settings;

import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import com.r7trztrz.roachopia.desktop.shop.ShopCategory;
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
public record DesktopSettings(int schemaVersion, Toolbar toolbar, Shop shop,
                              Map<InputAction, String> keyBindings, InteractionRules interaction, SpawnPolicy spawn) {
    public static final int VERSION = 6;

    /**
     * A null center restores the default shop placement without changing the last tab.
     *
     * @author Simon Tian
     */
    public record Shop(Anchor anchor, ShopCategory category, boolean animationsEnabled) {
        public Shop {
            Objects.requireNonNull(category, "category");
        }
    }

    /**
     * Preferred center as fractions of the usable screen, before edge clamping.
     *
     * @author Simon Tian
     */
    public record Anchor(double x, double y) {
        public Anchor {
            if (!(x >= 0 && x <= 1 && y >= 0 && y <= 1)) {
                throw new IllegalArgumentException("Anchor must be within the screen");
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
        Objects.requireNonNull(shop, "shop");
        Objects.requireNonNull(interaction, "interaction");
        Objects.requireNonNull(spawn, "spawn");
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
        return new DesktopSettings(VERSION, new Toolbar(null, false), new Shop(null, ShopCategory.COMBAT, true),
                bindings, InteractionRules.DEFAULT, SpawnPolicy.DEFAULT);
    }

    public KeyCodeCombination shortcut(InputAction action) {
        return InputAction.parse(keyBindings.get(action));
    }

    public DesktopSettings withToolbar(Toolbar replacement) {
        return new DesktopSettings(schemaVersion, replacement, shop, keyBindings, interaction, spawn);
    }

    public DesktopSettings withShop(Shop replacement) {
        return new DesktopSettings(schemaVersion, toolbar, replacement, keyBindings, interaction, spawn);
    }

    public DesktopSettings withInteraction(InteractionRules replacement) {
        return new DesktopSettings(schemaVersion, toolbar, shop, keyBindings, replacement, spawn);
    }

    public DesktopSettings withSpawn(SpawnPolicy replacement) {
        return new DesktopSettings(schemaVersion, toolbar, shop, keyBindings, interaction, replacement);
    }

    public DesktopSettings withBinding(InputAction action, String binding) {
        var updated = new EnumMap<>(keyBindings);
        updated.put(action, binding);
        return new DesktopSettings(schemaVersion, toolbar, shop, updated, interaction, spawn);
    }
}
