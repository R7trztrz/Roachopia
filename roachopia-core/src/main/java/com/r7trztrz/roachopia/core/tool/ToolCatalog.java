package com.r7trztrz.roachopia.core.tool;

import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable lookup of all tools and their level-ordered upgrade paths.
 * The catalog describes progression independently of a player's purchases.
 *
 * @author Simon Tian
 */
public final class ToolCatalog {
    private final EnumMap<ToolId, ToolDefinition> byId = new EnumMap<>(ToolId.class);
    private final EnumMap<ToolCategory, List<ToolDefinition>> byCategory = new EnumMap<>(ToolCategory.class);

    public ToolCatalog(Collection<ToolDefinition> definitions) {
        Objects.requireNonNull(definitions, "definitions");
        for (ToolDefinition definition : definitions) {
            Objects.requireNonNull(definition, "definition");
            if (byId.putIfAbsent(definition.id(), definition) != null) {
                throw new IllegalArgumentException("Duplicate tool ID: " + definition.id());
            }
        }
        EnumSet<ToolId> missing = EnumSet.allOf(ToolId.class);
        missing.removeAll(byId.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Missing tool definitions: " + missing);
        }

        for (ToolCategory category : ToolCategory.values()) {
            List<ToolDefinition> path = byId.values().stream()
                    .filter(tool -> tool.category() == category)
                    .sorted(Comparator.comparingInt(ToolDefinition::level))
                    .toList();
            validatePath(category, path);
            byCategory.put(category, path);
        }
    }

    private static void validatePath(ToolCategory category, List<ToolDefinition> path) {
        if (path.isEmpty()) {
            throw new IllegalArgumentException("No tools in category " + category);
        }
        for (int i = 0; i < path.size(); i++) {
            ToolDefinition tool = path.get(i);
            if (tool.level() != i + 1) {
                throw new IllegalArgumentException("Invalid " + category + " progression at " + tool.id()
                        + ": expected level " + (i + 1) + ", found " + tool.level());
            }
        }
    }

    public ToolDefinition get(ToolId id) {
        return byId.get(Objects.requireNonNull(id, "id"));
    }

    /** Returns an unmodifiable path starting with the free level-one tool. */
    public List<ToolDefinition> toolsIn(ToolCategory category) {
        return byCategory.get(Objects.requireNonNull(category, "category"));
    }

    public ToolDefinition starter(ToolCategory category) {
        return toolsIn(category).get(0);
    }

    /** The current one-based level is the zero-based index of the next tool. */
    public Optional<ToolDefinition> nextUpgrade(ToolId id) {
        ToolDefinition current = get(id);
        List<ToolDefinition> path = toolsIn(current.category());
        return current.level() == path.size() ? Optional.empty() : Optional.of(path.get(current.level()));
    }
}
