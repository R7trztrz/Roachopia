package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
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
    @Test
    void shopFollowsToolbarAndCarriedBodiesSurviveCrossingControls(@TempDir Path root) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var canvas = new Canvas(900, 600);
            var assets = new ToolAssets();
            var equipment = new Equipment(ToolCatalogLoader.load());
            var world = new GameWorld(900, 600);
            var tools = new ToolController(equipment, world);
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
            input.update(moved, false);
            assertEquals(PointerZone.SHOP, input.zone());
            assertEquals(id, tools.carriedCorpses().get(0).id());
            assertTrue(world.corpses().isEmpty());
            input.update(null, false);
            assertTrue(tools.carriedCorpses().isEmpty());
            assertEquals(id, world.corpses().get(0).id());
            ((Button) bar.lookup("#toolbar-fold")).fire();
            pane.layout();
            assertEquals(PointerZone.PLAYFIELD, pointer.zoneAt(moved));
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
