package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Tracks permanent ownership and one equipped tool per category for a single player.
 * Selecting a pointer tool and paying for upgrades are separate operations.
 *
 * @author Simon Tian
 */
public final class Equipment {
    private final ToolCatalog catalog;
    private final EnumSet<ToolId> owned = EnumSet.noneOf(ToolId.class);
    private final EnumMap<ToolCategory, ToolId> equipped = new EnumMap<>(ToolCategory.class);
    private final EnumMap<ToolCategory, Long> revisions = new EnumMap<>(ToolCategory.class);

    private long progressRevision;

    /** Includes ownership resets even when every starter was already equipped. */
    public long progressRevision() {
        return progressRevision;
    }

    public Equipment(ToolCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        reset();
    }

    /** Rebuild ownership in catalog order before restoring each independent slot. */
    static Equipment restore(ToolCatalog catalog, Set<ToolId> owned, Map<ToolCategory, ToolId> equipped) {
        var gear = new Equipment(catalog);
        for (var category : ToolCategory.values()) {
            if (!owned.contains(catalog.starter(category).id())) {
                throw new IllegalArgumentException("Missing starter for " + category);
            }
            for (var tool : catalog.toolsIn(category)) {
                if (owned.contains(tool.id()) && !gear.owns(tool.id()) && !gear.unlock(tool.id())) {
                    throw new IllegalArgumentException("Missing prerequisite for " + tool.id());
                }
            }
            var id = equipped.get(category);
            if (id == null || id.category() != category || !gear.equip(id)) {
                throw new IllegalArgumentException("Invalid equipped tool for " + category);
            }
        }
        return gear;
    }

    void reset() {
        progressRevision++;
        owned.clear();
        for (ToolCategory category : ToolCategory.values()) {
            ToolId starter = catalog.starter(category).id();
            owned.add(starter);
            equip(starter);
        }
    }

    public boolean owns(ToolId id) {
        return owned.contains(Objects.requireNonNull(id, "id"));
    }

    public ToolDefinition equipped(ToolCategory category) {
        return catalog.get(equipped.get(Objects.requireNonNull(category, "category")));
    }

    /** Returns a snapshot that remains stable while the player unlocks more tools. */
    public Set<ToolId> ownedTools() {
        return Set.copyOf(owned);
    }

    /** Returns a snapshot of slot assignments without exposing mutable player state. */
    public Map<ToolCategory, ToolId> equippedTools() {
        return Map.copyOf(equipped);
    }

    /** Progress follows ownership even when a lower-level tool is equipped. */
    public Optional<ToolDefinition> nextUnlock(ToolCategory category) {
        return catalog.toolsIn(category).stream()
                .filter(tool -> !owned.contains(tool.id()))
                .findFirst();
    }

    /** Checks prerequisites only. The shop checks the available balance separately. */
    public boolean canUnlock(ToolId id) {
        Objects.requireNonNull(id, "id");
        return nextUnlock(id.category()).filter(tool -> tool.id() == id).isPresent();
    }

    /** Grants and equips the next upgrade. A locked or previously owned tool changes nothing. */
    public boolean unlock(ToolId id) {
        if (!canUnlock(id)) {
            return false;
        }
        owned.add(id);
        return equip(id);
    }

    /** Returns false for unowned tools. Equipping an already active tool is idempotent. */
    public boolean equip(ToolId id) {
        if (!owns(id)) {
            return false;
        }
        if (equipped.put(id.category(), id) != id) {
            progressRevision++;
            revisions.merge(id.category(), 1L, Long::sum);
        }
        return true;
    }

    /** Detects slot changes even if the original tool was re-equipped between frames. */
    public long revision(ToolCategory category) {
        return revisions.getOrDefault(Objects.requireNonNull(category, "category"), 0L);
    }
}
