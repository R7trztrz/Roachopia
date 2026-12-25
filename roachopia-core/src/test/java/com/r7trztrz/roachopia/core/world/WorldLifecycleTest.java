package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the complete desktop lifecycle across frame rates and ownership transfers.
 *
 * @author Simon Tian
 */
class WorldLifecycleTest {
    private final GameWorld world = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(42));

    private DeathResult kill(ToolId tool, boolean splattered) {
        Roach roach = world.spawnRoach().orElseThrow();
        roach.reposition(320, 240, 90);
        return world.killRoach(roach.id(), tool, splattered).orElseThrow();
    }

    @ParameterizedTest
    @CsvSource({"30, 8", "60, 15", "120, 30"})
    void pickupSucceedsOnTheFirstFrameAtOrAfterTheDeadline(int fps, int frame) {
        Corpse corpse = kill(ToolId.SWATTER, true).corpse();
        for (int i = 1; i < frame; i++) {
            world.update(1.0 / fps);
            assertTrue(world.collectCorpse(corpse.id()).isEmpty());
        }
        world.update(1.0 / fps);
        assertSame(corpse, world.collectCorpse(corpse.id()).orElseThrow());
    }

    @ParameterizedTest
    @CsvSource({"30, 7, 8", "60, 7, 15", "120, 1, 30"})
    void delayedDeathAllowsPickupAndImmediateDropOnTheFirstEligibleFrame(int fps, int warmup, int frames) {
        for (int i = 0; i < warmup; i++) {
            world.update(1.0 / fps);
        }
        var corpse = kill(ToolId.SLIPPER, true).corpse();
        for (int i = 1; i < frames; i++) {
            world.update(1.0 / fps);
            assertTrue(world.collectCorpse(corpse.id()).isEmpty());
        }
        world.update(1.0 / fps);
        var picked = world.collectCorpse(corpse.id()).orElseThrow();
        world.dropCorpse(picked, 100, 200);
        assertEquals(corpse.id(), world.collectCorpse(corpse.id()).orElseThrow().id());
        assertTrue(world.corpses().isEmpty());
        assertEquals(1, world.stains().size());
    }

    @Test
    void eachCorpseKeepsItsOwnDeadlineWhileStainsAreCleanedFirst() {
        var first = kill(ToolId.ELECTRIC_SWATTER, true);
        world.update(0.125);
        var second = kill(ToolId.ELECTRIC_SWATTER, false);
        assertEquals(CorpseAppearance.FLATTENED, first.corpse().corpseAppearance());
        assertEquals(CorpseAppearance.CHARRED, second.corpse().corpseAppearance());
        assertEquals(1, world.cleanStains(s -> true, 5));

        world.update(0.125);
        assertTrue(world.collectCorpse(second.corpse().id()).isEmpty());
        assertSame(first.corpse(), world.collectCorpse(first.corpse().id()).orElseThrow());
        world.update(0.125);
        assertSame(second.corpse(), world.collectCorpse(second.corpse().id()).orElseThrow());
        assertTrue(world.stains().isEmpty());
    }

    @Test
    void multipleLoadsSurviveVacuumReuseAndCanBeCollectedOutOfOrder() {
        List<Corpse> load = new ArrayList<>();
        for (int i = 0; i < 23; i++) {
            kill(ToolId.SLIPPER, true);
        }
        world.update(0.25);
        // Collect in reverse draw order without iterating a mutating live view.
        while (!world.corpses().isEmpty()) {
            var top = world.corpses().get(world.corpses().size() - 1);
            load.add(world.collectCorpse(top.id()).orElseThrow());
            if (load.size() == DustCanister.CAPACITY || world.corpses().isEmpty()) {
                world.addCanister(DustCanister.eject(100, 200, load));
                load.clear();
            }
        }
        var full = world.canisters().get(0);
        var partial = world.canisters().get(1);
        assertEquals(15L, world.collectCanister(partial.id()).orElseThrow().totalSaleValue());
        assertTrue(world.collectCanister(partial.id()).isEmpty());
        assertEquals(100L, world.collectCanister(full.id()).orElseThrow().totalSaleValue());
        assertEquals(23, world.cleanStains(s -> true, 5));
        assertTrue(world.canisters().isEmpty());
    }

    @Test
    void groundEntitiesCanOutnumberResidentsWithoutBlockingNewArrivals() {
        world.setMaxRoaches(1);
        for (int i = 0; i < 125; i++) {
            kill(ToolId.SLIPPER, true);
        }
        Roach last = world.spawnRoach().orElseThrow();
        assertFalse(world.canSpawn());
        assertTrue(world.removeRoach(last.id()));
        assertTrue(world.killRoach(last.id(), ToolId.SLIPPER, true).isEmpty());
        assertEquals(125, world.corpses().size());
        assertEquals(125, world.stains().size());
        assertTrue(world.canSpawn());
    }

    @Test
    void desktopClearDoesNotDestroyAnAlreadyCollectedLoad() {
        var corpse = kill(ToolId.INSECTICIDE, false).corpse();
        world.update(0.25);
        var load = List.of(world.collectCorpse(corpse.id()).orElseThrow());
        kill(ToolId.SLIPPER, true);
        world.clear();
        var canister = DustCanister.eject(100, 200, load);
        world.addCanister(canister);
        assertSame(corpse, world.canisters().get(0).contents().get(0));
        assertTrue(world.corpses().isEmpty());
        assertTrue(world.stains().isEmpty());
    }

    @Test
    void rejectsASealedCopyOfALivingRoachWithoutChangingTheWorld() {
        var resident = world.spawnRoach().orElseThrow();
        var copy = Corpse.from(resident, ToolId.CHAIN_STUN_GUN, false, 0);
        var canister = DustCanister.eject(10, 10, List.of(copy));
        assertThrows(IllegalArgumentException.class, () -> world.addCanister(canister));
        assertTrue(world.canisters().isEmpty());
        assertSame(resident, world.roaches().get(0));
    }
}
