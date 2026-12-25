package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;

/**
 * Player-owned vacuum contents. Intake deadlines and floor canisters belong to the session.
 *
 * @author Simon Tian
 */
public final class VacuumStorage {
    private final EnumMap<ToolId, List<Corpse>> loads = new EnumMap<>(ToolId.class);

    public List<Corpse> contents(ToolId id) {
        return List.copyOf(loads.getOrDefault(Objects.requireNonNull(id), List.of()));
    }

    boolean hasSpace(ToolId id, int capacity) {
        return loads.getOrDefault(id, List.of()).size() < capacity;
    }

    int append(ToolId id, Corpse body) {
        var load = loads.computeIfAbsent(id, ignored -> new ArrayList<>());
        load.add(body);
        return load.size();
    }

    /** Explicit player progress reset, never part of a desktop clear. */
    public void reset() {
        loads.clear();
    }

    void clear(ToolId id) {
        loads.remove(id);
    }
}
