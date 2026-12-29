package com.r7trztrz.roachopia.core.interaction;

import com.r7trztrz.roachopia.core.interaction.InteractionSystem.SpawnRequest;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises batch rotation, capacity and pacing without a wall clock.
 *
 * @author Simon Tian
 */
class SpawnSchedulerTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final SpawnScheduler scheduler = new SpawnScheduler(SpawnPolicy.DEFAULT);

    @Test
    void rotatesBatchesThroughNewArrivals() {
        var a = SpawnOrigin.DEVELOPER;
        var b = SpawnOrigin.MANUAL;
        var c = SpawnOrigin.INITIAL;
        scheduler.submit(new SpawnRequest(3, a));
        scheduler.submit(new SpawnRequest(2, b));
        scheduler.advance(world, .1);
        scheduler.submit(new SpawnRequest(1, c));
        scheduler.advance(world, .5);
        assertEquals(List.of(a, b, a, c, b, a), world.roaches().stream().map(r -> r.origin()).toList());
        assertEquals(0, scheduler.batchCount());
        assertEquals(0, scheduler.pending());
    }

    @Test
    void instantDeliveryIsBoundedEvenForTheLargestGift() {
        scheduler.configure(new SpawnPolicy(100_000, 1, true, 100));
        scheduler.submit(new SpawnRequest(7, SpawnOrigin.MANUAL));
        var huge = new SpawnRequest(Long.MAX_VALUE, SpawnOrigin.DEVELOPER);
        assertEquals(Long.MAX_VALUE - 99_993, scheduler.submit(huge));
        assertEquals(Long.MAX_VALUE, scheduler.submit(huge));
        assertEquals(2, scheduler.batchCount());
        scheduler.advance(world, 0);
        assertEquals(100, world.roaches().size());
        assertEquals(100_000 - 100, scheduler.pending());
        world.removeRoach(world.roaches().get(0).id());
        scheduler.advance(world, 0);
        assertEquals(100_000 - 101, scheduler.pending());
    }

    @Test
    void trimsTailOnShrinkAndReportsPartialOverflow() {
        scheduler.submit(new SpawnRequest(998, SpawnOrigin.MANUAL));
        assertEquals(98, scheduler.submit(new SpawnRequest(100, SpawnOrigin.DEVELOPER)));
        assertEquals(997, scheduler.configure(new SpawnPolicy(3, 1, true, 100)));
        assertEquals(1, scheduler.batchCount());
        scheduler.advance(world, 0);
        assertEquals(3, world.roaches().size());
        assertTrue(world.roaches().stream().allMatch(r -> r.origin().equals(SpawnOrigin.MANUAL)));
    }

    @Test
    void framesDoNotDetermineRate() {
        for (int fps : new int[]{30, 60, 144}) {
            var target = new GameWorld(800, 600);
            scheduler.clear();
            scheduler.submit(new SpawnRequest(100, SpawnOrigin.DEVELOPER));
            for (int i = 0; i < fps; i++) {
                scheduler.advance(target, 1.0 / fps);
            }
            assertEquals(10, target.roaches().size());
        }
    }

    @Test
    void fullAndEmptyPeriodsCannotBankTime() {
        world.setMaxRoaches(1);
        scheduler.advance(world, 10);
        scheduler.submit(new SpawnRequest(10, SpawnOrigin.DEVELOPER));
        scheduler.advance(world, .09);
        assertEquals(10, scheduler.pending());
        scheduler.advance(world, .09);
        assertEquals(9, scheduler.pending());
        scheduler.advance(world, 10);
        world.clear();
        scheduler.advance(world, .09);
        assertEquals(9, scheduler.pending());
        scheduler.advance(world, .01);
        assertEquals(8, scheduler.pending());
    }

    @Test
    void clearAndSpeedChangesResetFractionalProgress() {
        var request = new SpawnRequest(10, SpawnOrigin.DEVELOPER);
        scheduler.submit(request);
        scheduler.advance(world, .09);
        scheduler.clear();
        scheduler.submit(request);
        scheduler.advance(world, .09);
        scheduler.configure(new SpawnPolicy(100, 1, false, 100));
        scheduler.advance(world, .99);
        assertEquals(10, scheduler.pending());
        scheduler.advance(world, .01);
        assertEquals(9, scheduler.pending());
        scheduler.clear();
        assertEquals(1, world.roaches().size());
    }

    @Test
    void policyEnforcesLimitsEvenWhenPacingIsDisabled() {
        assertDoesNotThrow(() -> new SpawnPolicy(1, 1, false, 1));
        assertDoesNotThrow(() -> new SpawnPolicy(100_000, 100, true, 500));
        assertThrows(IllegalArgumentException.class, () -> new SpawnPolicy(100_001, 1, false, 1));
        assertThrows(IllegalArgumentException.class, () -> new SpawnPolicy(1, 101, true, 1));
        assertThrows(IllegalArgumentException.class, () -> new SpawnPolicy(1, 1, false, 0));
        assertThrows(IllegalArgumentException.class, () -> new SpawnPolicy(1, 1, false, 501));
    }

    @Test
    void invalidInputsCannotPoisonClock() {
        assertThrows(IllegalArgumentException.class, () -> new SpawnPolicy(0, 10, false, 100));
        assertThrows(IllegalArgumentException.class, () -> new SpawnPolicy(10, 0, true, 100));
        assertThrows(IllegalArgumentException.class, () -> scheduler.advance(world, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> scheduler.advance(world, -1));
    }
}
