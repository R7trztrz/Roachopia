package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import javafx.geometry.Pos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.Locale;

import static com.r7trztrz.roachopia.desktop.shop.ShopPane.*;

/**
 * A card keeps its images separate from the fixed label layout while animating.
 *
 * @author Simon Tian
 */
final class ShopCard extends ToggleButton {
    private final ShopCatalog.Product item;
    private final StackPane art;
    private final ImageView picture;
    private final Label name;
    private final Label badge;
    private final Label level;

    ShopCard(ShopCatalog.Product item, ShopAssets assets, ShopMotion motion) {
        this.item = item;
        boolean locked = item.status() == ShopCatalog.Status.LOCKED;
        level = label(I18n.COMMON.format("level", item.level()), "shop-level");
        level.setContentDisplay(ContentDisplay.RIGHT);
        if (locked) {
            level.setGraphic(image(assets.lock(), 17));
        }
        picture = image(locked ? assets.silhouette(item.id()) : assets.product(item.id()), 78);
        art = new StackPane(picture);
        name = label(locked ? "???" : item.name(), "shop-name");
        badge = switch (item.status()) {
            case OWNED, EQUIPPED -> label(item.status().label(), "shop-badge");
            default -> new Label(coins(item.price()), image(assets.coin(), 16));
        };
        badge.getStyleClass().add("shop-price");
        var content = new VBox(3, level, art, name, badge);
        content.setAlignment(Pos.CENTER);
        content.setMouseTransparent(true);
        setGraphic(content);
        setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        setId("shop-card-" + item.level());
        setAccessibleText(level.getText() + " " + name.getText() + " " + item.status().label()
                + (badge.getGraphic() == null ? "" : " " + badge.getText()));
        setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        setPrefWidth(0);
        setMinWidth(0);
        setAlignment(Pos.CENTER);
        getStyleClass().addAll("shop-card", item.status().name().toLowerCase(Locale.ROOT));
        motion.browse(this, art);
    }

    void celebrate(ShopMotion motion, ShopAssets assets, boolean purchased) {
        var spec = assets.animations().feedback();
        int millis = purchased ? spec.purchaseMillis() : spec.equipMillis();
        motion.bounce(picture, purchased ? spec.purchaseScale() : spec.equipScale(), millis);
        motion.bounce(badge, spec.badgeScale(), millis);
    }

    void reveal(ShopMotion motion, ShopAssets assets) {
        var lock = image(assets.lock(), 17);
        level.setGraphic(lock);
        motion.unlock(art, image(assets.silhouette(item.id()), 78), level, name);
    }
}
