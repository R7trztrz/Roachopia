package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.Wallet;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises timed intake, ownership and sales using the shared gameplay clock.
 *
 * @author Simon Tian
 */
class HandVacuumTest {
    private final GameWorld world = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(1),
            roach -> roach.x() > 200 ? 37 : 5);
    private final Equipment equipment = new Equipment(new ToolCatalog(ToolFixtures.definitions()));
    private final Wallet wallet = new Wallet();
    private final List<Intake> events = new ArrayList<>();
    private final ToolController tools = new ToolController(equipment, world, wallet, events::add);
    private final GameplayTimeline timeline = new GameplayTimeline(world, tools, new Random(2),
            ignored -> {}, ToolFixtures.SIGHT);

    HandVacuumTest() {
        for (var id : List.of(TONGS, SCOOP, HAND_VACUUM)) {
            assertTrue(equipment.unlock(id));
        }
        tools.toggle(ToolCategory.COLLECTION);
    }

    private Corpse body(double x) {
        var target = world.spawnRoach().orElseThrow();
        target.reposition(x, 200, 0);
        return world.killRoach(target.id(), SLIPPER, true).orElseThrow().corpse();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 60, 120})
    void fullLoadStopsAtTenAndSellsOnce(int fps) {
        for (int i = 0; i < 11; i++) {
            body(200);
        }
        timeline.advance(.25);
        assertTrue(tools.press(200, 200));
        assertEquals(1, events.size());
        for (int i = 0; i < fps * 2; i++) {
            timeline.advance(1.0 / fps);
        }
        assertEquals(10, events.size());
        for (int i = 0; i < 10; i++) {
            assertEquals(.25 + i * .125, events.get(i).timeSeconds(), 1e-10);
        }
        assertEquals(1, world.corpses().size());
        assertEquals(11, world.stains().size());
        assertTrue(world.canisters().isEmpty());
        assertTrue(tools.sellVacuum());
        assertFalse(tools.sellVacuum());
        assertEquals(50, wallet.balance());
        timeline.advance(1);
        assertEquals(1, world.corpses().size());
    }

    @Test
    void rapidClicksAndReequippingCannotBypassTheInterval() {
        var first = body(200);
        var second = body(210);
        timeline.advance(.25);
        tools.press(200, 200);
        tools.release();
        assertTrue(equipment.equip(TWEEZERS));
        assertFalse(tools.sellVacuum());
        assertTrue(equipment.equip(HAND_VACUUM));
        for (int i = 0; i < 8; i++) {
            tools.press(200, 200);
            tools.release();
        }
        timeline.advance(.124);
        assertTrue(tools.press(200, 200));
        assertEquals(List.of(first), tools.vacuumLoad(HAND_VACUUM));
        timeline.advance(.001);
        tools.release();
        assertEquals(List.of(first, second), tools.vacuumLoad(HAND_VACUUM));
        timeline.clearDesktop();
        tools.toggle(ToolCategory.COLLECTION);
        assertTrue(tools.sellVacuum());
        assertEquals(42, wallet.balance());
    }

    @Test
    void waitingForDeathDoesNotBankIntakes() {
        tools.press(200, 200);
        timeline.advance(2);
        body(200);
        body(210);
        timeline.advance(.249);
        assertTrue(events.isEmpty());
        timeline.advance(.001);
        assertEquals(1, events.size());
        tools.release();
        timeline.advance(.5);
        assertEquals(1, events.size());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 60})
    void movingPointerFindsTheFirstContactAndResamplesAtTheDeadline(int frames) {
        body(200);
        body(300);
        timeline.advance(.25);
        tools.press(100, 200);
        for (int i = 1; i <= frames; i++) {
            double from = tools.x();
            tools.moveTo(100 + 400.0 * i / frames, 200);
            timeline.advance(.5 / frames, from, 200);
        }
        assertEquals(2, events.size());
        assertEquals(.275, events.get(0).timeSeconds(), 1e-8);
        assertEquals(.400, events.get(1).timeSeconds(), 1e-8);
    }
}
