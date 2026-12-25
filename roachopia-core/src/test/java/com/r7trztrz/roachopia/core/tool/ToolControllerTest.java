package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.Wallet;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 60, 120})
    void fiveToolsSettleOneSharedBatchExactlyOnceAcrossResets(int fps) {
        var wallet = new Wallet();
        var controller = new ToolController(equipment, world, wallet);
        var timeline = new GameplayTimeline(world, controller, new Random(1), ignored -> {}, ToolFixtures.SIGHT);
        for (int i = 0; i < 39; i++) {
            kill();
        }
        timeline.advance(.25);
        controller.toggle(COLLECTION);
        for (var id : List.of(TWEEZERS, TONGS, SCOOP, HAND_VACUUM, POWER_VACUUM)) {
            if (id != TWEEZERS) {
                assertTrue(equipment.unlock(id));
            }
            assertTrue(controller.press(200, 200));
            for (int frame = 0; frame < 2 * fps; frame++) {
                timeline.advance(1.0 / fps);
            }
            if (id == HAND_VACUUM || id == POWER_VACUUM) {
                controller.release();
            } else {
                assertTrue(controller.sellCarried());
                assertFalse(controller.sellCarried());
            }
        }
        assertEquals(40, wallet.balance());
        assertTrue(world.corpses().isEmpty());
        assertEquals(10, controller.vacuumLoad(HAND_VACUUM).size());
        assertEquals(1, controller.vacuumLoad(POWER_VACUUM).size());
        assertEquals(1, world.canisters().size());
        assertTrue(controller.beginCanisterDrag(200, 200, 23, 29, .36));
        assertFalse(controller.sellVacuum());
        controller.putAway();
        assertFalse(controller.sellCanister());
        assertTrue(controller.beginCanisterDrag(200, 200, 23, 29, .36));
        assertTrue(controller.sellCanister());
        assertFalse(controller.sellCanister());
        assertEquals(140, wallet.balance());
        timeline.clearDesktop();
        controller.toggle(COLLECTION);
        assertTrue(controller.sellVacuum());
        assertFalse(controller.sellVacuum());
        assertTrue(equipment.equip(HAND_VACUUM));
        assertTrue(controller.sellVacuum());
        assertFalse(controller.sellVacuum());
        assertEquals(39 * 5, wallet.balance());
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

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 60})
    void scoopCollectsTheFirstFiveContactsRegardlessOfSampleCount(int samples) {
        var last = killAt(690, 200);
        var fourth = killAt(480, 200);
        var fifth = killAt(590, 200);
        var third = killAt(350, 200);
        var second = killAt(350, 200);
        var first = killAt(100, 200);
        world.update(.25);
        select(SCOOP);
        assertTrue(tools.press(100, 200));
        assertEquals(List.of(first), tools.carriedCorpses());
        for (int i = 1; i <= samples; i++) {
            tools.moveTo(100 + 640.0 * i / samples, 200);
        }
        assertEquals(List.of(first, second, third, fourth, fifth), tools.carriedCorpses());
        assertEquals(List.of(last), world.corpses());
        tools.moveTo(100, 200);
        tools.release();
        assertEquals(6, world.corpses().size());
        assertEquals(6, world.stains().size());
        assertEquals(6, world.corpses().stream().map(Corpse::id).distinct().count());
    }

    @Test
    void scoopIgnoresControlsAndUnsettledBodiesAndKeepsCargoUntilCancelled() {
        var first = killAt(200, 150);
        var underControl = killAt(450, 150);
        world.update(.25);
        var fresh = killAt(250, 150);
        var live = world.spawnRoach().orElseThrow();
        live.reposition(210, 150, 0);
        var before = live.state();
        select(SCOOP);
        assertTrue(tools.press(50, 150));
        tools.moveTo(300, 150);
        tools.moveTo(600, 150, false);
        assertEquals(List.of(first), tools.carriedCorpses());
        assertEquals(List.of(underControl, fresh), world.corpses());
        assertEquals(before, live.state());
        tools.putAway();
        assertTrue(tools.carriedCorpses().isEmpty());
        assertEquals(600, world.corpses().get(2).x());
    }

    @Test
    void handheldStopsAtCapacityAndDesktopClearPreservesBothVacuumLoads() {
        for (int i = 0; i < 11; i++) {
            kill();
        }
        world.update(.25);
        select(HAND_VACUUM);
        tools.press(200, 200);
        new GameplayTimeline(world, tools, new Random(1), ignored -> {}, ToolFixtures.SIGHT).advance(1.5);
        assertEquals(1, world.corpses().size());
        assertFalse(tools.ejectCanister());
        tools.putAway();
        select(POWER_VACUUM);
        assertTrue(tools.press(200, 200));
        assertTrue(world.corpses().isEmpty());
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
        assertTrue(tools.press(200, 200));
        new GameplayTimeline(world, tools, new Random(1), ignored -> {}, ToolFixtures.SIGHT).advance(1.41);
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
