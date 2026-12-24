package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.LaserSight;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import javafx.application.Platform;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the guide overlay independently of the system mouse and desktop contents.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class DebugGuidesTest {
    private static final LaserSight SIGHT = new LaserSight(105, 42, 98);

    @Test
    void drawsOnlyEnabledGuidesAndKeepsBodyCirclesIndependentOfSelection() throws Exception {
        var equipment = new Equipment(ToolCatalogLoader.load());
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(400, 400);
            world.spawnRoach().orElseThrow().reposition(50, 50, 0);
            var tools = new ToolController(equipment, world);
            tools.toggle(ToolCategory.COMBAT);
            tools.moveTo(200, 200);
            var canvas = new Canvas(400, 400);
            var graphics = canvas.getGraphicsContext2D();
            var guides = new DebugGuides();
            var params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            guides.draw(graphics, world, tools, true, SIGHT);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(200, 200));
            for (var guide : DebugGuides.Guide.values()) {
                guides.set(guide, true);
            }
            guides.draw(graphics, world, tools, true, SIGHT);
            var pixels = canvas.snapshot(params, null).getPixelReader();
            assertEquals(Color.CRIMSON, pixels.getColor(200, 200));
            assertTrue(pixels.getColor(232, 200).getGreen() > .9);
            assertTrue(pixels.getColor(71, 50).getBlue() > .9);
            assertTrue(java.util.stream.IntStream.range(190, 210)
                    .anyMatch(y -> pixels.getColor(296, y).getRed() > .9));
            assertEquals(1, graphics.getLineWidth());
            graphics.clearRect(0, 0, 400, 400);
            tools.putAway();
            guides.draw(graphics, world, tools, false, SIGHT);
            var idle = canvas.snapshot(params, null).getPixelReader();
            assertEquals(0, idle.getArgb(200, 200));
            assertEquals(0, idle.getArgb(232, 200));
            assertTrue(idle.getColor(71, 50).getBlue() > .9);
            guides.set(DebugGuides.Guide.BODY, false);
            graphics.clearRect(0, 0, 400, 400);
            guides.draw(graphics, world, tools, false, SIGHT);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(71, 50));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void pickupPreviewWaitsForDeathAndLeavesTheWorldUntouched() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(400, 400);
            var roach = world.spawnRoach().orElseThrow();
            roach.reposition(200, 200, 0);
            world.killRoach(roach.id(), ToolId.SLIPPER, true).orElseThrow();
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), world);
            tools.toggle(ToolCategory.COLLECTION);
            tools.moveTo(200, 200);
            var canvas = new Canvas(400, 400);
            var guides = new DebugGuides();
            guides.set(DebugGuides.Guide.TARGETS, true);
            var params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            guides.draw(canvas.getGraphicsContext2D(), world, tools, true, SIGHT);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(222, 200));
            world.update(.25);
            guides.draw(canvas.getGraphicsContext2D(), world, tools, true, SIGHT);
            assertTrue(canvas.snapshot(params, null).getPixelReader().getColor(222, 200).getRed() > .9);
            assertEquals(1, world.corpses().size());
            assertTrue(tools.carriedCorpses().isEmpty());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void laserRangeFollowsTheFirstTargetAndDisappearsOnMiss() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(800, 600);
            var equipment = new Equipment(ToolCatalogLoader.load());
            for (var id : new ToolId[]{ToolId.SWATTER, ToolId.ELECTRIC_SWATTER,
                    ToolId.INSECTICIDE, ToolId.CHAIN_STUN_GUN}) {
                assertTrue(equipment.unlock(id));
            }
            var tools = new ToolController(equipment, world);
            tools.toggle(ToolCategory.COMBAT);
            tools.moveTo(400, 250);
            var target = world.spawnRoach().orElseThrow();
            target.reposition(300, 210, 0);
            var canvas = new Canvas(800, 600);
            var graphics = canvas.getGraphicsContext2D();
            var guides = new DebugGuides();
            guides.set(DebugGuides.Guide.RANGE, true);
            var params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            guides.draw(graphics, world, tools, true, SIGHT);
            var pixels = canvas.snapshot(params, null).getPixelReader();
            assertTrue(pixels.getColor(300, 390).getGreen() > .9);
            assertEquals(0, pixels.getArgb(400, 430));
            assertEquals(1, world.roaches().size());

            target.reposition(300, 450, 0);
            graphics.clearRect(0, 0, 800, 600);
            guides.draw(graphics, world, tools, true, SIGHT);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(300, 390));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
