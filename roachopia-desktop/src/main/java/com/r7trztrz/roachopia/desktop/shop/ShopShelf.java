package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.EnumMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static com.r7trztrz.roachopia.desktop.shop.ShopPane.*;

/**
 * Browsing is independent of equipped and owned tools. Locked cards never put a hidden
 * product name into the scene graph or its accessibility text.
 *
 * @author Simon Tian
 */
final class ShopShelf extends VBox {
    private final ShopAssets assets;
    private final ShopCatalog catalog;
    private final ShopOverview overview;
    private final EnumMap<ToolId, ShopCard> visibleCards = new EnumMap<>(ToolId.class);
    private final ShopMotion motion;
    private ToolId selected;

    ShopShelf(ShopAssets assets, ShopCatalog catalog, BooleanSupplier animated, Consumer<ShopCatalog.Product> submit) {
        super(12);
        this.assets = assets;
        this.catalog = catalog;
        motion = new ShopMotion(assets.animations(), animated);
        overview = new ShopOverview(assets, catalog, submit);
        setVgrow(overview, Priority.ALWAYS);
        setId("shop-shelf");
    }

    void display(ShopCategory category, boolean resetSelection) {
        motion.clear();
        visibleCards.clear();
        var products = catalog.products(category);
        if (products.isEmpty()) {
            selected = null;
            var info = new VBox(12, image(assets.host(), 126), label(category.title(), "shop-company"),
                    label(ShopText.text("comingSoon"), "shop-title"),
                    label(ShopText.label("preview", category), "shop-description"),
                    label(ShopText.label("quote", category), "shop-quote"));
            info.setAlignment(Pos.CENTER);
            info.getStyleClass().add("shop-detail");
            setVgrow(info, Priority.ALWAYS);
            getChildren().setAll(info);
            return;
        }
        var cards = new HBox(9);
        cards.setId("shop-cards");
        if (resetSelection || selected == null || selected.category() != products.get(0).id().category()) {
            selected = catalog.defaultSelection(category).orElseThrow();
        }
        var group = new ToggleGroup();
        for (var item : products) {
            var card = new ShopCard(item, assets, motion);
            visibleCards.put(item.id(), card);
            card.setToggleGroup(group);
            card.setSelected(item.id() == selected);
            card.setOnAction(event -> {
                // A second click on the current item must not leave the shelf unselected.
                card.setSelected(true);
                if (selected == item.id()) {
                    return;
                }
                selected = item.id();
                overview.display(item, products);
                motion.fade(overview, false);
            });
            if (card.isSelected()) {
                overview.display(item, products);
            }
            HBox.setHgrow(card, Priority.ALWAYS);
            cards.getChildren().add(card);
        }
        getChildren().setAll(cards, overview);
    }

    void fadeIn() {
        motion.fade(this, true);
    }

    void stop() {
        motion.clear();
    }

    void celebrate(ShopCatalog.Product product, ToolId unlocked) {
        visibleCards.get(product.id()).celebrate(motion, assets, product.status() == ShopCatalog.Status.AVAILABLE);
        if (unlocked != null) {
            visibleCards.get(unlocked).reveal(motion, assets);
        }
    }
}
