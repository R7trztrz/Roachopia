package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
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
 * Checks continuous contact, relative motion and recovery using the simulation clock.
 *
 * @author Simon Tian
 */
class InsecticideSystemTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final Equipment equipment = new Equipment(new ToolCatalog(ToolFixtures.definitions()));
    private final ToolController tools = new ToolController(equipment, world);
    private final List<CombatEvent> events = new ArrayList<>();
    private final GameplayTimeline timeline = new GameplayTimeline(world, tools, new Random(1), events::addAll, ToolFixtures.SIGHT);

    InsecticideSystemTest() {
        equipment.unlock(ToolId.SWATTER);
        equipment.unlock(ToolId.ELECTRIC_SWATTER);
        equipment.unlock(ToolId.INSECTICIDE);
        tools.toggle(ToolCategory.COMBAT);
    }

    private void spawn(double... positions) {
        for (double x : positions) {
            world.spawnRoach().orElseThrow().reposition(x, 200, 0);
        }
        world.update(.01);
        for (int i = 0; i < positions.length; i++) {
            var roach = world.roaches().get(i);
            roach.stopWalking();
            roach.reposition(positions[i], 200, 0);
        }
    }

    private int frame(double seconds, double aim) {
        double previousX = tools.x();
        double previousY = tools.y();
        tools.moveTo(aim, 200);
        events.clear();
        timeline.advance(seconds, previousX, previousY);
        return (int) events.stream().filter(CombatEvent.Killed.class::isInstance).count();
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 30, 60, 120})
    void poisonAtFiftyMillisecondsBeatsSwatterAtSixty(int fps) {
        spawn(400);
        assertTrue(tools.press(400, 200));
        for (int i = 0; i < fps / 5; i++) {
            frame(1.0 / fps, 400);
        }
        double start = world.gameTimeSeconds();
        queueStrikeAndResumeSpray(ToolId.SWATTER);
        for (int i = 0; i < fps / 10; i++) {
            frame(1.0 / fps, 400);
        }
        assertEquals(1, world.corpses().size());
        var corpse = world.corpses().get(0);
        assertEquals(ToolId.INSECTICIDE, corpse.killingTool());
        assertEquals(start + .05, corpse.deathTimeSeconds(), 1e-10);
        assertTrue(world.stains().isEmpty());
        assertEquals(start + .1, world.gameTimeSeconds(), 1e-10);
    }

    private void queueStrikeAndResumeSpray(ToolId id) {
        tools.release();
        assertTrue(equipment.equip(id));
        assertTrue(tools.press(400, 200));
        tools.release();
        assertTrue(equipment.equip(ToolId.INSECTICIDE));
        assertTrue(tools.press(400, 200));
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 120})
    void killsCoveredCentersTogetherWithoutSplatter(int fps) {
        spawn(320, 400, 480, 481);
        assertTrue(tools.press(400, 200));
        int frames = (int) Math.ceil(.25 * fps);
        for (int i = 1; i < frames; i++) {
            assertEquals(0, frame(1.0 / fps, 400));
        }
        assertEquals(3, frame(1.0 / fps, 400));
        assertEquals(1, world.roaches().size());
        assertEquals(481, world.roaches().get(0).x());
        assertTrue(world.stains().isEmpty());
        for (var corpse : world.corpses()) {
            assertEquals(ToolId.INSECTICIDE, corpse.killingTool());
            assertEquals(CorpseAppearance.NORMAL, corpse.corpseAppearance());
        }
    }

    @Test
    void sweepCountsOnlyTheFractionInsideAndDoesNotBridgeSeparatePresses() {
        spawn(400);
        tools.press(240, 200);
        // Both endpoints miss. The central 160 units of a 320-unit sweep contribute 50 ms.
        assertEquals(0, frame(.1, 560));
        tools.release();
        tools.press(240, 200);
        assertEquals(0, frame(.05, 240));
        tools.release();
        tools.press(400, 200);
        assertEquals(0, frame(.199, 400));
        assertEquals(1, frame(.001, 400));
    }

    @Test
    void movingRoachOnlyReceivesContactAfterEnteringDisk() {
        spawn(316);
        world.roaches().get(0).startWalking();
        tools.press(400, 200);
        // At 80 units per second the center reaches the boundary after 50 ms.
        assertEquals(0, frame(.1, 400));
        assertEquals(0, frame(.199, 400));
        assertEquals(1, frame(.001, 400));
    }

    @Test
    void switchingStopsSprayAndRecoveryStartsAfterRetention() {
        spawn(400);
        tools.press(400, 200);
        assertEquals(0, frame(.2, 400));
        tools.toggle(ToolCategory.CLEANING);
        assertEquals(0, frame(.35, 400));
        tools.toggle(ToolCategory.COMBAT);
        tools.press(400, 200);
        assertEquals(0, frame(.149, 400));
        assertEquals(1, frame(.001, 400));
    }

    @Test
    void fullyRecoveredTargetNeedsAnotherFullDose() {
        spawn(400);
        tools.press(400, 200);
        frame(.24, 400);
        tools.release();
        frame(1, 400);
        tools.press(400, 200);
        assertEquals(0, frame(.249, 400));
        assertEquals(1, frame(.001, 400));
    }

    @Test
    void unrelatedImpactDoesNotReplayOrSkipPartOfTheSweep() {
        spawn(400);
        assertTrue(equipment.equip(ToolId.SWATTER));
        assertTrue(tools.press(100, 200));
        tools.release();
        assertTrue(equipment.equip(ToolId.INSECTICIDE));
        assertTrue(tools.press(240, 200));
        // Contact spans 25 to 75 ms. The miss splits that interval at 60 ms.
        assertEquals(0, frame(.1, 560));
        assertEquals(1, events.size());
        assertInstanceOf(CombatEvent.Impact.class, events.get(0));
        tools.release();
        assertTrue(tools.press(400, 200));
        assertEquals(0, frame(.199, 400));
        assertEquals(1, frame(.001, 400));
    }

    @Test
    void clearingCancelsBothPendingAndContinuousActionsWithoutResettingTime() {
        spawn(400);
        tools.press(400, 200);
        frame(.2, 400);
        queueStrikeAndResumeSpray(ToolId.SWATTER);
        double now = world.gameTimeSeconds();
        timeline.clearDesktop();
        assertEquals(now, world.gameTimeSeconds());
        assertTrue(world.roaches().isEmpty());
        spawn(400);
        assertEquals(0, frame(.3, 400));
        assertTrue(events.isEmpty());
        assertTrue(tools.activeContinuousTool().isEmpty());
    }

    @Test
    void cancelledSamplePreventsDamage() {
        spawn(400);
        tools.press(400, 200);
        tools.release();
        assertEquals(0, frame(.3, 400));
        assertEquals(1, world.roaches().size());
    }

    @Test
    void earlierStrikeWinsAndCannotLeaveADuplicateCorpse() {
        spawn(400);
        tools.press(400, 200);
        frame(.18, 400);
        queueStrikeAndResumeSpray(ToolId.SWATTER);
        assertEquals(1, frame(.1, 400));
        assertEquals(ToolId.SWATTER, world.corpses().get(0).killingTool());
        assertEquals(1, world.stains().size());
        assertEquals(1, world.corpses().size());
    }

    @Test
    void exactTieResolvesContactBeforeImpactAndStillPublishesTheMiss() {
        spawn(400);
        tools.press(400, 200);
        frame(.19, 400);
        queueStrikeAndResumeSpray(ToolId.SWATTER);
        assertEquals(1, frame(.1, 400));
        assertEquals(ToolId.INSECTICIDE, world.corpses().get(0).killingTool());
        assertEquals(2, events.size());
        assertInstanceOf(CombatEvent.Killed.class, events.get(0));
        assertInstanceOf(CombatEvent.Impact.class, events.get(1));
    }
}
