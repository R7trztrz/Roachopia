package com.r7trztrz.roachopia.core.cleaning;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.Stain;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the real input queue and world clock, including motion between frames.
 *
 * @author Simon Tian
 */
class CleaningSystemTest {
    private final GameWorld world = new GameWorld(800, 600);
    private final Equipment equipment = new Equipment(new ToolCatalog(ToolFixtures.definitions()));
    private final ToolController tools = new ToolController(equipment, world);
    private final List<CleaningEvent> events = new ArrayList<>();
    private final GameplayTimeline timeline = new GameplayTimeline(world, tools, new Random(1),
            ignored -> {}, ToolFixtures.SIGHT, events::add);

    private void select(ToolId id) {
        tools.toggle(ToolCategory.CLEANING);
        for (var next : List.of(ToolId.SPONGE, ToolId.BRUSH, ToolId.CLEANING_SPRAY, ToolId.ELECTRIC_SCRUBBER)) {
            if (tools.selectedTool().orElseThrow().id() == id) {
                break;
            }
            assertTrue(equipment.unlock(next));
        }
    }

    private Stain stain(int x, int y) {
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(x, y, 0);
        return world.killRoach(roach.id(), ToolId.SLIPPER, true).orElseThrow().stain().orElseThrow();
    }

    @ParameterizedTest
    @CsvSource({"TISSUE,5", "SPONGE,3", "BRUSH,2"})
    void countsSinglePassesAcrossOverlappingStainsEvenBetweenFrames(ToolId id, int passes) {
        select(id);
        stain(200, 200);
        stain(220, 205);
        tools.press(50, 200);
        for (int i = 1; i < passes; i++) {
            tools.moveTo(i % 2 == 1 ? 400 : 50, 200);
        }
        timeline.advance(0);
        assertEquals(2, world.stains().size());
        assertTrue(world.stains().get(0).opacity() < 1);
        tools.moveTo(passes % 2 == 1 ? 400 : 50, 200);
        tools.release();
        timeline.advance(0);
        assertTrue(world.stains().isEmpty());
        assertEquals(2, world.corpses().size());
        assertEquals(2 * passes, events.size());
        assertEquals(CleaningEvent.Kind.SHINE, events.get(events.size() - 1).kind());
    }

    @Test
    void ignoresJitterContinuationAndPerpendicularTravel() {
        select(ToolId.TISSUE);
        var target = stain(200, 200);
        tools.press(180, 200);
        for (int i = 0; i < 10; i++) {
            tools.moveTo(203, 200);
            tools.moveTo(180, 200);
        }
        timeline.advance(.02);
        assertEquals(5, target.durability());
        tools.moveTo(204, 200);
        tools.moveTo(230, 200);
        tools.moveTo(230, 225);
        timeline.advance(.02);
        assertEquals(4, target.durability());
        tools.moveTo(200, 225);
        timeline.advance(.02);
        assertEquals(3, target.durability());
    }

    @Test
    void clipsTravelAndDiscardsIncompleteStrokesAcrossPresses() {
        select(ToolId.TISSUE);
        var target = stain(200, 200);
        tools.press(50, 200);
        tools.moveTo(160, 200);
        tools.release();
        tools.press(160, 200);
        tools.moveTo(180, 200);
        timeline.advance(.01);
        assertEquals(5, target.durability());
        tools.moveTo(184, 200);
        timeline.advance(.01);
        assertEquals(4, target.durability());
    }

    @Test
    void sprayIsCommittedOncePerClickAndUsesOriginalPosition() {
        select(ToolId.CLEANING_SPRAY);
        var target = stain(328, 200);
        var outside = stain(329, 200);
        assertTrue(tools.press(200, 200));
        assertFalse(tools.press(200, 200));
        tools.moveTo(500, 200);
        tools.release();
        timeline.advance(.1);
        assertEquals(1, target.durability());
        assertEquals(5, outside.durability());
        tools.press(200, 200);
        tools.putAway();
        timeline.advance(0);
        assertEquals(List.of(outside), world.stains());
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60})
    void scrubRequiresContinuousContactAcrossFrames(int fps) {
        select(ToolId.ELECTRIC_SCRUBBER);
        stain(200, 200);
        tools.press(200, 200);
        timeline.advance(.2);
        tools.release();
        tools.press(200, 200);
        timeline.advance(.2);
        tools.moveTo(500, 200);
        timeline.advance(.01, 200, 200);
        tools.moveTo(200, 200);
        timeline.advance(.01, 500, 200);
        // The return sweep spends its final 128 of 300 units inside the contact circle.
        double remaining = .32 - .01 * 128 / 300;
        for (int i = 0; i < (int) (remaining * fps); i++) {
            timeline.advance(1.0 / fps);
        }
        assertEquals(1, world.stains().size());
        timeline.advance(1.0 / fps);
        assertTrue(world.stains().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 60, 120})
    void scrubSettlesAllElapsedCyclesForDifferentDurabilities(int fps) {
        var tough = new Stain(java.util.UUID.randomUUID(), 200, 200, Stain.Shape.OVAL, 0, 128, 15);
        var ordinary = stain(200, 200);
        world.addStain(tough);
        select(ToolId.ELECTRIC_SCRUBBER);
        tools.press(200, 200);
        for (int i = 0; i < fps; i++) {
            timeline.advance(1.0 / fps);
        }
        assertTrue(ordinary.isClean());
        assertEquals(0, tough.durability());
        assertTrue(world.stains().isEmpty());
        assertEquals(4, events.size());
    }

    @Test
    void poweredSweepTimestampsCyclesAndDiscardsContactAfterExit() {
        select(ToolId.ELECTRIC_SCRUBBER);
        var target = new Stain(java.util.UUID.randomUUID(), 400, 200, Stain.Shape.ROUND, 0, 128, 20);
        world.addStain(target);
        // Cross a 256-unit contact diameter in 0.8 seconds and leave both endpoints outside.
        tools.press(240, 200);
        tools.moveTo(560, 200);
        timeline.advance(1, 240, 200);
        assertEquals(10, target.durability());
        assertEquals(2, events.size());
        assertEquals(.42, events.get(0).timeSeconds(), 1e-10);
        assertEquals(.74, events.get(1).timeSeconds(), 1e-10);
        tools.moveTo(400, 200);
        timeline.advance(.3);
        assertEquals(10, target.durability());
        timeline.advance(.02);
        assertEquals(5, target.durability());
    }

    @Test
    void approachCreditsOnlyTimeInsideTheContactCircle() {
        select(ToolId.ELECTRIC_SCRUBBER);
        var direct = stain(200, 200);
        var approached = stain(600, 200);
        tools.press(200, 200);
        timeline.advance(.319);
        assertFalse(direct.isClean());
        timeline.advance(.001);
        assertTrue(direct.isClean());

        // Stay outside for a full second, then spend half of a 200 ms sweep in range.
        tools.moveTo(344, 200);
        timeline.advance(1);
        tools.moveTo(600, 200);
        timeline.advance(.2, 344, 200);
        timeline.advance(.219);
        assertFalse(approached.isClean());
        timeline.advance(.001);
        assertTrue(approached.isClean());
    }

    @Test
    void clearingDesktopDiscardsPendingMotion() {
        select(ToolId.TISSUE);
        tools.press(100, 200);
        tools.moveTo(300, 200);
        timeline.clearDesktop();
        var fresh = stain(200, 200);
        timeline.advance(.02);
        assertEquals(5, fresh.durability());
        assertTrue(events.isEmpty());
    }
}
