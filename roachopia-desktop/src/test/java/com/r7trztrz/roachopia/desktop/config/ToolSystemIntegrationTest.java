package com.r7trztrz.roachopia.desktop.config;

import com.r7trztrz.roachopia.core.combat.CombatSystem;
import com.r7trztrz.roachopia.core.combat.LaserSight;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.roach.RoachState;
import com.r7trztrz.roachopia.core.tool.ToolAction;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.Random;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the packaged tool catalog through the same player state used by the overlay.
 *
 * @author Simon Tian
 */
class ToolSystemIntegrationTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final Equipment equipment = new Equipment(ToolCatalogLoader.load());
    private final ToolController tools = new ToolController(equipment, world);

    ToolSystemIntegrationTest() throws IOException {
    }

    @ParameterizedTest
    @EnumSource(ToolId.class)
    void routesEachEquippedUpgradeThroughItsInputMode(ToolId id) {
        var slot = id.category();
        tools.toggle(slot);
        while (!equipment.owns(id)) {
            assertTrue(equipment.unlock(equipment.nextUnlock(slot).orElseThrow().id()));
        }
        var selected = tools.selectedTool().orElseThrow();
        assertEquals(id, selected.id());
        assertTrue(tools.press(10, 20));
        switch (id) {
            case SLIPPER, SWATTER, ELECTRIC_SWATTER -> {
                assertTrue(tools.pollReadyAction().isEmpty());
                tools.putAway();
                world.update(((ToolSpec.StrikeSpec) selected.spec()).impactDelaySeconds());
                assertEquals(selected, tools.pollReadyAction().orElseThrow().tool());
                assertTrue(tools.remainingCooldown(id) > 0);
            }
            case CLEANING_SPRAY, CHAIN_STUN_GUN -> {
                assertEquals(selected, tools.pollReadyAction().orElseThrow().tool());
                assertEquals(id == CHAIN_STUN_GUN, tools.remainingCooldown(id) > 0);
            }
            default -> assertEquals(selected, tools.activeContinuousTool().orElseThrow());
        }
        assertTrue(tools.pollReadyAction().isEmpty());
        tools.putAway();
        assertTrue(tools.activeContinuousTool().isEmpty());
        assertTrue(tools.selectedTool().isEmpty());
    }

    @Test
    void replacementDropsCargoBeforeTheNextPressMovesThePointer() {
        var id = world.spawnRoach().orElseThrow().id();
        world.killRoach(id, SLIPPER, true).orElseThrow();
        world.update(.25);
        tools.toggle(ToolCategory.COLLECTION);
        var body = world.corpses().get(0);
        assertTrue(tools.press(body.x(), body.y()));
        assertEquals(id, tools.carriedCorpses().get(0).id());
        tools.moveTo(30, 40);
        assertTrue(equipment.unlock(TONGS));
        assertTrue(tools.press(90, 100));
        assertEquals(TONGS, tools.activeContinuousTool().orElseThrow().id());
        assertTrue(tools.carriedCorpses().isEmpty());
        var dropped = world.corpses().get(0);
        assertEquals(id, dropped.id());
        assertEquals(30, dropped.x());
        assertEquals(40, dropped.y());
    }

    @Test
    void changingAwayAndBackBetweenFramesEndsOnlyTheAffectedPress() {
        tools.toggle(ToolCategory.CLEANING);
        assertTrue(tools.press(1, 2));
        assertTrue(equipment.unlock(SWATTER));
        assertTrue(equipment.equip(TISSUE));
        assertFalse(tools.activeContinuousTool().isEmpty());
        assertTrue(equipment.unlock(SPONGE));
        assertTrue(equipment.equip(TISSUE));
        assertTrue(tools.activeContinuousTool().isEmpty());
    }

    @Test
    void slipperCanStrikeAgainAfterExactlyTwentyOneFramesAtSixtyFps() {
        tools.toggle(ToolCategory.COMBAT);
        for (int i = 0; i < 52; i++) {
            world.update(1.0 / 60);
        }
        assertTrue(tools.press(1, 2));
        tools.release();
        for (int i = 0; i < 20; i++) {
            world.update(1.0 / 60);
        }
        assertFalse(tools.press(1, 2));
        world.update(1.0 / 60);
        assertTrue(tools.press(1, 2));
    }

    @ParameterizedTest
    @EnumSource(value = ToolId.class, names = {"TWEEZERS", "TONGS"})
    void grabToolsPreferBodiesThenStartleOnlyTheClosestLiveRoach(ToolId id) throws IOException {
        if (id == TONGS) {
            assertTrue(equipment.unlock(TONGS));
        }
        var profile = BehaviorProfileLoader.loadCommon();
        for (int i = 0; i < 2; i++) {
            var target = world.spawnRoach().orElseThrow();
            target.reposition(200, 200, 0);
            world.killRoach(target.id(), SLIPPER, true).orElseThrow();
        }
        world.update(.25);
        var nearest = world.spawnRoach().orElseThrow();
        var other = world.spawnRoach().orElseThrow();
        for (var roach : world.roaches()) {
            roach.reposition(200, 200, 0);
            roach.enableBehavior(profile, 42);
        }
        world.update(.01);
        nearest.reposition(205, 200, 0);
        other.reposition(210, 200, 0);
        tools.toggle(ToolCategory.COLLECTION);
        int capacity = id == TONGS ? 2 : 1;
        for (int i = 0; i < 2; i += capacity) {
            var top = world.corpses().get(1 - i);
            assertTrue(tools.press(200, 200));
            assertEquals(capacity, tools.carriedCorpses().size());
            assertSame(top, tools.carriedCorpses().get(0));
            assertEquals(RoachState.WALKING, nearest.state());
            tools.moveTo(500, 400);
            tools.release();
        }
        assertTrue(tools.press(200, 200));
        assertTrue(tools.carriedCorpses().isEmpty());
        assertEquals(RoachState.STARTLED, nearest.state());
        assertEquals(RoachState.WALKING, other.state());
        tools.release();
        assertTrue(tools.press(200, 200));
        assertEquals(RoachState.WALKING, other.state());
    }

    @Test
    void missedSlipperStrikeStartlesOnlyWithinConfiguredRadius() throws IOException {
        var profile = BehaviorProfileLoader.loadCommon();
        var inside = world.spawnRoach().orElseThrow();
        var outside = world.spawnRoach().orElseThrow();
        for (var roach : world.roaches()) {
            roach.reposition(200, 100, 0);
            roach.enableBehavior(profile, 42);
        }
        world.update(.01);
        inside.reposition(196, 100, 0);
        outside.reposition(197, 100, 0);
        var action = new ToolAction(equipment.equipped(ToolCategory.COMBAT),
                100, 100, world.gameTimeSeconds());
        var events = new CombatSystem(world, new Random(42), new LaserSight(105, 42, 98)).resolve(action);

        assertEquals(1, events.size());
        assertEquals(RoachState.STARTLED, inside.state());
        assertEquals(RoachState.WALKING, outside.state());
    }
}
