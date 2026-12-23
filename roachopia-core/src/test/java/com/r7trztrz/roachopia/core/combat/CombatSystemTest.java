package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.economy.Equipment;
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
 * Checks the complete path from committed input through world-owned death records.
 *
 * @author Simon Tian
 */
class CombatSystemTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final ToolController tools = new ToolController(new Equipment(catalog), world);
    private final CombatSystem combat = new CombatSystem(world, new Random(1));

    @Test
    void locksPositionButResolvesLiveCentersAtImpactAfterSwitchingTools() {
        var escaped = world.spawnRoach().orElseThrow();
        escaped.reposition(100, 100, 0);
        tools.toggle(ToolCategory.COMBAT);
        assertTrue(tools.press(100, 100));
        tools.toggle(ToolCategory.CLEANING);
        tools.moveTo(500, 500);
        world.update(.079);
        assertTrue(tools.pollReadyAction().isEmpty());
        world.update(.001);
        escaped.reposition(133, 100, 0);
        var entering = world.spawnRoach().orElseThrow();
        entering.reposition(132, 100, 0);
        var action = tools.pollReadyAction().orElseThrow();
        var events = combat.resolveStrike(action);
        assertEquals(2, events.size());
        assertEquals(new CombatEvent.Impact(action, .08), events.get(0));
        var killed = assertInstanceOf(CombatEvent.Killed.class, events.get(1));
        assertSame(world.corpses().get(0), killed.result().corpse());
        assertSame(world.stains().get(0), killed.result().stain().orElseThrow());
        assertEquals(entering.id(), killed.result().corpse().id());
        assertEquals(ToolId.SLIPPER, killed.result().corpse().killingTool());
        assertEquals(.08, killed.timeSeconds());
        assertSame(escaped, world.roaches().get(0));
        assertTrue(tools.pollReadyAction().isEmpty());
    }

    @Test
    void overlappingVictimsRollSplatterSeparatelyWithoutSkippingResidents() {
        for (int i = 0; i < 3; i++) {
            world.spawnRoach().orElseThrow().reposition(100, 100, 0);
        }
        var action = new ToolController.Action(catalog.get(ToolId.ELECTRIC_SWATTER), 100, 100, 0);
        var events = combat.resolveStrike(action);
        assertEquals(4, events.size());
        assertTrue(world.roaches().isEmpty());
        assertEquals(3, world.corpses().size());
        assertEquals(2, world.stains().size());
        assertFalse(world.corpses().get(0).splattered());
        assertThrows(UnsupportedOperationException.class, events::clear);
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 30, 60})
    void resolvesAtTheDeadlineEvenWhenTheTargetWouldLeaveByFrameEnd(int fps) {
        var target = world.spawnRoach().orElseThrow();
        target.reposition(125.5, 100, 0);
        tools.toggle(ToolCategory.COMBAT);
        assertTrue(tools.press(100, 100));
        tools.release();
        tools.toggle(ToolCategory.COLLECTION);
        tools.moveTo(300, 300);
        var timeline = new CombatTimeline(world, tools, new Random(1), events -> {});
        for (int i = 0; i < fps; i++) {
            timeline.advance(1.0 / fps);
        }
        assertEquals(1, world.gameTimeSeconds(), 1e-12);
        assertEquals(1, world.corpses().size());
        assertEquals(.08, world.corpses().get(0).deathTimeSeconds(), 1e-12);
        assertEquals(131.9, world.corpses().get(0).x(), 1e-9);
        assertEquals(1, world.stains().size());
    }

    @Test
    void advancesMultipleCommittedStrikesInChronologicalOrder() {
        var equipment = new Equipment(catalog);
        var controller = new ToolController(equipment, world);
        controller.toggle(ToolCategory.COMBAT);
        assertTrue(controller.press(10, 10));
        controller.release();
        assertTrue(equipment.unlock(ToolId.SWATTER));
        assertTrue(controller.press(20, 20));
        var times = new ArrayList<Double>();
        new CombatTimeline(world, controller, new Random(1),
                events -> times.add(events.get(0).timeSeconds())).advance(.1);
        assertEquals(List.of(.06, .08), times);
        assertEquals(.1, world.gameTimeSeconds(), 1e-12);
    }

    @Test
    void routesImmediateActionsToSeparateHandlersBeforeDelayedStrike() {
        var equipment = new Equipment(catalog);
        var controller = new ToolController(equipment, world);
        var lightning = new ArrayList<ToolController.Action>();
        var cleaning = new ArrayList<ToolController.Action>();
        var impacts = new ArrayList<CombatEvent>();
        var timeline = new CombatTimeline(world, controller, new Random(1),
                impacts::addAll, lightning::add, cleaning::add);
        controller.toggle(ToolCategory.COMBAT);
        assertTrue(controller.press(10, 20));
        controller.release();
        for (var id : List.of(ToolId.SWATTER, ToolId.ELECTRIC_SWATTER,
                ToolId.INSECTICIDE, ToolId.CHAIN_STUN_GUN)) {
            assertTrue(equipment.unlock(id));
        }
        assertTrue(controller.press(30, 40));
        controller.toggle(ToolCategory.CLEANING);
        for (var id : List.of(ToolId.SPONGE, ToolId.BRUSH, ToolId.CLEANING_SPRAY)) {
            assertTrue(equipment.unlock(id));
        }
        assertTrue(controller.press(50, 60));
        controller.putAway();

        timeline.advance(0);
        assertEquals(List.of(new ToolController.Action(catalog.get(ToolId.CHAIN_STUN_GUN),
                30, 40, 0)), lightning);
        assertEquals(List.of(new ToolController.Action(catalog.get(ToolId.CLEANING_SPRAY),
                50, 60, 0)), cleaning);
        assertTrue(impacts.isEmpty());
        timeline.advance(.1);
        assertEquals(1, impacts.size());
        assertEquals(.08, impacts.get(0).timeSeconds(), 1e-12);
        assertEquals(1, lightning.size());
        assertEquals(1, cleaning.size());
    }

    @Test
    void missStillPublishesAnImpact() {
        var action = new ToolController.Action(catalog.get(ToolId.SWATTER), 100, 100, 0);
        assertEquals(List.of(new CombatEvent.Impact(action, 0)), combat.resolveStrike(action));
    }

    @Test
    void rejectsPrematureAndUnrelatedActionsWithoutChangingTheWorld() {
        world.spawnRoach().orElseThrow().reposition(100, 100, 0);
        assertThrows(IllegalArgumentException.class, () -> combat.resolveStrike(
                new ToolController.Action(catalog.get(ToolId.SLIPPER), 100, 100, .08)));
        assertThrows(IllegalArgumentException.class, () -> combat.resolveStrike(
                new ToolController.Action(catalog.get(ToolId.CLEANING_SPRAY), 100, 100, 0)));
        assertEquals(1, world.roaches().size());
        assertTrue(world.corpses().isEmpty());
    }
}
