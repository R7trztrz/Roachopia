package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.SaleResult;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.canvas.Canvas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the shared surface without a desktop stage or the optional preview module.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class GameSessionTest {
    @Test
    void redrawsAndSandboxCreditsCannotSimulateSalesOrAdvanceTime() throws Exception {
        var task = new FutureTask<Void>(() -> {
            var sandbox = new DeveloperProgress(ToolCatalogLoader.load());
            var player = sandbox.player();
            assertTrue(player.equipment().equip(ToolId.HAND_VACUUM));
            var world = new GameWorld(480, 300);
            var canvas = new Canvas(480, 300);
            var assets = new ToolAssets();
            var session = new GameSession(world, player, canvas, new GameRenderer(canvas, new RoachAssets()),
                    assets, assets.animations(), new Random(2));
            var receipts = new ArrayList<SaleResult>();
            session.tools.onSale(receipts::add);
            sandbox.addCoins(1000);
            for (int i = 0; i < 2; i++) {
                var target = world.spawnRoach().orElseThrow();
                target.reposition(220, 150, 0);
                world.killRoach(target.id(), ToolId.INSECTICIDE, false).orElseThrow();
            }
            var point = new Point2D(220, 150);
            session.tools.toggle(ToolCategory.COLLECTION);
            session.advance(.25, point, false);
            assertTrue(session.input.press(220, 150, .25));
            session.advance(0, point, false);
            for (int i = 0; i < 10; i++) {
                session.render(i % 2 == 0, null);
            }
            assertEquals(.25, world.gameTimeSeconds());
            assertEquals(1, world.corpses().size());
            assertTrue(receipts.isEmpty());
            session.clearDesktop();
            assertTrue(world.corpses().isEmpty());
            assertTrue(session.tools.selectedTool().isEmpty());
            session.tools.toggle(ToolCategory.COLLECTION);
            assertTrue(session.tools.sellVacuum());
            assertFalse(session.tools.sellVacuum());
            assertEquals(List.of(new SaleResult(1, 5, SaleResult.Source.VACUUM)), receipts);
            assertEquals(1005, player.wallet().balance());
            return null;
        });
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
