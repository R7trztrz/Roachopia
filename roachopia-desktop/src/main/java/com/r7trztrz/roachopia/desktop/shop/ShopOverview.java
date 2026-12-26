package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;

import static com.r7trztrz.roachopia.desktop.shop.ShopPane.*;

/**
 * Displays the selected product. A locked selection never requests its description
 * or attributes, and may only name a prerequisite that is already visible.
 *
 * @author Simon Tian
 */
final class ShopOverview extends VBox {
    private final ShopAssets assets;
    private final ShopCatalog catalog;

    ShopOverview(ShopAssets assets, ShopCatalog catalog) {
        super(6);
        this.assets = assets;
        this.catalog = catalog;
        setId("shop-overview");
        getStyleClass().add("shop-detail");
    }

    void display(ShopCatalog.Product product, List<ShopCatalog.Product> products) {
        getChildren().clear();
        if (product.status() == ShopCatalog.Status.LOCKED) {
            var required = product.requiredTool().orElseThrow();
            var previous = products.stream().filter(item -> item.id() == required).findFirst().orElseThrow();
            mystery(product, previous);
            return;
        }

        var details = catalog.details(product.id());
        var description = label(details.description(), "shop-description");
        description.setWrapText(true);
        boolean equipped = product.status() == ShopCatalog.Status.EQUIPPED;
        var heading = label(ShopText.text(equipped ? "equippedAttributes" : "selectedAttributes"), "shop-heading");
        heading.setMaxWidth(Double.MAX_VALUE);
        getChildren().addAll(title(product.name(), product.level()), description, heading);
        for (var stat : details.rows()) {
            if (!stat.selected().equals(ShopText.text("absent"))) {
                var key = label(stat.attribute().label(), "shop-description");
                key.setPrefWidth(125);
                getChildren().add(new HBox(8, key, new Label(stat.selected())));
            }
        }
        var spacer = new Region();
        setVgrow(spacer, Priority.ALWAYS);
        String hint = switch (product.status()) {
            case EQUIPPED, OWNED -> ShopText.text("ownership");
            case AVAILABLE -> ShopText.format("remaining", coins(catalog.balance() - product.price()));
            case INSUFFICIENT_FUNDS -> ShopText.format("shortfall", coins(product.shortfall()));
            case LOCKED -> throw new IllegalStateException("Locked products have no public attributes");
        };
        getChildren().addAll(spacer, label(hint, "shop-hint"));
    }

    private void mystery(ShopCatalog.Product product, ShopCatalog.Product previous) {
        var quote = label(ShopText.label("mystery", product.id()), "shop-quote");
        quote.setWrapText(true);
        var words = new VBox(12, title("???", product.level()), quote,
                label(ShopText.text("host"), "shop-description"));
        words.setAlignment(Pos.CENTER_LEFT);
        var teaser = new HBox(26, image(assets.silhouette(product.id()), 130), words);
        teaser.setAlignment(Pos.CENTER_LEFT);
        teaser.setId("shop-mystery");
        setVgrow(teaser, Priority.ALWAYS);
        String condition = previous.status() == ShopCatalog.Status.LOCKED
                ? ShopText.format("requireLevel", previous.level())
                : ShopText.format("requireTool", previous.level(), previous.name());
        getChildren().addAll(teaser, label(condition, "shop-hint"));
    }

    private HBox title(String name, int level) {
        var title = new HBox(8, label(name, "shop-name"), label("Lv." + level, "shop-level"));
        title.setAlignment(Pos.BASELINE_LEFT);
        return title;
    }
}
