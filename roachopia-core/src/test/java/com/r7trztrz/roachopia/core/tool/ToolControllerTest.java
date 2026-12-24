package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;

import static com.r7trztrz.roachopia.core.tool.ToolCategory.*;
import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies pointer state, action scheduling and ownership transfers without JavaFX.
 *
 * @author Simon Tian
 */
class ToolControllerTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final Equipment equipment = new Equipment(new ToolCatalog(ToolFixtures.definitions()));
    private final ToolController tools = new ToolController(equipment, world);

    private void select(ToolId id) {
        while (!equipment.owns(id)) {
            var next = equipment.nextUnlock(id.category()).orElseThrow();
            assertTrue(equipment.unlock(next.id()));
        }
        assertTrue(equipment.equip(id));
        tools.toggle(id.category());
    }

    @Test
    void queriesNeverDropCargoAndStationaryUpdateReleasesItExactlyOnce() {
        var timeline = new GameplayTimeline(world, tools, new Random(1), ignored -> {}, ToolFixtures.SIGHT);
        var corpse = kill();
        world.update(.25);
        select(TWEEZERS);
        assertTrue(tools.press(corpse.x(), corpse.y()));
        assertEquals(List.of(corpse), tools.carriedCorpses());
        tools.moveTo(20, 30);
        assertTrue(equipment.unlock(TONGS));
        assertTrue(equipment.equip(TWEEZERS));

        for (int i = 0; i < 2; i++) {
            assertTrue(tools.activeContinuousTool().isEmpty());
            assertEquals(List.of(corpse), tools.carriedCorpses());
            assertTrue(world.corpses().isEmpty());
        }

        timeline.advance(0);
        timeline.advance(0);
        assertTrue(tools.carriedCorpses().isEmpty());
        assertEquals(1, world.corpses().size());
        var dropped = world.corpses().get(0);
        assertEquals(corpse.id(), dropped.id());
        assertEquals(20, dropped.x());
        assertEquals(30, dropped.y());
        assertTrue(tools.press(40, 50));
    }

    @Test
    void clearingDesktopResetsThePressButPreservesToolDeadlines() {
        select(SLIPPER);
        assertTrue(tools.press(10, 20));
        double remaining = tools.remainingCooldown(SLIPPER);
        tools.clearDesktop();
        assertEquals(remaining, tools.remainingCooldown(SLIPPER));
        select(SLIPPER);
        assertFalse(tools.press(10, 20));
        world.update(remaining);
        assertTrue(tools.press(10, 20));
    }

    private Corpse kill() {
        return killAt(200, 200);
    }

    private Corpse killAt(double x, double y) {
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(x, y, 0);
        return world.killRoach(roach.id(), SLIPPER, true).orElseThrow().corpse();
    }

    @ParameterizedTest
    @EnumSource(ToolCategory.class)
    void startsUnselectedAndTogglesTheEquippedTool(ToolCategory category) {
        assertTrue(tools.selectedTool().isEmpty());
        assertFalse(tools.press(1, 2));
        tools.toggle(category);
        assertSame(equipment.equipped(category), tools.selectedTool().orElseThrow());
        tools.toggle(category);
        assertTrue(tools.selectedTool().isEmpty());
    }

    @Test
    void strikeSurvivesSwitchAndPutAwayWithOriginalTargetAndDeadline() {
        select(SLIPPER);
        assertTrue(tools.press(100, 200));
        tools.moveTo(300, 400);
        tools.toggle(CLEANING);
        tools.putAway();
        world.update(.079);
        assertTrue(tools.pollReadyAction().isEmpty());
        world.update(.001);
        var action = tools.pollReadyAction().orElseThrow();
        assertEquals(SLIPPER, action.tool().id());
        assertEquals(100, action.x());
        assertEquals(200, action.y());
        assertEquals(.08, action.dueSeconds());
        assertTrue(tools.pollReadyAction().isEmpty());
    }

    @Test
    void differentWeaponsRetainIndependentCooldownsAndResolveByDeadline() {
        select(SLIPPER);
        assertTrue(tools.press(10, 20));
        tools.putAway();
        select(SWATTER);
        assertTrue(tools.press(30, 40));
        tools.putAway();
        select(SLIPPER);
        assertFalse(tools.press(1, 2));
        world.update(.28);
        assertEquals(SWATTER, tools.pollReadyAction().orElseThrow().tool().id());
        assertEquals(SLIPPER, tools.pollReadyAction().orElseThrow().tool().id());
        assertEquals(0, tools.remainingCooldown(SWATTER));
        assertEquals(.07, tools.remainingCooldown(SLIPPER), 1e-12);
        world.update(.07);
        assertTrue(tools.press(1, 2));
    }

    @Test
    void firingStartsCooldownEvenWhenTheWorldIsEmpty() {
        select(CHAIN_STUN_GUN);
        assertTrue(tools.press(1, 2));
        tools.putAway();
        assertEquals(CHAIN_STUN_GUN, tools.pollReadyAction().orElseThrow().tool().id());
        assertEquals(.8, tools.remainingCooldown(CHAIN_STUN_GUN));
        tools.toggle(COMBAT);
        assertFalse(tools.press(1, 2));
        world.update(.8);
        assertTrue(tools.press(1, 2));
    }

    @Test
    void sameTimeActionsKeepSubmissionOrderAheadOfAnEarlierSubmittedDelayedStrike() {
        select(SLIPPER);
        assertTrue(tools.press(20, 20));
        tools.putAway();
        select(CLEANING_SPRAY);
        for (int x = 1; x <= 5; x++) {
            assertTrue(tools.press(x, 10));
            tools.release();
        }
        tools.putAway();
        for (int x = 1; x <= 5; x++) {
            assertEquals(0, tools.secondsUntilNextAction());
            assertEquals(x, tools.pollReadyAction().orElseThrow().x());
        }
        assertTrue(tools.pollReadyAction().isEmpty());
        assertEquals(.08, tools.secondsUntilNextAction());
        world.update(.08);
        assertEquals(SLIPPER, tools.pollReadyAction().orElseThrow().tool().id());
        assertEquals(Double.POSITIVE_INFINITY, tools.secondsUntilNextAction());
    }

    @Test
    void actionDeadlineToleranceDoesNotChangeTheOrderOfDistinctDeadlines() {
        var queue = new ToolActionQueue();
        var tool = equipment.equipped(COMBAT);
        var later = new ToolAction(tool, 10, 10, Math.nextUp(.08));
        var earlier = new ToolAction(tool, 20, 20, .08);
        queue.add(later);
        queue.add(earlier);
        assertEquals(0, queue.secondsUntilNext(.08));
        assertSame(earlier, queue.pollReady(.08).orElseThrow());
        assertSame(later, queue.pollReady(.08).orElseThrow());
        assertTrue(queue.pollReady(.08).isEmpty());
    }

    @Test
    void cleaningSprayRequiresAnotherPressForEachApplication() {
        select(CLEANING_SPRAY);
        assertTrue(tools.press(10, 10));
        assertFalse(tools.press(10, 10));
        assertTrue(tools.activeContinuousTool().isEmpty());
        assertTrue(tools.pollReadyAction().isPresent());
        assertTrue(tools.pollReadyAction().isEmpty());
        tools.release();
        assertTrue(tools.press(10, 10));
    }

    @ParameterizedTest
    @EnumSource(value = ToolId.class, names = {"INSECTICIDE", "TISSUE", "SPONGE", "BRUSH",
            "ELECTRIC_SCRUBBER", "TWEEZERS", "TONGS", "SCOOP", "HAND_VACUUM", "POWER_VACUUM"})
    void continuousActionsStopOnReleaseOrSwitch(ToolId id) {
        select(id);
        assertTrue(tools.press(3, 4));
        tools.moveTo(5, 6);
        assertEquals(5, tools.x());
        assertEquals(6, tools.y());
        assertEquals(id, tools.activeContinuousTool().orElseThrow().id());
        tools.release();
        assertTrue(tools.activeContinuousTool().isEmpty());
        assertTrue(tools.press(1, 2));
        tools.toggle(id.category() == COMBAT ? CLEANING : COMBAT);
        assertTrue(tools.activeContinuousTool().isEmpty());
        assertTrue(tools.pollReadyAction().isEmpty());
    }

    @Test
    void equipmentReplacementDoesNotTransferAnActivePress() {
        select(TISSUE);
        tools.press(3, 4);
        equipment.unlock(SPONGE);
        assertTrue(tools.activeContinuousTool().isEmpty());
        assertEquals(SPONGE, tools.selectedTool().orElseThrow().id());
        assertTrue(tools.press(5, 6));
    }

    @Test
    void switchingDropsOnlyCollectedBodiesAtTheLatestPointerPosition() {
        var third = kill();
        var second = kill();
        var first = kill();
        select(TONGS);
        assertTrue(tools.press(200, 200));
        assertTrue(tools.carriedCorpses().isEmpty());
        world.update(.25);
        assertTrue(tools.carriedCorpses().isEmpty());
        tools.release();
        assertTrue(tools.press(200, 200));
        assertFalse(tools.collect(third.id()));
        assertEquals(List.of(first, second), tools.carriedCorpses());
        tools.moveTo(120, 240);
        tools.toggle(COMBAT);
        assertTrue(tools.carriedCorpses().isEmpty());
        assertEquals(3, world.corpses().size());
        assertSame(third, world.corpses().get(0));
        var dropped = world.collectCorpse(first.id()).orElseThrow();
        assertEquals(120, dropped.x());
        assertEquals(240, dropped.y());
        assertEquals(first.deathTimeSeconds(), dropped.deathTimeSeconds());
        assertEquals(first.saleValue(), dropped.saleValue());
        assertThrows(IllegalArgumentException.class, () -> world.dropCorpse(second, 0, 0));
    }

    @Test
    void tongsNeverRefillDuringADragEvenWithOneFreeSlot() {
        var first = killAt(240, 200);
        var second = killAt(400, 200);
        world.update(.25);
        select(TONGS);
        assertTrue(tools.press(200, 200));
        tools.moveTo(400, 200);
        assertFalse(tools.press(400, 200));
        assertFalse(tools.collect(second.id()));
        assertEquals(List.of(first), tools.carriedCorpses());
        assertEquals(List.of(second), world.corpses());
        tools.release();
        assertTrue(tools.press(400, 200));
        assertEquals(List.of(first.id(), second.id()), tools.carriedCorpses().stream().map(Corpse::id).toList());
        assertEquals(400, tools.carriedCorpses().get(0).x());
        tools.moveTo(500, 300);
        tools.release();
        tools.release();
        assertEquals(2, world.corpses().size());
        assertTrue(world.corpses().stream().allMatch(body -> body.x() == 500 && body.y() == 300));
        assertEquals(2, world.stains().size());
    }

    @Test
    void handheldStopsAtCapacityAndDesktopClearPreservesBothVacuumLoads() {
        for (int i = 0; i < 11; i++) {
            kill();
        }
        world.update(.25);
        select(HAND_VACUUM);
        tools.press(4, 5);
        for (var corpse : List.copyOf(world.corpses())) {
            tools.collect(corpse.id());
        }
        assertEquals(1, world.corpses().size());
        assertFalse(tools.ejectCanister());
        tools.putAway();
        select(POWER_VACUUM);
        tools.press(8, 9);
        assertTrue(tools.collect(world.corpses().get(0).id()));
        tools.clearDesktop();
        assertEquals(10, tools.vacuumLoad(HAND_VACUUM).size());
        assertEquals(1, tools.vacuumLoad(POWER_VACUUM).size());
        tools.toggle(COLLECTION);
        assertTrue(tools.ejectCanister());
        assertFalse(tools.ejectCanister());
        assertEquals(1, world.canisters().get(0).count());
    }

    @Test
    void powerVacuumEjectsOnFullAndKeepsCollecting() {
        for (int i = 0; i < 21; i++) {
            kill();
        }
        world.update(.25);
        select(POWER_VACUUM);
        tools.press(20, 30);
        for (var corpse : List.copyOf(world.corpses())) {
            assertTrue(tools.collect(corpse.id()));
        }
        assertEquals(1, world.canisters().size());
        assertEquals(100L, world.canisters().get(0).totalSaleValue());
        assertEquals(1, tools.vacuumLoad(POWER_VACUUM).size());
    }

    @Test
    void clearCancelsPendingImpactsAndDiscardsTemporaryCargo() {
        var corpse = kill();
        world.update(.25);
        select(SLIPPER);
        tools.press(10, 20);
        tools.toggle(COLLECTION);
        assertTrue(tools.press(corpse.x(), corpse.y()));
        assertEquals(List.of(corpse), tools.carriedCorpses());
        tools.clearDesktop();
        world.update(1);
        assertTrue(tools.pollReadyAction().isEmpty());
        assertTrue(tools.selectedTool().isEmpty());
        assertTrue(tools.carriedCorpses().isEmpty());
        assertTrue(world.corpses().isEmpty());
    }

    @Test
    void tweezersDoNotRetryWhenDeathFinishesDuringTheDrag() {
        var target = kill();
        select(TWEEZERS);
        assertTrue(tools.press(target.x(), target.y()));
        world.update(.25);
        assertFalse(tools.press(target.x(), target.y()));
        assertFalse(tools.collect(target.id()));
        assertTrue(tools.carriedCorpses().isEmpty());
        tools.release();
        assertTrue(tools.press(target.x(), target.y()));
        assertEquals(List.of(target), tools.carriedCorpses());
        tools.moveTo(300, 200);
        tools.release();
        assertEquals(1, world.corpses().size());
        assertEquals(target.id(), world.corpses().get(0).id());
        assertEquals(300, world.corpses().get(0).x());
        assertEquals(1, world.stains().size());
    }

    @Test
    void rejectsInvalidInputWithoutMovingThePointer() {
        tools.moveTo(12, 34);
        assertThrows(IllegalArgumentException.class, () -> tools.press(1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> tools.moveTo(Double.POSITIVE_INFINITY, 1));
        assertEquals(12, tools.x());
        assertEquals(34, tools.y());
    }
}
