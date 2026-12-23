package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies closed boundaries and the difference between body and center hits.
 *
 * @author Simon Tian
 */
class HitDetectionTest {
    private final GameWorld world = new GameWorld(800, 600);

    private Roach at(double x, double y) {
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(x, y, 0);
        return roach;
    }

    @Test
    void bodyScalesIndependentlyOfAreaHits() {
        assertEquals(21, HitDetection.bodyRadius(at(100, 100)));
        var large = new Roach(UUID.randomUUID(), new RoachAttributes(80, 200, 360, 1.5),
                RoachAppearance.DEFAULT, 10, 10, 0, RoachState.IDLE);
        assertEquals(31.5, HitDetection.bodyRadius(large));
        assertTrue(HitDetection.inRange(world, 67, 100, 32).isEmpty());
    }

    @Test
    void firstContactCanPrecedeTheNearestCenter() {
        at(10, 100);
        at(150, 121);
        var direct = at(160, 100);
        assertSame(direct, HitDetection.firstOnRay(world, 50, 100, 60, 100).orElseThrow());
    }

    @Test
    void tangentAndOriginInsideAreHits() {
        var tangent = at(121, 200);
        assertSame(tangent, HitDetection.firstOnRay(world, 100, 400, 100, 350).orElseThrow());
        var inside = at(100, 410);
        assertSame(inside, HitDetection.firstOnRay(world, 100, 400, 100, 350).orElseThrow());
    }

    @Test
    void clipsAtTheScreenEdgeAndRejectsTargetsBehindTheMuzzle() {
        at(10, 100);
        at(822, 100);
        at(300, 122);
        assertTrue(HitDetection.firstOnRay(world, 50, 100, 80, 100).isEmpty());
        var edge = at(821, 100);
        assertSame(edge, HitDetection.firstOnRay(world, 50, 100, 80, 100).orElseThrow());
    }

    @Test
    void nearestFiltersBeforeRankingAndRechecksCurrentPositions() {
        var excluded = at(100, 100);
        var first = at(280, 100);
        var second = at(100, 280);
        assertSame(first, HitDetection.nearest(world, 100, 100, 180, r -> r != excluded).orElseThrow());
        second.reposition(110, 100, 0);
        assertSame(second, HitDetection.nearest(world, 100, 100, 180, r -> r != excluded).orElseThrow());
        world.removeRoach(second.id());
        assertTrue(HitDetection.nearest(world, 100, 100, 179, r -> r != excluded).isEmpty());
    }

    @Test
    void rejectsUndefinedGeometry() {
        assertThrows(IllegalArgumentException.class, () -> HitDetection.firstOnRay(world, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> HitDetection.inRange(world, 1, 1, -1));
        assertThrows(IllegalArgumentException.class, () -> HitDetection.inRange(world, Double.NaN, 1, 1));
    }
}
