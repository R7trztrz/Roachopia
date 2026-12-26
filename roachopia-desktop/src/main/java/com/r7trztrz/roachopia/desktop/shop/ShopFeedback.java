package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.animation.ShopAnimations;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.function.BooleanSupplier;

import static com.r7trztrz.roachopia.desktop.shop.ShopMotion.to;

/**
 * Non-interactive feedback inside the title bar. The amount shown by the wallet
 * is always final, even while a delta from the last change is still floating.
 *
 * @author Simon Tian
 */
final class ShopFeedback extends StackPane {
    private final Label message = new Label();
    private final Label delta = new Label();
    private final PauseTransition expiry;
    private final ShopMotion motion;
    private final BooleanSupplier animated;
    private final ShopAnimations.Feedback spec;

    ShopFeedback(ShopAnimations config, BooleanSupplier animated) {
        this.animated = animated;
        spec = config.feedback();
        motion = new ShopMotion(config, animated);
        expiry = new PauseTransition(Duration.millis(spec.noticeMillis()));
        expiry.setOnFinished(event -> message.setVisible(false));
        var lines = new Region();
        lines.getStyleClass().add("shop-lines");
        message.setId("shop-message");
        delta.setId("shop-delta");
        StackPane.setAlignment(delta, Pos.CENTER_RIGHT);
        setMouseTransparent(true);
        setMinWidth(0);
        getChildren().addAll(lines, message, delta);
        clear();
    }

    void notice(String text) {
        message.setText(text);
        message.setVisible(true);
        expiry.playFromStart();
    }

    void balance(Node coin, long difference) {
        if (!animated.getAsBoolean() || difference == 0) {
            return;
        }
        boolean gain = difference > 0;
        delta.setText((gain ? "+" : "") + ShopPane.coins(difference));
        delta.getStyleClass().setAll("label", gain ? "income" : "expense");
        delta.setVisible(true);
        motion.play(delta,
                new KeyFrame(Duration.ZERO, to(delta.opacityProperty(), 1), to(delta.translateYProperty(), spec.rise() / 2)),
                new KeyFrame(Duration.millis(spec.deltaMillis()), event -> delta.setVisible(false),
                        to(delta.opacityProperty(), 0), to(delta.translateYProperty(), -spec.rise() / 2)));
        bounceIcon(coin);
    }

    void bounceIcon(Node icon) {
        motion.bounce(icon, spec.equipScale(), spec.equipMillis());
    }

    void clear() {
        motion.clear();
        expiry.stop();
        message.setVisible(false);
        delta.setVisible(false);
    }
}
