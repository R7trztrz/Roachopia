package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import javafx.geometry.Pos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Locale;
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
    private ToolId selected;

    ShopShelf(ShopAssets assets, ShopCatalog catalog, Consumer<ShopCatalog.Product> submit) {
        super(12);
        this.assets = assets;
        this.catalog = catalog;
        overview = new ShopOverview(assets, catalog, submit);
        setVgrow(overview, Priority.ALWAYS);
        setId("shop-shelf");
    }

    void display(ShopCategory category, boolean resetSelection) {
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
            var card = card(item);
            card.setToggleGroup(group);
            card.setSelected(item.id() == selected);
            card.setOnAction(event -> {
                // A second click on the current item must not leave the shelf unselected.
                card.setSelected(true);
                selected = item.id();
                overview.display(item, products);
            });
            if (card.isSelected()) {
                overview.display(item, products);
            }
            HBox.setHgrow(card, Priority.ALWAYS);
            cards.getChildren().add(card);
        }
        getChildren().setAll(cards, overview);
    }

    private ToggleButton card(ShopCatalog.Product item) {
        boolean locked = item.status() == ShopCatalog.Status.LOCKED;
        var level = label("Lv." + item.level(), "shop-level");
        if (locked) {
            level.setContentDisplay(ContentDisplay.RIGHT);
            level.setGraphic(image(assets.lock(), 17));
        }
        var art = locked ? assets.silhouette(item.id()) : assets.product(item.id());
        var name = label(locked ? "???" : item.name(), "shop-name");
        var badge = switch (item.status()) {
            case OWNED, EQUIPPED -> label(item.status().label(), "shop-badge");
            default -> new Label(coins(item.price()), image(assets.coin(), 16));
        };
        badge.getStyleClass().add("shop-price");
        var content = new VBox(3, level, image(art, 78), name, badge);
        content.setAlignment(Pos.CENTER);
        content.setMouseTransparent(true);
        var card = new ToggleButton("", content);
        card.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        card.setId("shop-card-" + item.level());
        card.setAccessibleText(level.getText() + " " + name.getText() + " " + item.status().label()
                + (badge.getGraphic() == null ? "" : " " + badge.getText()));
        card.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        card.setPrefWidth(0);
        card.setMinWidth(0);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().addAll("shop-card", item.status().name().toLowerCase(Locale.ROOT));
        return card;
    }
}
