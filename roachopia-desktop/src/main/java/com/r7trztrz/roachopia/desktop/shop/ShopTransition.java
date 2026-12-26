package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.animation.ShopAnimations;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.layout.Region;
import javafx.scene.transform.Scale;
import javafx.util.Duration;

/**
 * Animates a separate transform around the design center. The logical open state
 * changes synchronously, even if a previous fade is still in progress.
 *
 * @author Simon Tian
 */
final class ShopTransition {
    private final Region pane;
    private final ShopAnimations.Window config;
    private final Scale zoom = new Scale();
    private Timeline running;
    private boolean open;

    ShopTransition(Region pane, ShopAnimations.Window config) {
        this.pane = pane;
        this.config = config;
        zoom.setPivotX(pane.getWidth() / 2);
        zoom.setPivotY(pane.getHeight() / 2);
        zoom.yProperty().bind(zoom.xProperty());
        pane.getTransforms().add(zoom);
    }

    boolean isOpen() {
        return open;
    }

    void change(boolean show, boolean animate) {
        if (show == open && animate) {
            return;
        }
        double opacity = pane.isVisible() ? pane.getOpacity() : 0;
        double scale = pane.isVisible() ? zoom.getX() : config.openScale();
        if (running != null) {
            running.stop();
            running = null;
        }
        open = show;
        pane.setMouseTransparent(!show);
        double remaining = show ? 1 - opacity : opacity;
        if (!animate || remaining <= 0) {
            finish();
            return;
        }
        pane.setVisible(true);
        pane.setOpacity(opacity);
        zoom.setX(scale);
        double millis = remaining * (show ? config.openMillis() : config.closeMillis());
        running = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(pane.opacityProperty(), show ? 1.0 : 0.0, Interpolator.EASE_OUT),
                new KeyValue(zoom.xProperty(), show ? 1 : config.closeScale(), Interpolator.EASE_OUT)));
        running.setOnFinished(event -> finish());
        running.play();
    }

    private void finish() {
        running = null;
        pane.setVisible(open);
        pane.setOpacity(1);
        zoom.setX(1);
    }
}
