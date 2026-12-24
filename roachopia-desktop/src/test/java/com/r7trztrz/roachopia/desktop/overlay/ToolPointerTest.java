package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.cleaning.CleaningEvent;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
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
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            var graphics = canvas.getGraphicsContext2D();
            for (var slot : ToolCategory.values()) {
                tools.toggle(slot);
                for (var tool : catalog.toolsIn(slot)) {
                    if (!equipment.owns(tool.id())) {
                        assertTrue(equipment.unlock(tool.id()));
                    }
                    graphics.clearRect(0, 0, 500, 300);
                    input.update(new Point2D(180, 150), false);
                    renderer.render(input.frame());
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
                            if (tool.id() == ToolId.CHAIN_STUN_GUN && Math.hypot(x - 180, y - 150) <= 12) {
                                continue;
                            }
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
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas, toolbar, close), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            var center = new Point2D(250, 150);
            input.update(center, false);
            assertNull(canvas.getCursor());
            tools.toggle(ToolCategory.COMBAT);
            for (var point : new Point2D[]{new Point2D(250, 235), new Point2D(455, 20),
                    new Point2D(-1, 0), new Point2D(500, 200), new Point2D(10, 300), null}) {
                input.update(center, false);
                assertSame(Cursor.NONE, canvas.getCursor());
                input.update(point, false);
                assertNull(canvas.getCursor());
                renderer.render(input.frame());
                assertEquals(0, snapshot(canvas).getPixelReader().getArgb(250, 150));
            }
            input.update(center, true);
            assertNull(canvas.getCursor());
            input.update(Point2D.ZERO, false);
            renderer.render(input.frame());
            var pixels = snapshot(canvas).getPixelReader();
            assertTrue((pixels.getArgb(0, 0) >>> 24) > 0);
            assertEquals(0, pixels.getArgb(56, 56));
            assertEquals(0, tools.x());
            assertEquals(0, tools.y());
            tools.putAway();
            input.update(center, false);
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
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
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
                        input.update(point, false);
                        renderer.render(input.frame());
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
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            var next = new Point2D(400, 150);
            assertFalse(input.press(100, 150, 0));
            tools.toggle(ToolCategory.COMBAT);
            assertTrue(input.press(100, 150, 0));
            input.release();
            assertFalse(input.press(400, 150, 0));
            input.advance(.04);
            renderer.advance(.04);
            input.update(next, false);
            renderer.render(input.frame());
            assertSame(Cursor.NONE, canvas.getCursor());
            var lifted = snapshot(canvas).getPixelReader();
            assertTrue((lifted.getArgb(100, 127) >>> 24) > 0);
            assertEquals(0, lifted.getArgb(400, 150));
            assertEquals(100, tools.x());
            tools.toggle(ToolCategory.CLEANING);
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            input.advance(.08);
            renderer.advance(.08);
            input.update(next, false);
            renderer.render(input.frame());
            var switched = snapshot(canvas).getPixelReader();
            assertTrue((switched.getArgb(100, 150) >>> 24) > 0);
            assertTrue((switched.getArgb(400, 150) >>> 24) > 0);
            tools.toggle(ToolCategory.COMBAT);
            input.update(next, false);
            assertEquals(100, tools.x());
            input.advance(.18);
            renderer.advance(.18);
            assertEquals(400, tools.x());
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            renderer.render(input.frame());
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
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            for (int x : new int[]{140, 450, 455, 325}) {
                world.spawnRoach().orElseThrow().reposition(x, 150, 0);
            }

            tools.toggle(ToolCategory.COMBAT);
            assertTrue(equipment.unlock(ToolId.SWATTER));
            assertTrue(input.press(100, 150, 0));
            input.release();
            assertTrue(equipment.unlock(ToolId.ELECTRIC_SWATTER));
            assertTrue(input.press(400, 150, 0));
            tools.putAway();
            assertEquals(.28, tools.remainingCooldown(ToolId.SWATTER), 1e-9);
            assertEquals(.22, tools.remainingCooldown(ToolId.ELECTRIC_SWATTER), 1e-9);
            var timeline = new GameplayTimeline(world, tools, new Random(1), renderer::onCombatEvents, assets.laserSight());
            timeline.advance(.02);
            assertTrue(world.corpses().isEmpty());
            input.advance(world.gameTimeSeconds());
            renderer.advance(world.gameTimeSeconds());
            renderer.render(input.frame());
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
            input.advance(.171);
            renderer.advance(.171);
            renderer.render(input.frame());
            assertBothSidesVisible(canvas);
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            input.advance(.30);
            renderer.advance(.30);
            renderer.render(input.frame());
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
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas, toolbar), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            for (int x : new int[]{100, 420}) {
                var aim = new Point2D(x, 150);
                assertTrue(input.press(x, 150, 0));
                input.update(aim, false);
                renderer.render(input.frame());
                var image = snapshot(canvas);
                assertTrue(hasVisiblePixels(new WritableImage(image.getPixelReader(), x - 24, 126, 48, 48)));
                input.release();
                canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
                input.update(aim, false);
                renderer.render(input.frame());
                var idle = snapshot(canvas);
                assertFalse(hasVisiblePixels(new WritableImage(idle.getPixelReader(), x - 24, 126, 48, 48)));
                canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            }
            assertTrue(input.press(100, 150, 0));
            input.update(new Point2D(250, 150), false);
            assertFalse(input.isVisible());
            assertTrue(tools.activeContinuousTool().isEmpty());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void blockedPressCannotStartCooldownOrQueueAnAttack() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(500, 300);
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), world);
            var canvas = new Canvas(500, 300);
            var toolbar = new Region();
            toolbar.resizeRelocate(200, 100, 100, 100);
            var input = new ToolInput(tools, new ToolPointer(canvas, toolbar), new ToolAssets().animations());
            tools.toggle(ToolCategory.COMBAT);
            assertFalse(input.press(250, 150, 0));
            assertFalse(input.press(-1, 100, 0));
            assertFalse(input.press(500, 100, 0));
            assertEquals(0, tools.remainingCooldown(ToolId.SLIPPER));
            assertEquals(Double.POSITIVE_INFINITY, tools.secondsUntilNextAction());
            assertTrue(input.frame().strikes().isEmpty());
            assertTrue(input.press(100, 150, 0));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void repaintingSavedFrameDoesNotRestoreCancelledInputOrAdvanceTime() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(500, 300);
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), world);
            var canvas = new Canvas(500, 300);
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            tools.toggle(ToolCategory.COMBAT);
            input.update(new Point2D(100, 150), false);
            assertTrue(input.press(100, 150, 0));
            var saved = input.frame();
            assertThrows(UnsupportedOperationException.class, saved.strikes()::clear);
            input.clearDesktop();
            tools.clearDesktop();
            renderer.clear();
            assertTrue(input.frame().strikes().isEmpty());
            for (int i = 0; i < 2; i++) {
                canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
                renderer.render(saved);
                assertTrue(hasVisiblePixels(snapshot(canvas)));
                assertTrue(canvas.getGraphicsContext2D().getTransform().isIdentity());
            }
            assertNull(canvas.getCursor());
            assertTrue(tools.selectedTool().isEmpty());
            assertEquals(Double.POSITIVE_INFINITY, tools.secondsUntilNextAction());
            assertEquals(0, world.gameTimeSeconds());
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            renderer.render(input.frame());
            assertFalse(hasVisiblePixels(snapshot(canvas)));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void laserUsesSightOnlyUntilFiredAndPersistsAfterSwitching() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(640, 320);
            var equipment = new Equipment(ToolCatalogLoader.load());
            for (var id : new ToolId[]{ToolId.SWATTER, ToolId.ELECTRIC_SWATTER,
                    ToolId.INSECTICIDE, ToolId.CHAIN_STUN_GUN}) {
                assertTrue(equipment.unlock(id));
            }
            var tools = new ToolController(equipment, world);
            var canvas = new Canvas(640, 320);
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            var timeline = new GameplayTimeline(world, tools, new Random(1),
                    renderer::onCombatEvents, assets.laserSight());
            tools.toggle(ToolCategory.COMBAT);
            var aim = new Point2D(350, 160);
            input.update(aim, false);
            renderer.render(input.frame());
            var idle = snapshot(canvas).getPixelReader();
            assertEquals(Color.WHITE, idle.getColor(350, 160));
            assertEquals(0, idle.getArgb(300, 140));
            world.spawnRoach().orElseThrow().reposition(200, 100, 0);
            world.spawnRoach().orElseThrow().reposition(130, 220, 0);
            world.spawnRoach().orElseThrow().reposition(270, 250, 0);
            assertTrue(input.press(350, 160, 0));
            input.release();
            assertFalse(input.press(350, 160, 0));
            timeline.advance(.06);
            assertEquals(3, world.corpses().size());
            var scene = new GameRenderer(canvas, new RoachAssets());
            scene.render(world);
            renderer.advance(world.gameTimeSeconds());
            renderer.render(input.frame());
            var image = snapshot(canvas);
            assertTrue(image.getPixelReader().getColor(300, 140).getOpacity() > .5);
            assertEquals(0, image.getPixelReader().getArgb(50, 40));
            var preview = new BufferedImage(640, 320, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 320; y++) {
                for (int x = 0; x < 640; x++) {
                    preview.setRGB(x, y, image.getPixelReader().getArgb(x, y));
                }
            }
            ImageIO.write(preview, "png", Path.of("target", "laser-preview.png").toFile());
            tools.putAway();
            input.clear();
            canvas.getGraphicsContext2D().clearRect(0, 0, 640, 320);
            renderer.render(input.frame());
            assertTrue(hasVisiblePixels(snapshot(canvas)));
            canvas.getGraphicsContext2D().clearRect(0, 0, 640, 320);
            renderer.advance(.5);
            renderer.render(input.frame());
            assertFalse(hasVisiblePixels(snapshot(canvas)));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void tweezersCarryAboveControlsAndDropAtTheLastDragSample() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(460, 240);
            var target = world.spawnRoach().orElseThrow();
            target.reposition(100, 150, 0);
            var corpse = world.killRoach(target.id(), ToolId.SLIPPER, true).orElseThrow().corpse();
            world.update(.25);
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), world);
            var assets = new ToolAssets();
            var canvas = new Canvas(460, 240);
            var scene = new GameRenderer(canvas, new RoachAssets());
            var grip = new TweezersView(assets, scene);
            var control = new Region();
            control.resizeRelocate(200, 130, 180, 55);
            control.setStyle("-fx-background-color: #fff7e6;");
            var pane = new javafx.scene.layout.Pane(canvas, control, grip);
            control.setManaged(false);
            new javafx.scene.Scene(pane, 460, 240);
            pane.applyCss();
            pane.layout();
            var input = new ToolInput(tools, new ToolPointer(canvas, control), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            tools.toggle(ToolCategory.COLLECTION);
            assertTrue(input.press(100, 150, .25));
            input.drag(new Point2D(260, 150), false);
            var frame = input.frame();
            assertEquals(corpse, frame.carried().get(0));
            assertTrue(world.corpses().isEmpty());
            assertEquals(1, world.stains().size());
            scene.render(world);
            renderer.advance(.35);
            renderer.render(frame, grip);
            assertTrue(grip.isVisible());
            assertTrue(grip.isMouseTransparent());
            var image = pane.snapshot(null, null);
            assertNotEquals(Color.web("#fff7e6"), image.getPixelReader().getColor(260, 150));
            var preview = new BufferedImage(460, 240, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 240; y++) {
                for (int x = 0; x < 460; x++) {
                    preview.setRGB(x, y, image.getPixelReader().getArgb(x, y));
                }
            }
            ImageIO.write(preview, "png", Path.of("target", "tweezers-preview.png").toFile());
            input.drag(new Point2D(390, 200), false);
            input.release();
            renderer.render(input.frame(), grip);
            assertFalse(grip.isVisible());
            assertEquals(1, frame.carried().size());
            assertTrue(input.frame().carried().isEmpty());
            assertEquals(1, world.corpses().size());
            assertEquals(390, world.corpses().get(0).x());
            assertEquals(200, world.corpses().get(0).y());
            assertEquals(corpse.id(), world.corpses().get(0).id());

            // A complete gesture between frames must still transfer the body once.
            assertTrue(input.press(390, 200, .35));
            input.drag(new Point2D(300, 80), false);
            input.release();
            assertEquals(1, world.corpses().size());
            assertEquals(300, world.corpses().get(0).x());
            assertEquals(80, world.corpses().get(0).y());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void wipingStopsAtControlsAndFoamExpiresWithoutThePointer() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var world = new GameWorld(500, 300);
            var roach = world.spawnRoach().orElseThrow();
            roach.reposition(200, 150, 0);
            var stain = world.killRoach(roach.id(), ToolId.SLIPPER, true).orElseThrow().stain().orElseThrow();
            var tools = new ToolController(new Equipment(ToolCatalogLoader.load()), world);
            var canvas = new Canvas(500, 300);
            var control = new Region();
            control.resizeRelocate(280, 130, 40, 40);
            var assets = new ToolAssets();
            var input = new ToolInput(tools, new ToolPointer(canvas, control), assets.animations());
            var renderer = new ToolRenderer(canvas, assets);
            var timeline = new GameplayTimeline(world, tools, new Random(1),
                    renderer::onCombatEvents, assets.laserSight(), renderer::onCleaningEvent);
            tools.toggle(ToolCategory.CLEANING);
            assertFalse(input.press(300, 150, 0));
            assertTrue(input.press(150, 150, 0));
            input.drag(new Point2D(240, 150), false);
            assertTrue(input.frame().active());
            input.drag(new Point2D(300, 150), false);
            assertTrue(tools.activeContinuousTool().isEmpty());
            input.drag(new Point2D(150, 150), false);
            input.release();
            timeline.advance(.01);
            assertEquals(4, stain.durability());
            assertFalse(input.isVisible());
            renderer.advance(world.gameTimeSeconds());
            renderer.render(input.frame());
            assertTrue(hasVisiblePixels(snapshot(canvas)));
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            renderer.advance(assets.animations().cleaning().particleSeconds() + .01);
            renderer.render(input.frame());
            assertFalse(hasVisiblePixels(snapshot(canvas)));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void mistStartsAtTheNozzleOnEitherSideEvenWithoutFoam() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(500, 300);
            var assets = new ToolAssets();
            var renderer = new ToolRenderer(canvas, assets);
            var hidden = new ToolFrame(null, null, false, java.util.List.of());
            for (int x : new int[]{100, 400}) {
                renderer.onCleaningEvent(new CleaningEvent(CleaningEvent.Kind.MIST, x, 150, 0));
            }
            renderer.render(hidden);
            var pixels = snapshot(canvas).getPixelReader();
            for (int x : new int[]{185, 315}) {
                assertTrue((pixels.getArgb(x, 127) >>> 24) > 0);
            }
            assertEquals(0, pixels.getArgb(100, 150));
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            renderer.advance(.10);
            renderer.render(hidden);
            var jet = snapshot(canvas).getPixelReader();
            int droplets = 0;
            for (int x = 120; x < 166; x++) {
                for (int y = 115; y < 175; y++) {
                    if ((jet.getArgb(x, y) >>> 24) > 0) {
                        droplets++;
                    }
                }
            }
            assertTrue(droplets > 80);
            // The jet dissipates before the longer-lived foam and sparkle effects.
            canvas.getGraphicsContext2D().clearRect(0, 0, 500, 300);
            renderer.advance(.75 * assets.animations().cleaning().particleSeconds());
            renderer.render(hidden);
            assertFalse(hasVisiblePixels(snapshot(canvas)));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void poweredScrubberRotatesDiskAndArcsBehindStationaryHandle() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(240, 240);
            var assets = new ToolAssets();
            var renderer = new ToolRenderer(canvas, assets);
            var frame = new ToolFrame(ToolId.ELECTRIC_SCRUBBER, new Point2D(120, 120), true, java.util.List.of());
            renderer.render(frame);
            var first = snapshot(canvas).getPixelReader();
            canvas.getGraphicsContext2D().clearRect(0, 0, 240, 240);
            renderer.advance(60 / assets.animations().cleaning().scrubDegreesPerSecond());
            renderer.render(frame);
            var second = snapshot(canvas).getPixelReader();
            int changed = 0;
            int arcs = 0;
            for (int y = 0; y < 240; y++) {
                for (int x = 0; x < 240; x++) {
                    if (first.getArgb(x, y) != second.getArgb(x, y)) {
                        double gripX = 120 + (120 - y) * Math.tan(Math.toRadians(30));
                        assertFalse(Math.abs(x - gripX) < 8 && y >= 55 && y <= 120);
                        if (Math.hypot(x - 120, y - 120) > 42) {
                            arcs++;
                        } else {
                            changed++;
                        }
                    }
                }
            }
            assertTrue(changed > 200);
            assertTrue(arcs > 100);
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
