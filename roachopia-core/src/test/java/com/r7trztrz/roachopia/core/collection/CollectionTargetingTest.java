package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.r7trztrz.roachopia.core.collection.CollectionTargeting.*;
import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises pickup geometry and ordering without mutating targets during preview.
 *
 * @author Simon Tian
 */
class CollectionTargetingTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final ToolSpec.GrabSpec tweezers = (ToolSpec.GrabSpec) catalog.get(TWEEZERS).spec();
    private final ToolSpec.GrabSpec tongs = (ToolSpec.GrabSpec) catalog.get(TONGS).spec();
    private final ToolSpec.ScoopSpec scoop = (ToolSpec.ScoopSpec) catalog.get(SCOOP).spec();

    private Roach spawn(double x, double y) {
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(x, y, 0);
        return roach;
    }

    private Corpse body(double x, double y) {
        return world.killRoach(spawn(x, y).id(), SLIPPER, true).orElseThrow().corpse();
    }

    @Test
    void grabsByLayerAndSkipsUnsettledBodiesBeforeConsideringLiveTargets() {
        body(200, 200);
        var second = body(210, 200);
        var top = body(232, 200);
        world.update(.25);
        body(200, 200);
        spawn(200, 200);
        assertEquals(List.of(top), grab(world, tweezers, 200, 200).bodies());
        var pair = grab(world, tongs, 200, 200);
        assertEquals(List.of(top, second), pair.bodies());
        assertTrue(pair.startleTarget().isEmpty());
        assertThrows(UnsupportedOperationException.class, pair.bodies()::clear);
        assertEquals(4, world.corpses().size());
    }

    @Test
    void emptyGrabOnlySuggestsTheNearestLiveTarget() {
        body(233, 200);
        world.update(.25);
        spawn(225, 200);
        var nearest = spawn(205, 200);
        var before = nearest.state();
        assertSame(nearest, grab(world, tweezers, 200, 200).startleTarget().orElseThrow());
        assertEquals(before, nearest.state());
        assertTrue(grab(world, tongs, 200, 200).startleTarget().isEmpty());
        assertTrue(grab(world, tongs, 100, 200).startleTarget().isEmpty());
    }

    @Test
    void scoopUsesFirstContactEvenWhenTheClosestPointOccursLater() {
        var tangent = body(250, 256);
        var middle = body(270, 200);
        var top = body(270, 200);
        body(250, 257);
        body(557, 200);
        world.update(.25);
        assertEquals(List.of(top, middle, tangent), scoop(world, scoop, 0, 100, 200, 500, 200));
        assertEquals(List.of(top), scoop(world, scoop, 4, 100, 200, 500, 200));
        assertEquals(List.of(top, middle), scoop(world, scoop, 0, 270, 200, 270, 200));
        assertTrue(scoop(world, scoop, 5, 100, 200, 500, 200).isEmpty());
        assertEquals(5, world.corpses().size());
    }

    @Test
    void vacuumUsesNearestThenTopmostAndRespectsTheReachOfEachTool() {
        var hand = (ToolSpec.VacuumSpec) catalog.get(HAND_VACUUM).spec();
        var power = (ToolSpec.VacuumSpec) catalog.get(POWER_VACUUM).spec();
        body(120, 200);
        var top = body(280, 200);
        var far = body(312, 200);
        world.update(.25);
        spawn(200, 200);
        body(200, 200);
        assertSame(top, vacuum(world, hand, 200, 200).orElseThrow());
        assertSame(top, vacuum(world, power, 200, 200).orElseThrow());
        assertTrue(vacuum(world, hand, 424, 200).isEmpty());
        assertSame(far, vacuum(world, power, 424, 200).orElseThrow());
        assertTrue(vacuum(world, power, 425, 200).isEmpty());
    }
}
