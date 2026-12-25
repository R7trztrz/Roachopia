package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Owns temporary cargo for the current gesture and separate loads for each vacuum.
 * Snapshots remain stable after drops, equipment changes and ejections.
 *
 * @author Simon Tian
 */
final class CollectionState {
    private final ArrayDeque<Corpse> carried = new ArrayDeque<>();
    private final EnumMap<ToolId, List<Corpse>> loads = new EnumMap<>(ToolId.class);

    boolean canAccept(ToolDefinition tool) {
        if (tool.spec() instanceof ToolSpec.GrabSpec grab) {
            return carried.size() < grab.capacity();
        }
        if (tool.spec() instanceof ToolSpec.ScoopSpec scoop) {
            return carried.size() < scoop.capacity();
        }
        return tool.spec() instanceof ToolSpec.VacuumSpec vacuum
                && loads.getOrDefault(tool.id(), List.of()).size() < vacuum.capacity();
    }

    /** Returns true when the newly loaded vacuum requires automatic ejection. */
    boolean store(ToolDefinition tool, Corpse corpse) {
        if (!canAccept(tool)) {
            throw new IllegalStateException("Tool cannot accept cargo: " + tool.id());
        }
        if (tool.spec() instanceof ToolSpec.VacuumSpec vacuum) {
            var load = loads.computeIfAbsent(tool.id(), key -> new ArrayList<>());
            load.add(corpse);
            return vacuum.autoEject() && load.size() == vacuum.capacity();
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
        return List.copyOf(loads.getOrDefault(Objects.requireNonNull(id, "id"), List.of()));
    }

    void clearLoad(ToolId id) {
        loads.remove(id);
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
