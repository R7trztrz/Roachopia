package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.LaserSight;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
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
            guides.draw(graphics, world, tools, new Point2D(tools.x(), tools.y()), SIGHT, .36);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(200, 200));
            for (var guide : DebugGuides.Guide.values()) {
                guides.set(guide, true);
            }
            guides.draw(graphics, world, tools, new Point2D(tools.x(), tools.y()), SIGHT, .36);
            var pixels = canvas.snapshot(params, null).getPixelReader();
            assertEquals(Color.CRIMSON, pixels.getColor(200, 200));
            assertTrue(pixels.getColor(232, 200).getGreen() > .9);
            assertTrue(pixels.getColor(71, 50).getBlue() > .9);
            assertTrue(java.util.stream.IntStream.range(190, 210)
                    .anyMatch(y -> pixels.getColor(296, y).getRed() > .9));
            assertEquals(1, graphics.getLineWidth());
            graphics.clearRect(0, 0, 400, 400);
            tools.putAway();
            guides.draw(graphics, world, tools, null, SIGHT, .36);
            var idle = canvas.snapshot(params, null).getPixelReader();
            assertEquals(0, idle.getArgb(200, 200));
            assertEquals(0, idle.getArgb(232, 200));
            assertTrue(idle.getColor(71, 50).getBlue() > .9);
            guides.set(DebugGuides.Guide.BODY, false);
            graphics.clearRect(0, 0, 400, 400);
            guides.draw(graphics, world, tools, null, SIGHT, .36);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(71, 50));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void canisterPreviewMatchesActualPickupAndNeverDuplicatesDraggedValue() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var catalog = ToolCatalogLoader.load();
            var inspector = new CollectionInspector(catalog);
            var world = new GameWorld(400, 400);
            var tools = new ToolController(new Equipment(catalog), world);
            for (int i = 0; i < 2; i++) {
                var roach = world.spawnRoach().orElseThrow();
                roach.reposition(200, 200, 0);
                world.killRoach(roach.id(), ToolId.INSECTICIDE, false).orElseThrow();
            }
            world.update(.25);
            var body = world.collectCorpse(world.corpses().get(0).id()).orElseThrow();
            world.addCanister(DustCanister.eject(200, 200, List.of(body), world.gameTimeSeconds()));
            var guides = new DebugGuides();
            guides.set(DebugGuides.Guide.TARGETS, true);
            var point = new Point2D(200, 200);
            var canvas = new Canvas(400, 400);
            var g = canvas.getGraphicsContext2D();
            var params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            tools.toggle(ToolCategory.COLLECTION);
            tools.moveTo(200, 200);
            guides.draw(g, world, tools, point, SIGHT, .36);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(200, 171));
            world.update(.37);
            for (int i = 0; i < 2; i++) {
                g.clearRect(0, 0, 400, 400);
                guides.draw(g, world, tools, point, SIGHT, .36);
                var pixels = canvas.snapshot(params, null).getPixelReader();
                assertEquals(Color.GOLD, pixels.getColor(200, 171));
                assertEquals(0, pixels.getArgb(200, 178));
                assertFalse(tools.draggingCanister());
                tools.putAway();
            }
            var ground = (Label) inspector.lookup("#dev-ground");
            var held = (Label) inspector.lookup("#dev-held");
            inspector.refresh(world, tools);
            assertTrue(ground.getText().contains("1 罐  1 具"));
            assertTrue(tools.beginCanisterDrag(200, 200, 23, 29, .36));
            inspector.refresh(world, tools);
            assertTrue(ground.getText().contains("0 罐  0 具"));
            assertTrue(held.getText().contains("5 金币"));
            assertEquals(1, world.canisters().size());
            assertEquals(1, world.corpses().size());
            tools.putAway();
            inspector.refresh(world, tools);
            assertEquals("空", held.getText());
            assertTrue(ground.getText().contains("1 罐  1 具"));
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
            guides.draw(canvas.getGraphicsContext2D(), world, tools, new Point2D(tools.x(), tools.y()), SIGHT, .36);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(222, 200));
            world.update(.25);
            guides.draw(canvas.getGraphicsContext2D(), world, tools, new Point2D(tools.x(), tools.y()), SIGHT, .36);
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
            guides.draw(graphics, world, tools, new Point2D(tools.x(), tools.y()), SIGHT, .36);
            var pixels = canvas.snapshot(params, null).getPixelReader();
            assertTrue(pixels.getColor(300, 390).getGreen() > .9);
            assertEquals(0, pixels.getArgb(400, 430));
            assertEquals(1, world.roaches().size());

            target.reposition(300, 450, 0);
            graphics.clearRect(0, 0, 800, 600);
            guides.draw(graphics, world, tools, new Point2D(tools.x(), tools.y()), SIGHT, .36);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(300, 390));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
