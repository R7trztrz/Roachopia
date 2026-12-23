package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the full shot and bounce sequence with the same clock as other weapons.
 *
 * @author Simon Tian
 */
class ChainLightningTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final Equipment equipment = new Equipment(new ToolCatalog(ToolFixtures.definitions()));
    private final ToolController tools = new ToolController(equipment, world);
    private final List<CombatEvent> events = new ArrayList<>();
    private final GameplayTimeline timeline = new GameplayTimeline(world, tools, new Random(1),
            events::addAll, ToolFixtures.SIGHT);

    ChainLightningTest() {
        for (var id : List.of(ToolId.SWATTER, ToolId.ELECTRIC_SWATTER,
                ToolId.INSECTICIDE, ToolId.CHAIN_STUN_GUN)) {
            assertTrue(equipment.unlock(id));
        }
        tools.toggle(ToolCategory.COMBAT);
    }

    private Roach at(double x, double y) {
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(x, y, 0);
        return roach;
    }

    private void fire() {
        assertTrue(tools.press(400, 200));
        tools.release();
        tools.moveTo(100, 500);
        timeline.advance(0);
    }

    @Test
    void missedShotStopsAtEdgeAndCannotAcquireLater() {
        at(400, 250);
        fire();
        var beam = assertInstanceOf(CombatEvent.Beam.class, events.get(0));
        assertEquals(505, beam.x());
        assertEquals(242, beam.y());
        assertEquals(0, beam.endX(), 1e-9);
        assertEquals(40, beam.endY(), 1e-9);
        assertFalse(tools.press(400, 250));
        at(400, 200);
        timeline.advance(.8);
        assertEquals(1, events.size());
        assertTrue(world.corpses().isEmpty());
        assertTrue(tools.press(400, 200));
    }

    @Test
    void rayContinuesPastAimAndStopsAtContact() {
        var target = at(300, 160);
        fire();
        var ray = assertInstanceOf(CombatEvent.Beam.class, events.get(0));
        assertEquals(21, Math.hypot(ray.endX() - target.x(), ray.endY() - target.y()), 1e-8);
        assertEquals(target.id(), world.corpses().get(0).id());
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 30, 60, 120})
    void firstHitPlusTwentyFiveJumpsSurviveToolSwitch(int fps) {
        for (int i = 0; i < 30; i++) {
            at(400, 200);
        }
        fire();
        tools.toggle(ToolCategory.CLEANING);
        for (int i = 0; i < fps; i++) {
            timeline.advance(1.0 / fps);
        }
        assertEquals(26, world.corpses().size());
        assertEquals(4, world.roaches().size());
        assertTrue(world.stains().isEmpty());
        assertEquals(52, events.size());
        for (int i = 0; i <= 25; i++) {
            var corpse = world.corpses().get(i);
            assertEquals(ToolId.CHAIN_STUN_GUN, corpse.killingTool());
            assertEquals(CorpseAppearance.CHARRED, corpse.corpseAppearance());
            assertEquals(i * .025, corpse.deathTimeSeconds(), 1e-10);
            assertEquals(i, assertInstanceOf(CombatEvent.Beam.class, events.get(2 * i)).bounce());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60})
    void committedStrikeWinsAgainstBounceAtTheSameDeadline(int fps) {
        assertTrue(equipment.equip(ToolId.SLIPPER));
        assertTrue(tools.press(400, 300));
        tools.release();
        // The 80 ms strike and the first bounce at 55 + 25 ms compete for one target.
        timeline.advance(.055);
        at(400, 200);
        var target = at(400, 300);
        assertTrue(equipment.equip(ToolId.CHAIN_STUN_GUN));
        fire();
        for (int i = 0; i < fps; i++) {
            timeline.advance(1.0 / fps);
        }
        assertEquals(1.055, world.gameTimeSeconds(), 1e-12);
        assertEquals(2, world.corpses().size());
        var corpse = world.corpses().get(1);
        assertEquals(target.id(), corpse.id());
        assertEquals(ToolId.SLIPPER, corpse.killingTool());
        assertEquals(.08, corpse.deathTimeSeconds(), 1e-12);
        assertEquals(1, world.stains().size());
        assertEquals(4, events.size());
    }

    @Test
    void eachJumpSearchesAgainAndAnEmptySearchEndsTheChain() {
        at(400, 200);
        var removed = at(400, 230);
        var distant = at(400, 300);
        var moved = at(400, 450);
        fire();
        timeline.advance(.024);
        assertEquals(1, world.corpses().size());
        world.killRoach(removed.id(), ToolId.INSECTICIDE, false).orElseThrow();
        moved.reposition(400, 250, 0);
        timeline.advance(.001);
        assertEquals(moved.id(), world.corpses().get(2).id());
        distant.reposition(400, 500, 0);
        timeline.advance(.025);
        distant.reposition(400, 250, 0);
        timeline.advance(.1);
        assertEquals(1, world.roaches().size());
    }

    @Test
    void clearDiscardsScheduledJumps() {
        at(400, 200);
        fire();
        timeline.clearDesktop();
        at(400, 200);
        timeline.advance(.1);
        assertTrue(world.corpses().isEmpty());
        assertEquals(1, world.roaches().size());
    }

    @Test
    void rightEdgeMirrorsTheShotThroughTheAimPoint() {
        at(750, 200);
        assertTrue(tools.press(750, 200));
        timeline.advance(0);
        var ray = assertInstanceOf(CombatEvent.Beam.class, events.get(0));
        assertEquals(645, ray.x());
        assertTrue(ray.endX() > ray.x());
        assertEquals(1, world.corpses().size());
    }
}
