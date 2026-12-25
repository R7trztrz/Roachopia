package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies ownership, ordering and failure recovery across tool and world storage.
 *
 * @author Simon Tian
 */
class CollectionSystemTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final CollectionSystem collection = new CollectionSystem(world);

    private Corpse kill() {
        var id = world.spawnRoach().orElseThrow().id();
        return world.killRoach(id, SLIPPER, true).orElseThrow().corpse();
    }

    @Test
    void scoopRespectsCapacityAndDropsInPickupOrderWithoutMovingStains() {
        for (int i = 0; i < 6; i++) {
            kill();
        }
        world.update(.25);
        var bodies = List.copyOf(world.corpses());
        var stains = List.copyOf(world.stains());
        var scoop = catalog.get(SCOOP);
        for (int i = 0; i < bodies.size(); i++) {
            assertEquals(i < 5, collection.collect(scoop, bodies.get(i).id(), 50, 60));
        }
        assertEquals(List.of(bodies.get(5)), world.corpses());
        var snapshot = collection.carriedCorpses();
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        collection.dropCarried(70, 80);
        collection.dropCarried(90, 100);
        assertEquals(bodies.subList(0, 5), snapshot);
        assertTrue(collection.carriedCorpses().isEmpty());
        assertEquals(6, world.corpses().size());
        for (int i = 0; i < snapshot.size(); i++) {
            var dropped = world.corpses().get(i + 1);
            assertEquals(snapshot.get(i).id(), dropped.id());
            assertEquals(70, dropped.x());
            assertEquals(80, dropped.y());
        }
        assertEquals(stains, world.stains());
    }

    @Test
    void failedTransferRetainsOnlyUndeliveredCargo() {
        var state = new CollectionState(new VacuumStorage());
        var scoop = catalog.get(SCOOP);
        var first = kill();
        var second = kill();
        world.update(.25);
        state.store(scoop, world.collectCorpse(first.id()).orElseThrow());
        state.store(scoop, world.collectCorpse(second.id()).orElseThrow());
        var delivered = new ArrayList<Corpse>();
        assertThrows(IllegalStateException.class, () -> state.transferCarried(corpse -> {
            if (corpse == second) {
                throw new IllegalStateException("Destination unavailable");
            }
            delivered.add(corpse);
        }));
        assertEquals(List.of(second), state.carriedCorpses());
        state.transferCarried(delivered::add);
        assertEquals(List.of(first, second), delivered);
    }

    @Test
    void failedEjectionKeepsLoadUntilAValidCanisterIsAccepted() {
        var corpse = kill();
        world.update(.25);
        var vacuum = catalog.get(POWER_VACUUM);
        assertTrue(collection.collect(vacuum, corpse.id(), 0, 0));
        var snapshot = collection.vacuumLoad(POWER_VACUUM);
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        assertThrows(IllegalArgumentException.class, () -> collection.ejectCanister(vacuum, Double.NaN, 0));
        assertTrue(world.canisters().isEmpty());
        assertEquals(List.of(corpse), collection.vacuumLoad(POWER_VACUUM));
        assertTrue(collection.ejectCanister(vacuum, 90, 100));
        assertFalse(collection.ejectCanister(vacuum, 90, 100));
        assertEquals(1, world.canisters().size());
        assertEquals(snapshot, world.canisters().get(0).contents());
        assertTrue(collection.vacuumLoad(POWER_VACUUM).isEmpty());
    }

    @Test
    void otherToolsCannotRemoveSettledCorpses() {
        var corpse = kill();
        world.update(.25);
        assertFalse(collection.collect(catalog.get(TISSUE), corpse.id(), 0, 0));
        assertFalse(collection.collect(catalog.get(INSECTICIDE), corpse.id(), 0, 0));
        assertEquals(List.of(corpse), world.corpses());
        assertTrue(collection.carriedCorpses().isEmpty());
    }
}
