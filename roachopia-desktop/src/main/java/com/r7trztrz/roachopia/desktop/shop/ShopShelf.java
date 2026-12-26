package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import javafx.geometry.Pos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Locale;

import static com.r7trztrz.roachopia.desktop.shop.ShopPane.*;

/**
 * Read-only shelf and equipped item overview. Locked cards never put a hidden
 * product name into the scene graph or its accessibility text.
 *
 * @author Simon Tian
 */
final class ShopShelf extends VBox {
    private final ShopAssets assets;
    private final ShopCatalog catalog;

    ShopShelf(ShopAssets assets, ShopCatalog catalog) {
        super(12);
        this.assets = assets;
        this.catalog = catalog;
        setId("shop-shelf");
    }

    void display(ShopCategory category) {
        var equipped = catalog.defaultSelection(category);
        if (equipped.isEmpty()) {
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
        for (var item : catalog.products(category)) {
            var card = card(item);
            HBox.setHgrow(card, Priority.ALWAYS);
            cards.getChildren().add(card);
        }
        var overview = overview(catalog.details(equipped.orElseThrow()));
        setVgrow(overview, Priority.ALWAYS);
        getChildren().setAll(cards, overview);
    }

    private VBox card(ShopCatalog.Product item) {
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
        var card = new VBox(3, level, image(art, 78), name, badge);
        card.setPrefWidth(0);
        card.setMinWidth(0);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().addAll("shop-card", item.status().name().toLowerCase(Locale.ROOT));
        return card;
    }

    private VBox overview(ShopCatalog.Details item) {
        var tool = item.equipped();
        var title = new HBox(8, label(tool.name(), "shop-name"), label("Lv." + tool.level(), "shop-level"));
        title.setAlignment(Pos.BASELINE_LEFT);
        var description = label(item.description(), "shop-description");
        description.setWrapText(true);
        var heading = label(ShopText.text("equippedAttributes"), "shop-heading");
        heading.setMaxWidth(Double.MAX_VALUE);
        var pane = new VBox(6, title, description, heading);
        pane.getStyleClass().add("shop-detail");
        for (var stat : item.rows()) {
            var key = label(stat.attribute().label(), "shop-description");
            key.setPrefWidth(125);
            pane.getChildren().add(new HBox(8, key, new Label(stat.current())));
        }
        var spacer = new Region();
        setVgrow(spacer, Priority.ALWAYS);
        pane.getChildren().addAll(spacer, label(ShopText.text("ownership"), "shop-description"));
        return pane;
    }
}
