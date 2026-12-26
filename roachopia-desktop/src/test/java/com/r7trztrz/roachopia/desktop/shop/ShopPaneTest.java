package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the production shop layout independently of the physical monitor size.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class ShopPaneTest {
    @Test
    void fitsSmallScreensAndRefreshesTheActualPlayer() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var catalog = ToolCatalogLoader.load();
            var dev = new DeveloperProgress(catalog);
            dev.reset();
            var shop = new ShopPane(new ShopAssets(new ToolAssets()), new ShopCatalog(catalog, dev.player()));
            var parent = new Pane(shop);
            new Scene(parent, 1280, 720);
            shop.show();
            shop.fit(1280, 720);
            parent.applyCss();
            shop.layout();
            assertFalse(shop.isManaged());
            assertEquals(900, shop.getWidth());
            assertEquals(560, shop.getHeight());
            assertEquals(1, shop.getScaleX());
            assertEquals(6, shop.lookupAll(".shop-tab").size());
            assertEquals(5, shop.lookupAll(".shop-card").size());
            assertEquals(3, shop.lookupAll(".locked").size());
            assertFalse(shop.lookupAll(".label").stream().anyMatch(node ->
                    ((Label) node).getText().contains("电蚊拍")));
            snapshot(shop);
            dev.addCoins(1250);
            shop.refresh();
            assertEquals("1,250", ((Label) shop.lookup("#shop-balance")).getText());
            for (var category : ShopCategory.values()) {
                var tab = (Button) shop.lookup("#shop-tab-" + category.name().toLowerCase(java.util.Locale.ROOT));
                tab.fire();
                shop.applyCss();
                shop.layout();
                assertEquals(category.slot().isPresent() ? 5 : 0, shop.lookupAll(".shop-card").size());
                assertEquals(category.slot().isEmpty(), shop.lookupAll(".label").stream()
                        .anyMatch(node -> "敬请期待".equals(((Label) node).getText())));
            }
            shop.fit(640, 360);
            var bounds = shop.localToParent(shop.getLayoutBounds());
            assertEquals(shop.getScaleX(), shop.getScaleY());
            assertTrue(bounds.getMinX() >= 0 && bounds.getMaxX() <= 640);
            assertTrue(bounds.getMinY() >= 0 && bounds.getMaxY() <= 360);
            shop.fit(1920, 1080);
            assertEquals(1, shop.getScaleX());
            return null;
        });
        Platform.runLater(check);
        check.get(15, TimeUnit.SECONDS);
    }

    private void snapshot(ShopPane shop) throws Exception {
        var settings = new SnapshotParameters();
        settings.setFill(Color.TRANSPARENT);
        var image = shop.snapshot(settings, null);
        var output = new BufferedImage((int) image.getWidth(), (int) image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < output.getHeight(); y++) {
            for (int x = 0; x < output.getWidth(); x++) {
                output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        ImageIO.write(output, "png", Path.of("target", "shop-layout.png").toFile());
    }
}
