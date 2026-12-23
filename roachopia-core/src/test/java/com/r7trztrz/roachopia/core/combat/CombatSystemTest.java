package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;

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

    @Test
    void missStillPublishesAnImpact() {
        var action = new ToolController.Action(catalog.get(ToolId.SWATTER), 100, 100, 0);
        assertEquals(java.util.List.of(new CombatEvent.Impact(action, 0)), combat.resolveStrike(action));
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
