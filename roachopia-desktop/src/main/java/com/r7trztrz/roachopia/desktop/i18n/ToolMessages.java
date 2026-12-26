package com.r7trztrz.roachopia.desktop.i18n;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Resolves player-facing tool text independently of the numeric gameplay configuration.
 *
 * @author Simon Tian
 */
public final class ToolMessages {
    private static final ResourceBundle MESSAGES =
            ResourceBundle.getBundle("i18n.messages", Locale.SIMPLIFIED_CHINESE);

    private ToolMessages() {
    }

    public static String categoryName(ToolCategory category) {
        return MESSAGES.getString("tool.category." + category.name().toLowerCase(Locale.ROOT));
    }

    public static String name(ToolId id) {
        return MESSAGES.getString(key(id, "name"));
    }

    public static String description(ToolDefinition tool) {
        String text = MESSAGES.getString(key(tool.id(), "description"));
        if (tool.spec() instanceof ToolSpec.ChainLightningSpec lightning) {
            return new MessageFormat(text, MESSAGES.getLocale()).format(new Object[]{lightning.maxBounces()});
        }
        if (tool.spec() instanceof ToolSpec.GrabSpec grab) {
            return new MessageFormat(text, MESSAGES.getLocale()).format(new Object[]{grab.capacity()});
        }
        return text;
    }

    public static String toolbarLabel(String name) {
        return MESSAGES.getString("toolbar." + name);
    }

    public static String usage(ToolId id, String ejectShortcut) {
        return new MessageFormat(MESSAGES.getString(key(id, "usage")), MESSAGES.getLocale())
                .format(new Object[]{ejectShortcut});
    }

    public static String tooltip(ToolDefinition tool, String shortcut, String ejectShortcut) {
        String usage = usage(tool.id(), ejectShortcut);
        return new MessageFormat(MESSAGES.getString("toolbar.tooltip"), MESSAGES.getLocale())
                .format(new Object[]{name(tool.id()), tool.level(), shortcut, usage});
    }

    private static String key(ToolId id, String field) {
        return "tool." + id.name().toLowerCase(Locale.ROOT) + "." + field;
    }
}
