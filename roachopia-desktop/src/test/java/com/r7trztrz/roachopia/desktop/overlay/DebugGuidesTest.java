package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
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
            guides.draw(graphics, world, tools, true);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(200, 200));
            for (var guide : DebugGuides.Guide.values()) {
                guides.set(guide, true);
            }
            guides.draw(graphics, world, tools, true);
            var pixels = canvas.snapshot(params, null).getPixelReader();
            assertEquals(Color.CRIMSON, pixels.getColor(200, 200));
            assertTrue(pixels.getColor(232, 200).getGreen() > .9);
            assertTrue(pixels.getColor(71, 50).getBlue() > .9);
            assertTrue(java.util.stream.IntStream.range(190, 210)
                    .anyMatch(y -> pixels.getColor(296, y).getRed() > .9));
            assertEquals(1, graphics.getLineWidth());
            graphics.clearRect(0, 0, 400, 400);
            tools.putAway();
            guides.draw(graphics, world, tools, false);
            var idle = canvas.snapshot(params, null).getPixelReader();
            assertEquals(0, idle.getArgb(200, 200));
            assertEquals(0, idle.getArgb(232, 200));
            assertTrue(idle.getColor(71, 50).getBlue() > .9);
            guides.set(DebugGuides.Guide.BODY, false);
            graphics.clearRect(0, 0, 400, 400);
            guides.draw(graphics, world, tools, false);
            assertEquals(0, canvas.snapshot(params, null).getPixelReader().getArgb(71, 50));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
