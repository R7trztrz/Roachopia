package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.roach.RoachState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises movement through the live world, including resize and narrow bounds.
 *
 * @author Simon Tian
 */
class WorldMovementTest {
    @Test
    void framePartitionDoesNotChangeThePathOfOneRoach() {
        var coarse = world(200, 150);
        var fine = world(200, 150);
        var a = coarse.spawnRoach().orElseThrow();
        var b = fine.spawnRoach().orElseThrow();
        for (int i = 0; i < 100; i++) {
            coarse.update(0.1);
        }
        for (int i = 0; i < 600; i++) {
            fine.update(1.0 / 60);
        }
        assertEquals(800, a.distanceTraveled(), 1e-8);
        assertEquals(a.distanceTraveled(), b.distanceTraveled(), 1e-8);
        assertEquals(a.stateTime(), b.stateTime(), 1e-8);
        assertEquals(a.x(), b.x(), 1e-8);
        assertEquals(a.y(), b.y(), 1e-8);
        assertEquals(a.heading(), b.heading(), 1e-8);
    }

    @ParameterizedTest
    @CsvSource({"64,64", "64,300", "300,64", "75,79", "1920,1080"})
    void entirePopulationEntersAndStaysWithinBounds(double width, double height) {
        var world = world(width, height);
        for (int i = 0; i < 100; i++) {
            world.spawnRoach().orElseThrow();
        }
        world.update(1.2);
        for (int frame = 0; frame < 120; frame++) {
            world.update(1.0 / 60);
            for (var roach : world.roaches()) {
                assertEquals(RoachState.WALKING, roach.state());
                assertTrue(roach.x() >= 32 && roach.x() <= width - 32);
                assertTrue(roach.y() >= 32 && roach.y() <= height - 32);
                if (width == 64 && height == 64) {
                    assertEquals(64, roach.distanceTraveled(), 1e-8);
                }
            }
        }
    }

    @Test
    void resizePreservesInstanceClocksAndEntryProgress() {
        var world = world(1200, 800);
        var roach = world.spawnRoach().orElseThrow();
        world.update(0.4);
        world.resize(300, 200);
        assertSame(roach, world.roaches().get(0));
        assertEquals(0.4, roach.stateTime());
        assertEquals(32, roach.distanceTraveled(), 1e-8);
        world.update(1);
        assertEquals(RoachState.WALKING, roach.state());
        roach.stopWalking();
        world.update(0.3);
        world.resize(64, 64);
        assertSame(roach, world.roaches().get(0));
        assertEquals(32, roach.x());
        assertEquals(32, roach.y());
        assertEquals(0.3, roach.stateTime());
        assertEquals(112, roach.distanceTraveled(), 1e-8);
    }

    @Test
    void zeroOrInvalidStepCannotAdvanceTheWorld() {
        var world = world(1200, 800);
        var roach = world.spawnRoach().orElseThrow();
        world.update(0);
        assertThrows(IllegalArgumentException.class, () -> world.update(-1));
        assertThrows(IllegalArgumentException.class, () -> world.update(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> world.update(Double.POSITIVE_INFINITY));
        assertEquals(0, roach.stateTime());
        assertEquals(0, roach.distanceTraveled());
    }

    private GameWorld world(double width, double height) {
        return new GameWorld(width, height, GameWorldConfig.DEFAULT, new Random(1234));
    }
}
