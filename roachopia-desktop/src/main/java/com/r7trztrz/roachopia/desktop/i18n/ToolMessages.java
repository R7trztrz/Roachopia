package com.r7trztrz.roachopia.desktop.i18n;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.util.Locale;

/**
 * Resolves player-facing tool text independently of the numeric gameplay configuration.
 *
 * @author Simon Tian
 */
public final class ToolMessages {
    private ToolMessages() {
    }

    public static String categoryName(ToolCategory category) {
        return I18n.MESSAGES.text("tool.category." + category.name().toLowerCase(Locale.ROOT));
    }

    public static String name(ToolId id) {
        return I18n.MESSAGES.text(key(id, "name"));
    }

    public static String description(ToolDefinition tool) {
        String key = key(tool.id(), "description");
        if (tool.spec() instanceof ToolSpec.ChainLightningSpec lightning) {
            return I18n.MESSAGES.format(key, lightning.maxBounces());
        }
        if (tool.spec() instanceof ToolSpec.GrabSpec grab) {
            return I18n.MESSAGES.format(key, grab.capacity());
        }
        return I18n.MESSAGES.text(key);
    }

    public static String toolbarLabel(String name) {
        return I18n.MESSAGES.text("toolbar." + name);
    }

    public static String usage(ToolId id, String ejectShortcut) {
        return I18n.MESSAGES.format(key(id, "usage"), ejectShortcut);
    }

    public static String tooltip(ToolDefinition tool, String shortcut, String ejectShortcut) {
        String usage = usage(tool.id(), ejectShortcut);
        return I18n.MESSAGES.format("toolbar.tooltip", name(tool.id()), tool.level(), shortcut, usage);
    }

    private static String key(ToolId id, String field) {
        return "tool." + id.name().toLowerCase(Locale.ROOT) + "." + field;
    }
}
