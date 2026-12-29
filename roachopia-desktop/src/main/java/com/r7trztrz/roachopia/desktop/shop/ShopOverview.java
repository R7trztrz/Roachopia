package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.Consumer;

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
    private final Consumer<ShopCatalog.Product> submit;

    ShopOverview(ShopAssets assets, ShopCatalog catalog, Consumer<ShopCatalog.Product> submit) {
        super(6);
        this.submit = submit;
        this.assets = assets;
        this.catalog = catalog;
        setId("shop-overview");
        getStyleClass().add("shop-detail");
    }

    void display(ShopCatalog.Product product, List<ShopCatalog.Product> products) {
        getChildren().clear();
        setSpacing(6);
        if (product.status() == ShopCatalog.Status.LOCKED) {
            var required = product.requiredTool().orElseThrow();
            var previous = products.stream().filter(item -> item.id() == required).findFirst().orElseThrow();
            mystery(product, previous);
            return;
        }

        var details = catalog.details(product.id());
        var description = label(details.description(), "shop-description");
        description.setWrapText(true);
        var usage = new HBox(7, label(ShopText.text("usage"), "usage-tag"), label(details.usage(), "usage-text"));
        usage.setAlignment(Pos.CENTER_LEFT);
        var stats = new ShopAttributes(details);
        setSpacing(details.rows().size() >= 6 ? 2 : 5);
        getChildren().addAll(title(product.name(), product.level()), description, usage, stats);
        var spacer = new Region();
        setVgrow(spacer, Priority.ALWAYS);
        String hint = switch (product.status()) {
            case EQUIPPED, OWNED -> ShopText.text("ownership");
            case AVAILABLE -> ShopText.format("remaining", coins(catalog.balance() - product.price()));
            case INSUFFICIENT_FUNDS -> ShopText.format("shortfall", coins(product.shortfall()));
            case LOCKED -> throw new IllegalStateException("Locked products have no public attributes");
        };
        getChildren().addAll(spacer, actions(product, hint));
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
        getChildren().addAll(teaser, actions(product, condition));
    }

    private HBox actions(ShopCatalog.Product product, String hint) {
        String text = switch (product.status()) {
            case AVAILABLE -> ShopText.format("buy", coins(product.price()));
            case OWNED -> ShopText.text("equip");
            default -> product.status().label();
        };
        var action = new Button(text);
        action.setId("shop-action");
        action.setFocusTraversable(false);
        action.setDisable(product.status() != ShopCatalog.Status.AVAILABLE
                && product.status() != ShopCatalog.Status.OWNED);
        action.setOnAction(event -> {
            if (action.getScene() != null) {
                action.setDisable(true);
                submit.accept(product);
            }
        });
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        var row = new HBox(8, label(hint, "shop-hint"), space, action);
        row.setId("shop-actions");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private HBox title(String name, int level) {
        var title = new HBox(8, label(name, "shop-name"), label(I18n.COMMON.format("level", level), "shop-level"));
        title.setAlignment(Pos.BASELINE_LEFT);
        return title;
    }
}
