package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.Wallet;
import com.r7trztrz.roachopia.core.entity.DustCanister;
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
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks real toolbar geometry and cargo handoff without moving the desktop cursor.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class PointerZoneTest {
    private static void savePreview(Pane pane, String name) throws Exception {
        var pixels = pane.snapshot(null, null).getPixelReader();
        var preview = new BufferedImage((int) pane.getWidth(), (int) pane.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < preview.getHeight(); y++) {
            for (int x = 0; x < preview.getWidth(); x++) {
                preview.setRGB(x, y, pixels.getArgb(x, y));
            }
        }
        ImageIO.write(preview, "png", Path.of("target", name).toFile());
    }

    @Test
    void launchAtTheTopEdgeArcsIntoView() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var assets = new ToolAssets();
            var canvas = new Canvas(200, 200);
            var cans = new CanisterRenderer(canvas, assets);
            var world = new GameWorld(200, 200);
            var target = world.spawnRoach().orElseThrow();
            world.killRoach(target.id(), ToolId.INSECTICIDE, false).orElseThrow();
            world.update(.25);
            var body = world.collectCorpse(target.id()).orElseThrow();
            world.addCanister(DustCanister.eject(4, 4, List.of(body), world.gameTimeSeconds()));
            world.update(.36 * assets.animations().vacuum().ejectSeconds());
            cans.render(world, null);
            var snapshot = new javafx.scene.SnapshotParameters();
            snapshot.setFill(javafx.scene.paint.Color.TRANSPARENT);
            var pixels = canvas.snapshot(snapshot, null).getPixelReader();
            assertEquals(0, pixels.getArgb(4, 4) >>> 24);
            assertTrue((pixels.getArgb(24, 52) >>> 24) > 0);
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void ejectionFollowsTheWorldClockAndSettlesBeforeDragging() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            for (var id : new ToolId[]{ToolId.TONGS, ToolId.SCOOP, ToolId.HAND_VACUUM, ToolId.POWER_VACUUM}) {
                assertTrue(equipment.unlock(id));
            }
            var canvas = new Canvas(200, 200);
            var pane = new Pane(canvas);
            new Scene(pane, 200, 200);
            var world = new GameWorld(200, 200);
            var tools = new ToolController(equipment, world);
            tools.toggle(ToolCategory.COLLECTION);
            var input = new ToolInput(tools, new ToolPointer(canvas), assets.animations());
            var cans = new CanisterRenderer(canvas, assets);
            var sprites = new ToolRenderer(canvas, assets);
            var timeline = new GameplayTimeline(world, tools, new Random(3),
                    sprites::onCombatEvents, assets.laserSight(), sprites::onCleaningEvent);
            var target = world.spawnRoach().orElseThrow();
            target.reposition(85, 130, 0);
            world.killRoach(target.id(), ToolId.INSECTICIDE, false).orElseThrow();
            timeline.advance(1.25);
            var point = new Point2D(85, 130);
            input.update(point, false);
            assertTrue(input.press(85, 130, world.gameTimeSeconds()));
            input.release();
            assertTrue(tools.ejectCanister());
            var can = world.canisters().get(0);
            double duration = assets.animations().vacuum().ejectSeconds();
            double[] phases = {.12, .38, .72, .86, 1.01};
            var strip = new BufferedImage(200 * phases.length, 200, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < phases.length; i++) {
                double age = phases[i] * duration;
                timeline.advance(age - can.ageSeconds(world.gameTimeSeconds()));
                canvas.getGraphicsContext2D().clearRect(0, 0, 200, 200);
                cans.render(world, null);
                sprites.advance(world.gameTimeSeconds());
                sprites.render(input.frame());
                var pixels = pane.snapshot(null, null).getPixelReader();
                for (int y = 0; y < 200; y++) {
                    for (int x = 0; x < 200; x++) {
                        strip.setRGB(200 * i + x, y, pixels.getArgb(x, y));
                    }
                }
                assertEquals(age, can.ageSeconds(world.gameTimeSeconds()), 1e-9);
                assertEquals(85, can.x());
                assertEquals(130, can.y());
                if (i == 1) {
                    assertFalse(tools.beginCanisterDrag(85, 130, 23, 29, duration));
                }
            }
            ImageIO.write(strip, "png", Path.of("target", "canister-ejection.png").toFile());
            tools.putAway();
            assertTrue(input.press(85, 130, world.gameTimeSeconds()));
            assertTrue(tools.draggingCanister());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void canisterDragAndVacuumHandoffSettleSeparateLoads(@TempDir Path root) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(520, 300);
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            var world = new GameWorld(520, 300);
            var wallet = new Wallet();
            var renderer = new GameRenderer(canvas, new RoachAssets());
            var vacuum = new VacuumEffects(canvas, renderer, assets.animations().vacuum());
            var cans = new CanisterRenderer(canvas, assets);
            var tools = new ToolController(equipment, world, wallet, vacuum::add);
            for (var id : new ToolId[]{ToolId.TONGS, ToolId.SCOOP, ToolId.HAND_VACUUM, ToolId.POWER_VACUUM}) {
                assertTrue(equipment.unlock(id));
            }
            tools.toggle(ToolCategory.COLLECTION);
            var bar = new FloatingToolbar(assets, equipment, new SettingsStore(root, false),
                    tools::toggle, tools::putAway);
            var pane = new Pane(canvas, bar, cans);
            new Scene(pane, 520, 300);
            pane.applyCss();
            pane.layout();
            bar.relocate(70, 205);
            var input = new ToolInput(tools, new ToolPointer(canvas, bar), assets.animations());
            var sprites = new ToolRenderer(canvas, assets);
            var timeline = new GameplayTimeline(world, tools, new Random(1),
                    sprites::onCombatEvents, assets.laserSight(), sprites::onCleaningEvent);
            for (int i = 0; i < 29; i++) {
                var target = world.spawnRoach().orElseThrow();
                target.reposition(105, 115, 0);
                world.killRoach(target.id(), ToolId.INSECTICIDE, false).orElseThrow();
            }
            timeline.advance(.25);
            input.update(new Point2D(105, 115), false);
            assertTrue(input.press(105, 115, .25));
            timeline.advance(1.76);
            assertEquals(20, world.canisters().get(0).count());
            assertEquals(6, input.frame().vacuumLoad());
            assertEquals(20, input.frame().vacuumCapacity());
            input.release();
            input.update(new Point2D(220, 115), false);
            assertTrue(tools.ejectCanister());
            assertEquals(6, world.canisters().get(1).count());
            // Restart beside the ejected canister, still inside the vacuum's pickup radius.
            input.update(new Point2D(60, 115), false);
            assertTrue(input.press(60, 115, world.gameTimeSeconds()));
            timeline.advance(.45);
            input.release();
            input.update(new Point2D(345, 115), false);
            assertEquals(3, input.frame().vacuumLoad());
            assertEquals(0, wallet.balance());

            vacuum.advance(world.gameTimeSeconds());
            sprites.advance(world.gameTimeSeconds());
            renderer.render(world);
            cans.render(world, null);
            vacuum.render(input.frame());
            sprites.render(input.frame());
            savePreview(pane, "power-vacuum-preview.png");
            var shop = (Button) bar.lookup("#toolbar-shop");
            var center = shop.localToScene(shop.getWidth() / 2, shop.getHeight() / 2);
            var overBar = bar.localToScene(155, 40);
            // The jar wins over the loaded vacuum and travels above the toolbar.
            assertTrue(input.press(105, 115, world.gameTimeSeconds()));
            input.drag(overBar, false);
            assertEquals(PointerZone.TOOLBAR, input.zone());
            assertNull(input.frame().followingTool());
            renderer.render(world);
            cans.render(world, tools.canisterDrag().orElseThrow());
            assertTrue(cans.isVisible());
            assertEquals(overBar.getX(), cans.getLayoutX());
            assertEquals(overBar.getY(), cans.getLayoutY());
            savePreview(pane, "canister-drag-preview.png");
            input.drag(center, false);
            input.update(center, false);
            input.release();
            assertEquals(100, wallet.balance());
            assertEquals(1, world.canisters().size());
            assertEquals(3, tools.vacuumLoad(ToolId.POWER_VACUUM).size());
            input.update(new Point2D(345, 115), false);
            input.update(center, false);
            assertEquals(115, wallet.balance());
            assertTrue(tools.vacuumLoad(ToolId.POWER_VACUUM).isEmpty());

            tools.putAway();
            assertTrue(input.press(220, 115, world.gameTimeSeconds()));
            input.drag(overBar, false);
            input.release();
            assertEquals(115, world.canisters().get(0).y());
            assertTrue(input.press(220, 115, world.gameTimeSeconds()));
            input.drag(new Point2D(125, 105), false);
            input.release();
            assertTrue(input.press(125, 105, world.gameTimeSeconds()));
            // One long segment crosses the entire shop between pointer events.
            input.drag(new Point2D(center.getX() + 35, center.getY() + 15), false);
            input.release();
            assertEquals(145, wallet.balance());
            assertTrue(world.canisters().isEmpty());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void handheldVacuumSellsInternalLoadAfterRelease(@TempDir Path root) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(460, 310);
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            var world = new GameWorld(460, 310);
            var wallet = new Wallet();
            var renderer = new GameRenderer(canvas, new RoachAssets());
            var vacuum = new VacuumEffects(canvas, renderer, assets.animations().vacuum());
            var tools = new ToolController(equipment, world, wallet, vacuum::add);
            assertTrue(equipment.unlock(ToolId.TONGS));
            assertTrue(equipment.unlock(ToolId.SCOOP));
            assertTrue(equipment.unlock(ToolId.HAND_VACUUM));
            tools.toggle(ToolCategory.COLLECTION);
            var bar = new FloatingToolbar(assets, equipment, new SettingsStore(root, false),
                    tools::toggle, tools::putAway);
            var pane = new Pane(canvas, bar);
            new Scene(pane, 460, 310);
            pane.applyCss();
            pane.layout();
            bar.relocate(40, 220);
            var input = new ToolInput(tools, new ToolPointer(canvas, bar), assets.animations());
            var sprites = new ToolRenderer(canvas, assets);
            var timeline = new GameplayTimeline(world, tools, new Random(1),
                    sprites::onCombatEvents, assets.laserSight(), sprites::onCleaningEvent);
            var point = new Point2D(210, 115);
            for (int i = 0; i < 11; i++) {
                var target = world.spawnRoach().orElseThrow();
                double angle = i * 2 * Math.PI / 11;
                target.reposition(210 + 72 * Math.cos(angle), 115 + 72 * Math.sin(angle), i * 30);
                world.killRoach(target.id(), ToolId.INSECTICIDE, false).orElseThrow();
            }
            timeline.advance(.25);
            input.update(point, false);
            assertTrue(input.press(210, 115, .25));
            var preview = new BufferedImage(920, 310, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < 2; i++) {
                input.update(point, false);
                assertTrue(input.frame().active());
                timeline.advance(i == 0 ? .59 : .8);
                vacuum.advance(world.gameTimeSeconds());
                sprites.advance(world.gameTimeSeconds());
                var frame = input.frame();
                assertEquals(i == 0 ? 5 : 10, frame.vacuumLoad());
                assertEquals(10, frame.vacuumCapacity());
                renderer.render(world);
                vacuum.render(frame);
                sprites.render(frame);
                var pixels = pane.snapshot(null, null).getPixelReader();
                for (int y = 0; y < 310; y++) {
                    for (int x = 0; x < 460; x++) {
                        preview.setRGB(i * 460 + x, y, pixels.getArgb(x, y));
                    }
                }
            }
            ImageIO.write(preview, "png", Path.of("target", "vacuum-preview.png").toFile());
            input.release();
            assertEquals(1, world.corpses().size());
            assertEquals(10, input.frame().vacuumLoad());
            assertEquals(0, wallet.balance());
            var shop = (Button) bar.lookup("#toolbar-shop");
            var center = shop.localToScene(shop.getWidth() / 2, shop.getHeight() / 2);
            input.update(center, false);
            input.update(center, false);
            assertEquals(50, wallet.balance());
            assertTrue(tools.vacuumLoad(ToolId.HAND_VACUUM).isEmpty());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void scoopSweepsBetweenFramesAndSellsFiveWithoutPickingUpTheSixth(@TempDir Path root) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(700, 340);
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            var world = new GameWorld(700, 340);
            var wallet = new Wallet();
            var tools = new ToolController(equipment, world, wallet);
            assertTrue(equipment.unlock(ToolId.TONGS));
            assertTrue(equipment.unlock(ToolId.SCOOP));
            tools.toggle(ToolCategory.COLLECTION);
            var bar = new FloatingToolbar(assets, equipment, new SettingsStore(root, false),
                    tools::toggle, tools::putAway);
            var renderer = new GameRenderer(canvas, new RoachAssets());
            var carry = new CarryView(assets, renderer);
            var pane = new Pane(canvas, bar, carry);
            new Scene(pane, 700, 340);
            pane.applyCss();
            pane.layout();
            bar.relocate(150, 240);
            var input = new ToolInput(tools, new ToolPointer(canvas, bar), assets.animations());
            var sprites = new ToolRenderer(canvas, assets);
            for (int i = 0; i < 6; i++) {
                var target = world.spawnRoach().orElseThrow();
                target.reposition(110 + 95 * i, 100, 45 + 36 * i);
                world.killRoach(target.id(), i % 2 == 0 ? ToolId.SLIPPER : ToolId.CHAIN_STUN_GUN,
                        i % 2 == 0).orElseThrow();
            }
            world.update(.25);
            assertTrue(input.press(45, 100, .25));
            assertTrue(tools.carriedCorpses().isEmpty());
            input.drag(new Point2D(655, 100), false);
            input.drag(new Point2D(365, 190), false);
            assertEquals(5, input.frame().carried().size());
            assertEquals(1, world.corpses().size());
            assertEquals(585, world.corpses().get(0).x());
            renderer.render(world);
            sprites.advance(.4);
            sprites.render(input.frame(), carry);
            assertTrue(carry.isVisible());
            var tray = assertInstanceOf(javafx.scene.Group.class, carry.getChildren().get(1));
            var cargo = assertInstanceOf(javafx.scene.Group.class, tray.getChildren().get(1));
            assertEquals(5, cargo.getChildren().size());
            var lip = assertInstanceOf(javafx.scene.image.ImageView.class, tray.getChildren().get(2));
            assertSame(assets.foreground(ToolId.SCOOP).orElseThrow(), lip.getImage());
            var snapshot = pane.snapshot(null, null);
            var preview = new BufferedImage(700, 340, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 340; y++) {
                for (int x = 0; x < 700; x++) {
                    preview.setRGB(x, y, snapshot.getPixelReader().getArgb(x, y));
                }
            }
            ImageIO.write(preview, "png", Path.of("target", "scoop-preview.png").toFile());
            var shop = (Button) bar.lookup("#toolbar-shop");
            input.drag(shop.localToScene(shop.getWidth() / 2, shop.getHeight() / 2), false);
            assertEquals(25, wallet.balance());
            input.release();
            assertEquals(25, wallet.balance());
            assertEquals(1, world.corpses().size());
            assertEquals(3, world.stains().size());
            assertTrue(input.press(585, 100, .4));
            sprites.render(input.frame(), carry);
            assertEquals(1, cargo.getChildren().stream().filter(javafx.scene.Node::isVisible).count());
            input.drag(new Point2D(500, 170), false);
            input.release();
            assertEquals(500, world.corpses().get(0).x());
            assertEquals(170, world.corpses().get(0).y());

            // A single fast drag crosses the whole bar and shop, with both endpoints outside it.
            var hidden = world.spawnRoach().orElseThrow();
            hidden.reposition(280, 280, 0);
            world.killRoach(hidden.id(), ToolId.SLIPPER, true).orElseThrow();
            var source = world.spawnRoach().orElseThrow();
            source.reposition(65, 280, 0);
            world.killRoach(source.id(), ToolId.SLIPPER, true).orElseThrow();
            world.update(.25);
            assertTrue(input.press(65, 280, .50));
            input.drag(new Point2D(665, 280), false);
            input.release();
            assertEquals(30, wallet.balance());
            assertEquals(2, world.corpses().size());
            assertTrue(world.corpses().stream().anyMatch(body -> body.id().equals(hidden.id())));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void tongsCarryTwoBodiesAcrossTheToolbarAndSellOnce(@TempDir Path root) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(600, 300);
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            var world = new GameWorld(600, 300);
            var wallet = new Wallet();
            var tools = new ToolController(equipment, world, wallet);
            assertTrue(equipment.unlock(ToolId.TONGS));
            tools.toggle(ToolCategory.COLLECTION);
            var bar = new FloatingToolbar(assets, equipment, new SettingsStore(root, false),
                    tools::toggle, tools::putAway);
            var renderer = new GameRenderer(canvas, new RoachAssets());
            var grip = new CarryView(assets, renderer);
            var jaws = assertInstanceOf(GrabView.class, grip.getChildren().get(0));
            var pane = new Pane(canvas, bar, grip);
            new Scene(pane, 600, 300);
            pane.applyCss();
            pane.layout();
            bar.relocate(130, 205);
            var input = new ToolInput(tools, new ToolPointer(canvas, bar), assets.animations());
            var sprites = new ToolRenderer(canvas, assets);
            for (int i = 0; i < 2; i++) {
                var target = world.spawnRoach().orElseThrow();
                target.reposition(100 + 30 * i, 125, 25);
                world.killRoach(target.id(), i == 0 ? ToolId.CHAIN_STUN_GUN : ToolId.SLIPPER, i == 1);
            }
            world.update(.25);
            assertTrue(input.press(100, 125, .25));
            input.drag(new Point2D(310, 140), false);
            assertEquals(2, input.frame().carried().size());
            assertTrue(world.corpses().isEmpty());
            renderer.render(world);
            sprites.advance(.35);
            sprites.render(input.frame(), grip);
            assertTrue(grip.isVisible());
            var snapshot = pane.snapshot(null, null);
            var preview = new BufferedImage(600, 300, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 300; y++) {
                for (int x = 0; x < 600; x++) {
                    preview.setRGB(x, y, snapshot.getPixelReader().getArgb(x, y));
                }
            }
            ImageIO.write(preview, "png", Path.of("target", "tongs-preview.png").toFile());
            var slot = (Button) bar.lookup("#toolbar-combat");
            input.drag(slot.localToScene(slot.getWidth() / 2, slot.getHeight() / 2), false);
            assertEquals(2, tools.carriedCorpses().size());
            var shop = (Button) bar.lookup("#toolbar-shop");
            var point = shop.localToScene(shop.getWidth() / 2, shop.getHeight() / 2);
            input.drag(point, false);
            assertEquals(10, wallet.balance());
            input.update(point, false);
            input.release();
            sprites.render(input.frame(), grip);
            assertFalse(grip.isVisible());
            assertEquals(10, wallet.balance());
            assertTrue(tools.carriedCorpses().isEmpty());
            assertTrue(world.corpses().isEmpty());
            assertEquals(1, world.stains().size());

            // Reuse the same foreground across full, empty and single-body gestures.
            assertTrue(input.press(300, 150, .35));
            sprites.render(input.frame(), grip);
            assertEquals(2, jaws.getChildren().stream().filter(javafx.scene.Node::isVisible).count());
            input.release();
            assertTrue(equipment.equip(ToolId.TWEEZERS));
            var last = world.spawnRoach().orElseThrow();
            last.reposition(300, 150, 0);
            world.killRoach(last.id(), ToolId.SLIPPER, true).orElseThrow();
            world.update(.25);
            assertTrue(input.press(300, 150, .50));
            sprites.render(input.frame(), grip);
            assertEquals(3, jaws.getChildren().stream().filter(javafx.scene.Node::isVisible).count());
            input.release();
            assertTrue(equipment.equip(ToolId.TONGS));
            assertTrue(input.press(300, 150, .50));
            sprites.render(input.frame(), grip);
            assertEquals(3, jaws.getChildren().stream().filter(javafx.scene.Node::isVisible).count());
            input.release();
            assertEquals(1, world.corpses().size());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    @Test
    void shopFollowsToolbarAndCarriedBodiesSurviveCrossingControls(@TempDir Path root) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(900, 600);
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            var world = new GameWorld(900, 600);
            var wallet = new Wallet();
            var tools = new ToolController(equipment, world, wallet);
            var bar = new FloatingToolbar(assets, equipment, new SettingsStore(root, false),
                    tools::toggle, tools::putAway);
            var close = new Region();
            close.setPrefSize(30, 30);
            close.relocate(850, 10);
            var pane = new Pane(canvas, bar, close);
            new Scene(pane, 900, 600);
            pane.applyCss();
            pane.layout();
            bar.relocate(100, 200);
            var pointer = new ToolPointer(canvas, bar, close);
            var input = new ToolInput(tools, pointer, assets.animations());
            var shop = (Button) bar.lookup("#toolbar-shop");
            var slot = (Button) bar.lookup("#toolbar-combat");
            var center = shop.localToScene(shop.getWidth() / 2, shop.getHeight() / 2);
            assertEquals(PointerZone.SHOP, pointer.zoneAt(center));
            assertEquals(PointerZone.CONTROL, pointer.zoneAt(new Point2D(865, 20)));
            assertEquals(PointerZone.OUTSIDE, pointer.zoneAt(null));
            assertEquals(PointerZone.OUTSIDE, pointer.zoneAt(new Point2D(900, 200)));
            bar.relocate(100, 400);
            assertEquals(PointerZone.PLAYFIELD, pointer.zoneAt(center));
            var moved = center.add(0, 200);
            assertEquals(PointerZone.SHOP, pointer.zoneAt(moved));
            close.relocate(moved.getX() - 15, moved.getY() - 15);
            assertEquals(PointerZone.CONTROL, pointer.zoneAt(moved));
            close.relocate(850, 10);
            tools.toggle(ToolCategory.COMBAT);
            assertFalse(input.press(moved.getX(), moved.getY(), 0));
            assertTrue(tools.pollReadyAction().isEmpty());

            var target = world.spawnRoach().orElseThrow();
            target.reposition(100, 100, 0);
            var id = target.id();
            world.killRoach(id, ToolId.SLIPPER, true).orElseThrow();
            world.update(.25);
            tools.toggle(ToolCategory.COLLECTION);
            assertTrue(input.press(100, 100, world.gameTimeSeconds()));
            assertEquals(id, input.frame().carried().get(0).id());
            input.update(slot.localToScene(slot.getWidth() / 2, slot.getHeight() / 2), false);
            assertEquals(PointerZone.TOOLBAR, input.zone());
            assertTrue(input.isVisible());
            assertEquals(id, tools.carriedCorpses().get(0).id());
            assertEquals(0, wallet.balance());
            input.update(null, false);
            assertTrue(tools.carriedCorpses().isEmpty());
            assertEquals(id, world.corpses().get(0).id());
            assertEquals(0, wallet.balance());

            // Move the bar away from the dropped body before grabbing it again.
            bar.relocate(100, 200);
            var dropped = world.corpses().get(0);
            assertTrue(input.press(dropped.x(), dropped.y(), .25));
            input.drag(center, false);
            assertEquals(PointerZone.SHOP, input.zone());
            assertEquals(5, wallet.balance());
            assertTrue(tools.carriedCorpses().isEmpty());
            assertTrue(tools.activeContinuousTool().isEmpty());
            assertTrue(world.corpses().isEmpty());
            assertEquals(1, world.stains().size());
            input.update(center, false);
            input.release();
            input.update(Point2D.ZERO, false);
            input.update(center, false);
            assertEquals(5, wallet.balance());
            assertTrue(world.corpses().isEmpty());
            assertFalse(input.press(center.getX(), center.getY(), .25));

            bar.updateProceeds(wallet.balance(), .25);
            var receipt = (Label) shop.lookup("#shop-proceeds");
            assertEquals("+5", receipt.getText());
            assertTrue(receipt.isVisible());
            pane.layout();
            assertEquals(PointerZone.SHOP, pointer.zoneAt(center));
            bar.updateProceeds(wallet.balance(), 1.1);
            assertFalse(receipt.isVisible());

            // The next sale comes from a frame sample instead of a drag callback.
            var next = world.spawnRoach().orElseThrow();
            next.reposition(100, 100, 0);
            world.killRoach(next.id(), ToolId.SLIPPER, true).orElseThrow();
            world.update(1);
            assertTrue(input.press(100, 100, world.gameTimeSeconds()));
            input.update(center, false);
            assertEquals(10, wallet.balance());
            bar.updateProceeds(wallet.balance(), world.gameTimeSeconds());
            assertTrue(receipt.isVisible());
            assertEquals("+5", receipt.getText());
            input.release();
            assertTrue(world.corpses().isEmpty());
            bar.relocate(100, 400);
            ((Button) bar.lookup("#toolbar-fold")).fire();
            pane.layout();
            assertEquals(PointerZone.PLAYFIELD, pointer.zoneAt(moved));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
