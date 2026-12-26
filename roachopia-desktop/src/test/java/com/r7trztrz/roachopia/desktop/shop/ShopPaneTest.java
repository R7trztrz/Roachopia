package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderStrokeStyle;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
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
            var shop = new ShopPane(new ShopAssets(new ToolAssets()), new ShopCatalog(catalog, dev.player()),
                    new ShopCheckout(dev.player(), tool -> {}));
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
            snapshot(shop, "shop-layout");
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

    @Test
    void browsingIsIndependentOfOwnershipAndFunds() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var tools = ToolCatalogLoader.load();
            var dev = new DeveloperProgress(tools);
            dev.reset();
            var catalog = new ShopCatalog(tools, dev.player());
            var shop = new ShopPane(new ShopAssets(new ToolAssets()), catalog,
                    new ShopCheckout(dev.player(), tool -> {}));
            new Scene(new Pane(shop), 1280, 720);
            shop.show();
            shop.applyCss();
            shop.layout();
            var equipped = card(shop, 1);
            var next = card(shop, 2);
            assertTrue(equipped.isSelected());
            next.fire();
            next.fire();
            assertTrue(next.isSelected());
            assertFalse(equipped.isSelected());
            assertTrue(equipped.getStyleClass().contains("equipped"));
            assertEquals("还差 500 金币", hint(shop));
            dev.addCoins(1250);
            shop.refresh();
            assertTrue(card(shop, 2).isSelected());
            assertEquals("购买后剩余 750 金币", hint(shop));
            assertEquals(1250, catalog.balance());
            assertEquals(3, dev.player().equipment().ownedTools().size());
            snapshot(shop, "shop-browse");
            action(shop).fire();
            assertEquals(750, catalog.balance());
            snapshot(shop, "shop-purchased");
            card(shop, 1).fire();
            action(shop).fire();
            assertEquals(750, catalog.balance());
            dev.addCoins(500);
            dev.unlockAll();
            shop.refresh();
            card(shop, 5).fire();
            assertEquals("链式电击枪", title(shop));
            assertTrue(card(shop, 1).getStyleClass().contains("equipped"));
            assertEquals(1250, catalog.balance());
            dev.reset();
            shop.refresh();
            assertTrue(card(shop, 5).isSelected());
            assertEquals("???", title(shop));
            assertEquals("需先购买 Lv.4 工具", hint(shop));
            assertFalse(card(shop, 5).getAccessibleText().contains("链式电击枪"));
            assertNull(shop.lookup(".shop-heading"));
            assertNull(shop.lookup(".usage-text"));
            assertNull(shop.lookup("#shop-attributes"));
            snapshot(shop, "shop-mystery");
            var selected = card(shop, 5);
            assertEquals(Color.web("#e4f6e8"), selected.getBackground().getFills().get(0).getFill());
            assertEquals(BorderStrokeStyle.SOLID, selected.getBorder().getStrokes().get(0).getTopStyle());
            assertEquals(BorderStrokeStyle.DASHED, card(shop, 4).getBorder().getStrokes().get(0).getTopStyle());
            card(shop, 3).fire();
            assertEquals("需先购买 Lv.2 苍蝇拍", hint(shop));
            return null;
        });
        Platform.runLater(check);
        check.get(15, TimeUnit.SECONDS);
    }

    @Test
    void tabChangesAndReopeningRestoreTheEquippedItem() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var tools = ToolCatalogLoader.load();
            var dev = new DeveloperProgress(tools);
            var shop = new ShopPane(new ShopAssets(new ToolAssets()), new ShopCatalog(tools, dev.player()),
                    new ShopCheckout(dev.player(), tool -> {}));
            new Scene(new Pane(shop), 1280, 720);
            dev.player().equipment().equip(com.r7trztrz.roachopia.core.tool.ToolId.BRUSH);
            shop.show();
            ((Button) shop.lookup("#shop-tab-cleaning")).fire();
            assertTrue(card(shop, 3).isSelected());
            card(shop, 5).fire();
            assertEquals("电动清洁器", title(shop));
            shop.hide();
            shop.show();
            assertEquals("清洁刷", title(shop));
            card(shop, 1).fire();
            ((Button) shop.lookup("#shop-tab-special")).fire();
            assertNull(shop.lookup("#shop-overview"));
            ((Button) shop.lookup("#shop-tab-cleaning")).fire();
            assertEquals("清洁刷", title(shop));
            dev.reset();
            for (var category : ShopCategory.values()) {
                if (category.slot().isEmpty()) {
                    continue;
                }
                ((Button) shop.lookup("#shop-tab-" + category.name().toLowerCase(java.util.Locale.ROOT))).fire();
                for (int level = 1; level <= 5; level++) {
                    card(shop, level).fire();
                    shop.applyCss();
                    shop.layout();
                    assertEquals(1, shop.lookupAll(".shop-card").stream()
                            .filter(node -> ((ToggleButton) node).isSelected()).count());
                    assertEquals(level > 2, shop.lookup("#shop-mystery") != null);
                    assertEquals(level > 2, title(shop).equals("???"));
                    assertTrue(shop.lookup("#shop-overview").getBoundsInParent().getMaxY()
                            <= shop.lookup("#shop-shelf").getLayoutBounds().getHeight());
                }
            }
            return null;
        });
        Platform.runLater(check);
        check.get(15, TimeUnit.SECONDS);
    }

    @Test
    void comparesAllPairsWithoutClippingAndUsesConfiguredEjectKey() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var tools = ToolCatalogLoader.load();
            var dev = new DeveloperProgress(tools);
            var settings = DesktopSettings.defaults().withBinding(InputAction.EJECT_CANISTER, "CTRL+G");
            var catalog = new ShopCatalog(tools, dev.player(), settings);
            var shop = new ShopPane(new ShopAssets(new ToolAssets()), catalog,
                    new ShopCheckout(dev.player(), tool -> {}));
            new Scene(new Pane(shop), 1280, 720);
            shop.show();
            int pairs = 0;
            for (var category : ShopCategory.values()) {
                if (category.slot().isEmpty()) {
                    continue;
                }
                var tab = (Button) shop.lookup("#shop-tab-" + category.name().toLowerCase(java.util.Locale.ROOT));
                for (var current : catalog.products(category)) {
                    dev.player().equipment().equip(current.id());
                    tab.fire();
                    for (var item : catalog.products(category)) {
                        card(shop, item.level()).fire();
                        shop.applyCss();
                        shop.layout();
                        var details = catalog.details(item.id());
                        var stats = shop.lookup("#shop-attributes");
                        var comparison = current.id() != item.id();
                        var pair = current.id() + " -> " + item.id();
                        assertEquals(comparison ? 2 : 1, stats.lookupAll(".column-title").size(), pair);
                        assertEquals(details.rows().size(), stats.lookupAll(".attribute-row").size(), pair);
                        assertEquals(details.usage(), ((Label) shop.lookup(".usage-text")).getText());
                        if (item.id() == com.r7trztrz.roachopia.core.tool.ToolId.POWER_VACUUM) {
                            assertTrue(details.usage().contains(settings.shortcut(InputAction.EJECT_CANISTER).getDisplayText()));
                        }
                        var overview = shop.lookup("#shop-overview");
                        assertTrue(overview.getBoundsInParent().getMaxY() <= 490, pair);
                        assertTrue(stats.getBoundsInParent().getMaxY()
                                <= overview.lookup("#shop-actions").getBoundsInParent().getMinY(), pair);
                        for (var node : overview.lookupAll(".label")) {
                            var label = (Label) node;
                            assertTrue(label.getWidth() + 1 >= label.prefWidth(-1), pair + " " + label.getText());
                        }
                        if (current.level() == 4 && item.level() == 5) {
                            snapshot(shop, "compare-" + category.name().toLowerCase(java.util.Locale.ROOT));
                        }
                        pairs++;
                    }
                }
            }
            assertEquals(75, pairs);
            return null;
        });
        Platform.runLater(check);
        check.get(30, TimeUnit.SECONDS);
    }

    @Test
    void checkoutUnlocksEachTierExactlyOnceAndOwnedSwitchesAreFree() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var tools = ToolCatalogLoader.load();
            var dev = new DeveloperProgress(tools);
            dev.reset();
            var catalog = new ShopCatalog(tools, dev.player());
            var notifications = new ArrayList<ToolDefinition>();
            var shop = new ShopPane(new ShopAssets(new ToolAssets()), catalog,
                    new ShopCheckout(dev.player(), notifications::add));
            new Scene(new Pane(shop), 1280, 720);
            shop.show();
            assertTrue(action(shop).isDisabled());
            card(shop, 2).fire();
            assertEquals("金币不足", action(shop).getText());
            assertTrue(action(shop).isDisabled());
            card(shop, 3).fire();
            assertEquals("尚未解锁", action(shop).getText());
            assertTrue(action(shop).isDisabled());
            dev.addCoins(330_000);
            shop.refresh();
            assertTrue(action(shop).isDisabled());
            long balance = 330_000;
            for (var category : ShopCategory.values()) {
                if (category.slot().isEmpty()) {
                    continue;
                }
                ((Button) shop.lookup("#shop-tab-" + category.name().toLowerCase(java.util.Locale.ROOT))).fire();
                for (var product : catalog.products(category)) {
                    if (product.level() == 1) {
                        continue;
                    }
                    card(shop, product.level()).fire();
                    var buy = action(shop);
                    assertFalse(buy.isDisabled());
                    assertEquals("购买并装备 · " + ShopPane.coins(product.price()), buy.getText());
                    buy.fire();
                    buy.fire();
                    balance -= product.price();
                    assertEquals(balance, catalog.balance());
                    assertEquals(ShopPane.coins(balance), ((Label) shop.lookup("#shop-balance")).getText());
                    assertEquals(product.id(), catalog.defaultSelection(category).orElseThrow());
                    assertTrue(card(shop, product.level()).isSelected());
                    assertTrue(action(shop).isDisabled());
                    assertEquals("已装备", action(shop).getText());
                    assertTrue(shop.isVisible());
                }
                card(shop, 1).fire();
                assertEquals("装备", action(shop).getText());
                action(shop).fire();
                assertEquals(balance, catalog.balance());
                assertTrue(card(shop, 1).getStyleClass().contains("equipped"));
                assertTrue(card(shop, 5).getStyleClass().contains("owned"));
            }
            assertEquals(0, balance);
            assertEquals(15, notifications.size());
            assertEquals(15, dev.player().equipment().ownedTools().size());
            return null;
        });
        Platform.runLater(check);
        check.get(20, TimeUnit.SECONDS);
    }

    private Button action(ShopPane shop) {
        return (Button) shop.lookup("#shop-action");
    }

    private ToggleButton card(ShopPane shop, int level) {
        return (ToggleButton) shop.lookup("#shop-card-" + level);
    }

    private String title(ShopPane shop) {
        return ((Label) shop.lookup("#shop-overview").lookup(".shop-name")).getText();
    }

    private String hint(ShopPane shop) {
        return ((Label) shop.lookup(".shop-hint")).getText();
    }

    private void snapshot(ShopPane shop, String name) throws Exception {
        shop.applyCss();
        shop.layout();
        var settings = new SnapshotParameters();
        settings.setFill(Color.TRANSPARENT);
        var image = shop.snapshot(settings, null);
        var output = new BufferedImage((int) image.getWidth(), (int) image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < output.getHeight(); y++) {
            for (int x = 0; x < output.getWidth(); x++) {
                output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        ImageIO.write(output, "png", Path.of("target", name + ".png").toFile());
    }
}
