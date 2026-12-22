package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises transfers between the living population and persistent desktop entities.
 *
 * @author Simon Tian
 */
class WorldEntityTest {
    private final GameWorld world = new GameWorld(800, 600, new GameWorldConfig(1, 64), new Random(42));

    private DeathResult strike() {
        Roach roach = world.spawnRoach().orElseThrow();
        roach.reposition(100, 200, 45);
        return world.killRoach(roach.id(), ToolId.SLIPPER, true).orElseThrow();
    }

    @Test
    void convertsOnceAndImmediatelyReleasesThePopulationSlot() {
        var corpses = world.corpses();
        var stains = world.stains();
        DeathResult result = strike();
        Corpse corpse = result.corpse();

        assertTrue(world.canSpawn());
        assertTrue(world.killRoach(corpse.id(), ToolId.SLIPPER, true).isEmpty());
        assertEquals(List.of(corpse), corpses);
        assertEquals(List.of(result.stain().orElseThrow()), stains);
        assertThrows(UnsupportedOperationException.class, corpses::clear);
        assertThrows(UnsupportedOperationException.class, stains::clear);
        assertTrue(world.spawnRoach().isPresent());
    }

    @Test
    void invalidKillLeavesTheResidentAvailableForANonSplatteringHit() {
        Roach roach = world.spawnRoach().orElseThrow();
        assertThrows(IllegalArgumentException.class,
                () -> world.killRoach(roach.id(), ToolId.INSECTICIDE, true));
        assertSame(roach, world.roaches().get(0));
        assertTrue(world.corpses().isEmpty());
        var result = world.killRoach(roach.id(), ToolId.INSECTICIDE, false).orElseThrow();
        assertEquals(roach.id(), result.corpse().id());
        assertTrue(result.stain().isEmpty());
        assertTrue(world.stains().isEmpty());
    }

    @Test
    void pickupUsesSimulationTimeEvenWithoutLivingResidents() {
        world.update(3);
        Corpse corpse = strike().corpse();
        assertEquals(3, corpse.deathTimeSeconds());
        world.update(0.125);
        assertTrue(world.collectCorpse(corpse.id()).isEmpty());
        world.update(0);
        assertThrows(IllegalArgumentException.class, () -> world.update(Double.NaN));
        assertEquals(3.125, world.gameTimeSeconds());
        world.update(0.125);
        assertSame(corpse, world.collectCorpse(corpse.id()).orElseThrow());
        assertTrue(world.collectCorpse(corpse.id()).isEmpty());
        assertEquals(1, world.stains().size());
    }

    @Test
    void oneStrokeCanCleanOverlappingStainsWithoutRemovingBodies() {
        var first = strike().stain().orElseThrow();
        var second = strike().stain().orElseThrow();
        assertEquals(0, world.cleanStains(s -> s.id().equals(first.id()), 2));
        assertEquals(3, first.durability());
        assertEquals(5, second.durability());
        assertEquals(2, world.cleanStains(s -> s.x() == 100 && s.y() == 200, 5));
        assertEquals(0, world.cleanStains(s -> true, 1));
        assertTrue(world.stains().isEmpty());
        assertEquals(2, world.corpses().size());
    }

    @Test
    void canisterContentsCannotAlsoBelongToTheGroundOrAnotherCanister() {
        var view = world.canisters();
        Corpse corpse = strike().corpse();
        var load = List.of(corpse);
        var canister = DustCanister.eject(10, 10, load);
        assertThrows(IllegalArgumentException.class, () -> world.addCanister(canister));
        world.update(1);
        world.collectCorpse(corpse.id()).orElseThrow();
        world.addCanister(canister);
        assertThrows(IllegalArgumentException.class, () -> world.addCanister(DustCanister.eject(20, 20, load)));
        assertThrows(IllegalArgumentException.class, () -> world.addCanister(canister));
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertEquals(List.of(canister), view);
        assertSame(canister, world.collectCanister(canister.id()).orElseThrow());
        assertTrue(world.collectCanister(canister.id()).isEmpty());
        assertTrue(view.isEmpty());
    }

    @Test
    void clearPreservesTimeAndConfigurationWithoutExpiringGroundEntitiesEarly() {
        var corpse = strike().corpse();
        world.update(1);
        world.addCanister(DustCanister.eject(40, 40, List.of(world.collectCorpse(corpse.id()).orElseThrow())));
        strike();
        world.update(3600);
        assertEquals(2, world.stains().size());
        assertEquals(1, world.corpses().size());
        assertEquals(1, world.canisters().size());
        world.spawnRoach().orElseThrow();
        world.clear();
        assertTrue(world.roaches().isEmpty());
        assertTrue(world.corpses().isEmpty());
        assertTrue(world.stains().isEmpty());
        assertTrue(world.canisters().isEmpty());
        assertEquals(3601, world.gameTimeSeconds());
        assertEquals(1, world.config().maxRoaches());
        assertTrue(world.canSpawn());
    }
}
