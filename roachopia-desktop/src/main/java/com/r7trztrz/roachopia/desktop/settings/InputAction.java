package com.r7trztrz.roachopia.desktop.settings;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;

import java.util.EnumSet;
import java.util.Locale;

/**
 * Stable action names used by the settings file and local JavaFX accelerators.
 *
 * @author Simon Tian
 */
public enum InputAction {
    SELECT_COMBAT(KeyCode.DIGIT1),
    SELECT_CLEANING(KeyCode.DIGIT2),
    SELECT_COLLECTION(KeyCode.DIGIT3),
    CANCEL_TOOL(KeyCode.ESCAPE),
    EJECT_CANISTER(KeyCode.E),
    TOGGLE_SHOP(KeyCode.B);

    private final KeyCode defaultKey;

    InputAction(KeyCode defaultKey) {
        this.defaultKey = defaultKey;
    }

    /** Keep displayed key badges and selection accelerators on the same binding. */
    public static InputAction forSlot(ToolCategory slot) {
        return switch (slot) {
            case COMBAT -> SELECT_COMBAT;
            case CLEANING -> SELECT_CLEANING;
            case COLLECTION -> SELECT_COLLECTION;
        };
    }

    public String defaultBinding() {
        return defaultKey.name();
    }

    /** Use JavaFX enum names to distinguish number row keys from the numeric keypad. */
    static KeyCodeCombination parse(String binding) {
        String[] parts = binding.toUpperCase(Locale.ROOT).split("\\+", -1);
        var modifiers = EnumSet.noneOf(KeyCode.class);
        for (int i = 0; i < parts.length - 1; i++) {
            String token = parts[i].strip();
            KeyCode modifier = KeyCode.valueOf(token.equals("CTRL") ? "CONTROL" : token);
            if (!modifiers.add(modifier)) {
                throw new IllegalArgumentException("Repeated modifier: " + token);
            }
        }
        KeyCode key = KeyCode.valueOf(parts[parts.length - 1].strip());
        if (key == KeyCode.UNDEFINED || key.isModifierKey() || key == KeyCode.SHORTCUT) {
            throw new IllegalArgumentException("Expected a primary key: " + key);
        }
        return new KeyCodeCombination(key, modifiers.stream().map(code -> switch (code) {
            case SHIFT -> KeyCombination.SHIFT_DOWN;
            case CONTROL -> KeyCombination.CONTROL_DOWN;
            case ALT -> KeyCombination.ALT_DOWN;
            case META -> KeyCombination.META_DOWN;
            default -> throw new IllegalArgumentException("Invalid modifier: " + code);
        }).toArray(KeyCombination.Modifier[]::new));
    }
}
