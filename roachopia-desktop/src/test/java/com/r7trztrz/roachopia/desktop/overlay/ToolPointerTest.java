package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.CombatTimeline;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises pointer placement and native cursor handoff without moving the user's mouse.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class ToolPointerTest {
    @Test
    void drawsEachEquippedTextureAtItsConfiguredHotspot() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var assets = new ToolAssets();
            var catalog = ToolCatalogLoader.load();
            var equipment = new Equipment(catalog);
            var tools = new ToolController(equipment, new GameWorld(500, 300));
            var canvas = new Canvas(500, 300);
            var pointer = new ToolPointer(canvas, assets);
            var graphics = canvas.getGraphicsContext2D();
            for (var slot : ToolCategory.values()) {
                tools.toggle(slot);
                for (var tool : catalog.toolsIn(slot)) {
                    if (!equipment.owns(tool.id())) {
                        assertTrue(equipment.unlock(tool.id()));
                    }
                    graphics.clearRect(0, 0, 500, 300);
                    pointer.update(tools, new Point2D(180, 150), false);
                    pointer.render();
                    assertSame(Cursor.NONE, canvas.getCursor());
                    assertEquals(180, tools.x());
                    assertEquals(150, tools.y());
                    assertTrue(graphics.getTransform().isIdentity());

                    var visual = assets.visual(tool.id());
                    double left = 180 + visual.pointerOffset().x() - visual.width() * visual.hotspot().x();
                    double top = 150 + visual.pointerOffset().y() - visual.height() * visual.hotspot().y();
                    var image = snapshot(canvas);
                    var pixels = image.getPixelReader();
                    int opaque = 0;
                    for (int y = 0; y < image.getHeight(); y++) {
                        for (int x = 0; x < image.getWidth(); x++) {
                            if ((pixels.getArgb(x, y) >>> 24) > 128) {
                                assertTrue(x >= left - 1 && x <= left + visual.width() + 1
                                        && y >= top - 1 && y <= top + visual.height() + 1, tool.id()::name);
                                opaque++;
                            }
                        }
                    }
                    assertTrue(opaque > 400, tool.id()::name);
                }
            }
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void restoresNativeCursorOverControlsOutsideCanvasAndAfterCancellation() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), new GameWorld(500, 300));
            var canvas = new Canvas(500, 300);
            var toolbar = new Region();
            toolbar.resizeRelocate(100, 220, 300, 60);
            var close = new Region();
            close.resizeRelocate(440, 12, 32, 32);
            var pointer = new ToolPointer(canvas, new ToolAssets(), toolbar, close);
            var center = new Point2D(250, 150);
            pointer.update(tools, center, false);
            assertNull(canvas.getCursor());
            tools.toggle(ToolCategory.COMBAT);
            for (var point : new Point2D[]{new Point2D(250, 235), new Point2D(455, 20),
                    new Point2D(-1, 0), new Point2D(500, 200), new Point2D(10, 300), null}) {
                pointer.update(tools, center, false);
                assertSame(Cursor.NONE, canvas.getCursor());
                pointer.update(tools, point, false);
                assertNull(canvas.getCursor());
                pointer.render();
                assertEquals(0, snapshot(canvas).getPixelReader().getArgb(250, 150));
            }
            pointer.update(tools, center, true);
            assertNull(canvas.getCursor());
            pointer.update(tools, Point2D.ZERO, false);
            pointer.render();
            var pixels = snapshot(canvas).getPixelReader();
            assertTrue((pixels.getArgb(0, 0) >>> 24) > 0);
            assertEquals(0, pixels.getArgb(56, 56));
            assertEquals(0, tools.x());
            assertEquals(0, tools.y());
            tools.putAway();
            pointer.update(tools, center, false);
            assertNull(canvas.getCursor());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void everyToolRemainsVisibleAtAllCornersWithoutMovingTheActionPoint() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var catalog = ToolCatalogLoader.load();
            var equipment = new Equipment(catalog);
            var tools = new ToolController(equipment, new GameWorld(500, 300));
            var canvas = new Canvas(500, 300);
            var pointer = new ToolPointer(canvas, new ToolAssets());
            var missing = new ArrayList<String>();
            for (var slot : ToolCategory.values()) {
                tools.toggle(slot);
                for (var tool : catalog.toolsIn(slot)) {
                    if (!equipment.owns(tool.id())) {
                        assertTrue(equipment.unlock(tool.id()));
                    }
                    for (var point : new Point2D[]{Point2D.ZERO, new Point2D(499, 0),
                            new Point2D(0, 299), new Point2D(499, 299)}) {
                        canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
                        pointer.update(tools, point, false);
                        pointer.render();
                        assertEquals(point.getX(), tools.x());
                        assertEquals(point.getY(), tools.y());
                        assertSame(Cursor.NONE, canvas.getCursor());
                        if (!hasVisiblePixels(snapshot(canvas))) {
                            missing.add(tool.id() + " at " + point);
                        }
                    }
                }
            }
            assertTrue(missing.isEmpty(), missing::toString);
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    private static boolean hasVisiblePixels(WritableImage image) {
        var pixels = image.getPixelReader();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((pixels.getArgb(x, y) >>> 24) > 128) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void committedSlipperLocksUntilRecoveryAndSurvivesASelectionChange() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(500, 300);
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), world);
            var canvas = new Canvas(500, 300);
            var pointer = new ToolPointer(canvas, new ToolAssets());
            var next = new Point2D(400, 150);
            assertFalse(pointer.press(tools, 100, 150, 0));
            tools.toggle(ToolCategory.COMBAT);
            assertTrue(pointer.press(tools, 100, 150, 0));
            tools.release();
            assertFalse(pointer.press(tools, 400, 150, 0));
            pointer.advanceStrike(.04);
            pointer.update(tools, next, false);
            pointer.render();
            assertSame(Cursor.NONE, canvas.getCursor());
            var lifted = snapshot(canvas).getPixelReader();
            assertTrue((lifted.getArgb(100, 127) >>> 24) > 0);
            assertEquals(0, lifted.getArgb(400, 150));
            assertEquals(100, tools.x());
            tools.toggle(ToolCategory.CLEANING);
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            pointer.advanceStrike(.08);
            pointer.update(tools, next, false);
            pointer.render();
            var switched = snapshot(canvas).getPixelReader();
            assertTrue((switched.getArgb(100, 150) >>> 24) > 0);
            assertTrue((switched.getArgb(400, 150) >>> 24) > 0);
            tools.toggle(ToolCategory.COMBAT);
            pointer.advanceStrike(.18);
            pointer.update(tools, next, false);
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            pointer.render();
            var recovered = snapshot(canvas).getPixelReader();
            assertEquals(0, recovered.getArgb(100, 150));
            assertTrue((recovered.getArgb(400, 150) >>> 24) > 0);
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void overlappingSwattersResolveAndRecoverIndependently() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(500, 300);
            var equipment = new Equipment(ToolCatalogLoader.load());
            var tools = new ToolController(equipment, world);
            var canvas = new Canvas(500, 300);
            var pointer = new ToolPointer(canvas, new ToolAssets());
            for (int x : new int[]{140, 450, 455, 325}) {
                world.spawnRoach().orElseThrow().reposition(x, 150, 0);
            }

            tools.toggle(ToolCategory.COMBAT);
            assertTrue(equipment.unlock(ToolId.SWATTER));
            assertTrue(pointer.press(tools, 100, 150, 0));
            tools.release();
            assertTrue(equipment.unlock(ToolId.ELECTRIC_SWATTER));
            assertTrue(pointer.press(tools, 400, 150, 0));
            tools.putAway();
            assertEquals(.28, tools.remainingCooldown(ToolId.SWATTER), 1e-9);
            assertEquals(.22, tools.remainingCooldown(ToolId.ELECTRIC_SWATTER), 1e-9);
            var timeline = new CombatTimeline(world, tools, new Random(1), pointer::showImpact);
            timeline.advance(.02);
            assertTrue(world.corpses().isEmpty());
            pointer.advanceStrike(world.gameTimeSeconds());
            pointer.render();
            assertBothSidesVisible(canvas);

            // The faster second strike lands first. Each victim gets its own splatter roll.
            timeline.advance(.02);
            assertEquals(2, world.corpses().size());
            assertEquals(CorpseAppearance.CHARRED, world.corpses().get(0).corpseAppearance());
            assertEquals(CorpseAppearance.FLATTENED, world.corpses().get(1).corpseAppearance());
            assertEquals(1, world.stains().size());
            timeline.advance(.02);
            assertEquals(3, world.corpses().size());
            assertEquals(ToolId.SWATTER, world.corpses().get(2).killingTool());
            assertEquals(2, world.stains().size());
            assertEquals(1, world.roaches().size());

            // Both heads have recovered, leaving only the two fading contact effects.
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            pointer.advanceStrike(.171);
            pointer.render();
            assertBothSidesVisible(canvas);
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            pointer.advanceStrike(.30);
            pointer.render();
            assertFalse(hasVisiblePixels(snapshot(canvas)));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    private static void assertBothSidesVisible(Canvas canvas) {
        var pixels = snapshot(canvas).getPixelReader();
        for (int x : new int[]{0, 250}) {
            var half = new WritableImage(pixels, x, 0, 250, 300);
            assertTrue(hasVisiblePixels(half), "Missing strike near x=" + x);
        }
    }

    @Test
    void mistFollowsMirroredNozzleAndStopsOnReleaseOrToolbarEntry() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var equipment = new Equipment(ToolCatalogLoader.load());
            equipment.unlock(ToolId.SWATTER);
            equipment.unlock(ToolId.ELECTRIC_SWATTER);
            equipment.unlock(ToolId.INSECTICIDE);
            var tools = new ToolController(equipment, new GameWorld(500, 300));
            tools.toggle(ToolCategory.COMBAT);
            var canvas = new Canvas(500, 300);
            var toolbar = new Region();
            toolbar.resizeRelocate(200, 100, 100, 100);
            var pointer = new ToolPointer(canvas, new ToolAssets(), toolbar);
            for (int x : new int[]{100, 420}) {
                var aim = new Point2D(x, 150);
                assertTrue(pointer.press(tools, x, 150, 0));
                pointer.update(tools, aim, false);
                pointer.render();
                var image = snapshot(canvas);
                assertTrue(hasVisiblePixels(new WritableImage(image.getPixelReader(), x - 24, 126, 48, 48)));
                tools.release();
                canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
                pointer.update(tools, aim, false);
                pointer.render();
                var idle = snapshot(canvas);
                assertFalse(hasVisiblePixels(new WritableImage(idle.getPixelReader(), x - 24, 126, 48, 48)));
                canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            }
            assertTrue(pointer.press(tools, 100, 150, 0));
            pointer.update(tools, new Point2D(250, 150), false);
            assertFalse(pointer.isVisible());
            assertTrue(tools.activeContinuousTool().isEmpty());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    private static WritableImage snapshot(Canvas canvas) {
        var parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return canvas.snapshot(parameters, null);
    }
}
