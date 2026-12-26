package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Player-owned vacuum contents. Intake deadlines and floor canisters belong to the session.
 *
 * @author Simon Tian
 */
public final class VacuumStorage {
    private final EnumMap<ToolId, List<Corpse>> loads = new EnumMap<>(ToolId.class);

    private long revision;

    /** Session-local marker for intake, sales, ejection and reset. */
    public long revision() {
        return revision;
    }

    /** Reject inconsistent batches rather than silently losing or duplicating sale value. */
    public static VacuumStorage restore(ToolCatalog catalog, Set<ToolId> owned, Map<ToolId, List<Corpse>> saved) {
        var storage = new VacuumStorage();
        var ids = new HashSet<UUID>();
        for (var entry : saved.entrySet()) {
            var id = entry.getKey();
            var load = entry.getValue();
            if (!(catalog.get(id).spec() instanceof ToolSpec.VacuumSpec spec)
                    || (!owned.contains(id) && !load.isEmpty()) || load.size() > spec.capacity()
                    || (spec.autoEject() && load.size() == spec.capacity())) {
                throw new IllegalArgumentException("Invalid saved vacuum load for " + id);
            }
            long total = 0;
            for (var body : load) {
                if (!ids.add(body.id())) {
                    throw new IllegalArgumentException("Duplicate stored corpse " + body.id());
                }
                total = Math.addExact(total, body.saleValue());
                storage.append(id, body);
            }
        }
        return storage;
    }

    public List<Corpse> contents(ToolId id) {
        return List.copyOf(loads.getOrDefault(Objects.requireNonNull(id), List.of()));
    }

    boolean hasSpace(ToolId id, int capacity) {
        return loads.getOrDefault(id, List.of()).size() < capacity;
    }

    int append(ToolId id, Corpse body) {
        var load = loads.computeIfAbsent(id, ignored -> new ArrayList<>());
        load.add(body);
        revision++;
        return load.size();
    }

    /** Explicit player progress reset, never part of a desktop clear. */
    public void reset() {
        if (!loads.isEmpty()) {
            loads.clear();
            revision++;
        }
    }

    void clear(ToolId id) {
        if (loads.remove(id) != null) {
            revision++;
        }
    }
}
