package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests spawn geometry and population management with deterministic placement.
 *
 * @author Simon Tian
 */
class GameWorldTest {
    @Test
    void defaultLimitCanBeLoweredWithoutEviction() {
        var world = new GameWorld(1920, 1080);
        int limit = world.config().maxRoaches();
        assertEquals(100, limit);
        var view = world.roaches();
        assertTrue(view.isEmpty());
        for (int i = 0; i < limit; i++) {
            assertTrue(world.spawnRoach().isPresent());
        }
        assertEquals(limit, view.size());
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertTrue(world.spawnRoach().isEmpty());
        world.setMaxRoaches(limit - 1);
        assertEquals(limit, view.size());
        UUID first = view.get(0).id();
        assertTrue(world.removeRoach(first));
        assertFalse(world.removeRoach(first));
        assertFalse(world.canSpawn());
        world.removeRoach(view.get(0).id());
        assertTrue(world.canSpawn());
        assertTrue(world.spawnRoach().isPresent());
        assertEquals(limit - 1, view.size());
    }

    @Test
    void rejectedSpawnDoesNotAdvancePlacementSequence() {
        var blocked = new GameWorld(800, 600, new GameWorldConfig(0, 64), new Random(42));
        var control = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(42));
        assertTrue(blocked.spawnRoach().isEmpty());
        blocked.setMaxRoaches(1);
        var actual = blocked.spawnRoach().orElseThrow();
        var expected = control.spawnRoach().orElseThrow();
        assertEquals(expected.x(), actual.x());
        assertEquals(expected.y(), actual.y());
        assertEquals(expected.heading(), actual.heading());
    }

    @Test
    void samplesAllFourEdgesInProportionToLength() {
        var world = new GameWorld(1920, 1080, new GameWorldConfig(10000, 64), new Random(42));
        int[] counts = new int[4];
        for (int i = 0; i < 10000; i++) {
            var roach = world.spawnRoach().orElseThrow();
            counts[checkEntry(world, roach)]++;
        }
        // Each long edge represents 32% of the perimeter and each short edge 18%.
        assertEquals(3200, counts[0], 180);
        assertEquals(3200, counts[1], 180);
        assertEquals(1800, counts[2], 180);
        assertEquals(1800, counts[3], 180);
    }

    @Test
    void resizePreservesIdentityAndEntrySideEvenInNarrowWorlds() {
        var world = new GameWorld(1000, 700, new GameWorldConfig(100, 48), new Random(9));
        int[] edges = new int[100];
        for (int i = 0; i < edges.length; i++) {
            edges[i] = checkEntry(world, world.spawnRoach().orElseThrow());
        }
        var ids = world.roaches().stream().map(Roach::id).toList();
        for (double size : new double[]{55, 48, 2048}) {
            world.resize(size, size);
            assertEquals(ids, world.roaches().stream().map(Roach::id).toList());
            for (int i = 0; i < edges.length; i++) {
                assertEquals(edges[i], checkEntry(world, world.roaches().get(i)));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, 63, Double.NaN, Double.POSITIVE_INFINITY})
    void invalidResizeLeavesTheWorldUntouched(double invalid) {
        var world = new GameWorld(800, 600);
        var first = world.spawnRoach().orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> world.resize(invalid, 200));
        assertThrows(IllegalArgumentException.class, () -> world.resize(200, invalid));
        assertEquals(800, world.width());
        assertEquals(600, world.height());
        assertSame(first, world.roaches().get(0));
    }

    @Test
    void rejectsInvalidConfiguration() {
        var world = new GameWorld(800, 600);
        assertThrows(IllegalArgumentException.class, () -> world.setMaxRoaches(-1));
        assertEquals(GameWorldConfig.DEFAULT, world.config());
        assertThrows(IllegalArgumentException.class, () -> new GameWorldConfig(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new GameWorldConfig(10, Double.NaN));
    }

    // Project the ray until the whole circle is inside, independently of the spawn algorithm.
    private int checkEntry(GameWorld world, Roach roach) {
        assertEquals(RoachState.ENTERING, roach.state());
        double radius = world.config().baseSize() / 2;
        double angle = Math.toRadians(roach.heading());
        double dx = Math.cos(angle);
        double dy = Math.sin(angle);
        int edge;
        double inward;
        if (roach.y() == -radius) {
            edge = 0;
            inward = dy;
        } else if (roach.y() == world.height() + radius) {
            edge = 1;
            inward = -dy;
        } else if (roach.x() == -radius) {
            edge = 2;
            inward = dx;
        } else {
            assertEquals(world.width() + radius, roach.x());
            edge = 3;
            inward = -dx;
        }
        double epsilon = 1e-8;
        assertTrue(inward >= Math.cos(Math.PI / 4) - epsilon);
        double distance = 2 * radius / inward;
        double x = roach.x() + dx * distance;
        double y = roach.y() + dy * distance;
        assertTrue(x >= radius - epsilon && x <= world.width() - radius + epsilon);
        assertTrue(y >= radius - epsilon && y <= world.height() - radius + epsilon);
        return edge;
    }
}
