package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.animation.ShopAnimations;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.value.WritableValue;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Owns short-lived visual effects for one UI subtree. Replacing a track starts
 * from its displayed values. No animation callback mutates player progress.
 *
 * @author Simon Tian
 */
final class ShopMotion {
    private final Map<Node, Timeline> tracks = new HashMap<>();
    private final BooleanSupplier enabled;
    private final ShopAnimations config;
    private Runnable finishReveal;

    ShopMotion(ShopAnimations config, BooleanSupplier enabled) {
        this.config = config;
        this.enabled = enabled;
    }

    static KeyValue to(WritableValue<Number> property, double value) {
        return new KeyValue(property, value, Interpolator.EASE_OUT);
    }

    void play(Node node, KeyFrame... frames) {
        var previous = tracks.remove(node);
        if (previous != null) {
            previous.stop();
        }
        var timeline = new Timeline(frames);
        tracks.put(node, timeline);
        timeline.setOnFinished(event -> tracks.remove(node, timeline));
        timeline.play();
    }

    void clear() {
        tracks.forEach((node, track) -> {
            track.stop();
            node.setOpacity(1);
            node.setTranslateY(0);
            node.setScaleX(1);
            node.setScaleY(1);
        });
        tracks.clear();
        if (finishReveal != null) {
            finishReveal.run();
        }
    }

    void browse(ToggleButton card, StackPane artwork) {
        card.hoverProperty().addListener((observable, before, after) -> point(card, artwork));
        card.armedProperty().addListener((observable, before, after) -> point(card, artwork));
    }

    private void point(ToggleButton card, Node art) {
        if (!enabled.getAsBoolean() || card.getScene() == null) {
            return;
        }
        var profile = config.browse();
        double scale = card.isArmed() ? profile.pressScale() : card.isHover() ? profile.hoverScale() : 1;
        double y = card.isHover() ? -profile.lift() : 0;
        int duration = card.isArmed() ? profile.pressMillis() : profile.hoverMillis();
        play(art, new KeyFrame(Duration.ZERO, to(art.scaleXProperty(), art.getScaleX()),
                        to(art.scaleYProperty(), art.getScaleY()), to(art.translateYProperty(), art.getTranslateY())),
                new KeyFrame(Duration.millis(duration), to(art.scaleXProperty(), scale),
                        to(art.scaleYProperty(), scale), to(art.translateYProperty(), y)));
    }

    void fade(Node node, boolean tab) {
        if (enabled.getAsBoolean()) {
            int millis = tab ? config.browse().tabMillis() : config.browse().detailMillis();
            play(node, new KeyFrame(Duration.ZERO, to(node.opacityProperty(), .6)),
                    new KeyFrame(Duration.millis(millis), to(node.opacityProperty(), 1)));
        }
    }

    void bounce(Node node, double peak, int millis) {
        if (enabled.getAsBoolean()) {
            play(node, scale(node, 0, 1), scale(node, millis * .25, config.browse().pressScale()),
                    scale(node, millis * .6, peak), scale(node, millis, 1));
        }
    }

    private static KeyFrame scale(Node node, double millis, double factor) {
        return new KeyFrame(Duration.millis(millis), to(node.scaleXProperty(), factor),
                to(node.scaleYProperty(), factor));
    }

    /** Fade a temporary silhouette over the newly unlocked full-color image. */
    void unlock(StackPane art, Node mask, Label level, Node name) {
        Node lock = level.getGraphic();
        if (!enabled.getAsBoolean()) {
            return;
        }
        var spec = config.feedback();
        int duration = spec.unlockMillis();
        double angle = spec.shakeDegrees();
        mask.getStyleClass().add("unlock-mask");
        art.getChildren().add(mask);
        mask.setMouseTransparent(true);
        name.setOpacity(0);
        // Only one successor is revealed per purchase. A refresh or close can
        // interrupt the tween, but must never leave a transparent product name.
        finishReveal = () -> {
            art.getChildren().remove(mask);
            name.setOpacity(1);
            level.setGraphic(null);
            finishReveal = null;
        };
        play(mask, new KeyFrame(Duration.millis(duration * .3), to(mask.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(duration), event -> finishReveal.run(),
                        to(mask.opacityProperty(), 0), to(name.opacityProperty(), 1)));
        play(lock, new KeyFrame(Duration.millis(duration * .15), to(lock.rotateProperty(), -angle)),
                new KeyFrame(Duration.millis(duration * .3), to(lock.rotateProperty(), angle)),
                new KeyFrame(Duration.millis(duration * .55), event -> level.setGraphic(null),
                        to(lock.scaleXProperty(), 0), to(lock.scaleYProperty(), 0)));
    }
}
