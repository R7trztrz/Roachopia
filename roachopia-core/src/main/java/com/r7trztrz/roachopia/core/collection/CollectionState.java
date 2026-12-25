package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Owns temporary cargo and routes vacuum transfers to player-owned storage.
 * Snapshots remain stable after drops, equipment changes and ejections.
 *
 * @author Simon Tian
 */
final class CollectionState {
    private final ArrayDeque<Corpse> carried = new ArrayDeque<>();
    private final VacuumStorage vacuums;

    CollectionState(VacuumStorage vacuums) {
        this.vacuums = Objects.requireNonNull(vacuums);
    }

    boolean canAccept(ToolDefinition tool) {
        if (tool.spec() instanceof ToolSpec.GrabSpec grab) {
            return carried.size() < grab.capacity();
        }
        if (tool.spec() instanceof ToolSpec.ScoopSpec scoop) {
            return carried.size() < scoop.capacity();
        }
        return tool.spec() instanceof ToolSpec.VacuumSpec vacuum
                && vacuums.hasSpace(tool.id(), vacuum.capacity());
    }

    /** Returns true when the newly loaded vacuum requires automatic ejection. */
    boolean store(ToolDefinition tool, Corpse corpse) {
        if (!canAccept(tool)) {
            throw new IllegalStateException("Tool cannot accept cargo: " + tool.id());
        }
        if (tool.spec() instanceof ToolSpec.VacuumSpec vacuum) {
            int count = vacuums.append(tool.id(), corpse);
            return vacuum.autoEject() && count == vacuum.capacity();
        }
        carried.addLast(corpse);
        return false;
    }

    int carriedCount() {
        return carried.size();
    }

    List<Corpse> carriedCorpses() {
        return List.copyOf(carried);
    }

    List<Corpse> vacuumLoad(ToolId id) {
        return vacuums.contents(id);
    }

    void clearLoad(ToolId id) {
        vacuums.clear(id);
    }

    /** A failed transfer leaves the current item and the remaining cargo in place. */
    void transferCarried(Consumer<Corpse> receiver) {
        while (!carried.isEmpty()) {
            receiver.accept(carried.getFirst());
            carried.removeFirst();
        }
    }

    void discardCarried() {
        carried.clear();
    }
}
