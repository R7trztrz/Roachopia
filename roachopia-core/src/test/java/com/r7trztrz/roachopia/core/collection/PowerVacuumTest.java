package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.Wallet;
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
 * Checks the timing and ownership of automatic and manual ejections.
 *
 * @author Simon Tian
 */
class PowerVacuumTest {
    private final GameWorld world = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(1),
            roach -> roach.x() > 200 ? 37 : 5);
    private final Wallet wallet = new Wallet();
    private final List<Intake> events = new ArrayList<>();
    private final ToolController tools;
    private final GameplayTimeline timeline;

    PowerVacuumTest() {
        var equipment = new Equipment(new ToolCatalog(ToolFixtures.definitions()));
        for (var id : List.of(TONGS, SCOOP, HAND_VACUUM, POWER_VACUUM)) {
            assertTrue(equipment.unlock(id));
        }
        tools = new ToolController(equipment, world, wallet, events::add);
        tools.toggle(ToolCategory.COLLECTION);
        timeline = new GameplayTimeline(world, tools, new Random(2), ignored -> {}, ToolFixtures.SIGHT);
    }

    private void prepare(int count) {
        for (int i = 0; i < count; i++) {
            var roach = world.spawnRoach().orElseThrow();
            roach.reposition(199 + 2 * (i % 2), 200, 0);
            world.killRoach(roach.id(), INSECTICIDE, false).orElseThrow();
        }
        timeline.advance(.25);
        assertTrue(tools.press(200, 200));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 60, 120})
    void movingNozzleEjectsTwiceWithoutInterruptingIntake(int fps) {
        prepare(42);
        for (int i = 0; i < 3 * fps; i++) {
            double from = tools.x();
            tools.moveTo(200 + 30.0 * (i + 1) / fps, 200);
            timeline.advance(1.0 / fps, from, 200);
        }
        assertEquals(42, events.size());
        for (int i = 0; i < events.size(); i++) {
            assertEquals(.25 + .07 * i, events.get(i).timeSeconds(), 1e-9);
        }
        assertTrue(world.corpses().isEmpty());
        assertEquals(2, world.canisters().size());
        for (int i = 0; i < 2; i++) {
            var can = world.canisters().get(i);
            assertEquals(200 + 30 * .07 * (19 + i * 20), can.x(), 1e-8);
            assertEquals(3 - .07 * (19 + i * 20), can.ageSeconds(world.gameTimeSeconds()), 1e-8);
            // The nozzle moves toward the 21 higher-priced bodies first.
            assertEquals(i == 0 ? 740 : 132, can.totalSaleValue());
            assertEquals(events.subList(i * 20, i * 20 + 20).stream().map(Intake::corpse).toList(), can.contents());
        }
        assertEquals(0, wallet.balance());
        tools.release();
        assertTrue(tools.sellVacuum());
        assertFalse(tools.sellVacuum());
        assertEquals(10, wallet.balance());
        assertEquals(2, world.canisters().size());
    }

    @Test
    void earlyEjectionDoesNotResetDeadlineOrSellSealedCargo() {
        prepare(4);
        assertTrue(tools.ejectCanister());
        assertFalse(tools.ejectCanister());
        timeline.advance(.069);
        assertTrue(tools.vacuumLoad(POWER_VACUUM).isEmpty());
        timeline.advance(.002);
        assertEquals(1, tools.vacuumLoad(POWER_VACUUM).size());
        tools.release();
        tools.moveTo(300, 240);
        assertTrue(tools.ejectCanister());
        assertEquals(300, world.canisters().get(1).x());
        assertEquals(240, world.canisters().get(1).y());
        assertFalse(tools.sellVacuum());
        assertEquals(0, wallet.balance());
        assertTrue(tools.press(200, 200));
        timeline.advance(.08);
        tools.clearDesktop();
        assertTrue(world.canisters().isEmpty());
        assertEquals(1, tools.vacuumLoad(POWER_VACUUM).size());
    }
}
