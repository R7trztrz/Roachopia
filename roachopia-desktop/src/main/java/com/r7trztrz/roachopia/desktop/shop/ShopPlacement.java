package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.settings.DesktopSettings.Anchor;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;

import java.util.function.Consumer;

/**
 * Moves an unmanaged shop in scene coordinates. A resize may clamp its visible
 * center, but only a completed drag replaces the preferred center.
 *
 * @author Simon Tian
 */
final class ShopPlacement {
    private static final double MARGIN = 12;
    private static final double THRESHOLD = 5;
    private final Region pane;
    private final Consumer<Anchor> save;
    private Anchor anchor;
    private double width;
    private double height;
    private Point2D press;
    private Point2D origin;
    private boolean moved;

    ShopPlacement(Region pane, Region header, Anchor initial, Consumer<Anchor> save) {
        this.pane = pane;
        anchor = initial;
        this.save = save;
        header.addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() != MouseButton.PRIMARY || width <= 0 || height <= 0) {
                return;
            }
            for (Node node = (Node) event.getTarget(); node != null && node != header; node = node.getParent()) {
                if (node instanceof Button) {
                    return;
                }
            }
            press = new Point2D(event.getSceneX(), event.getSceneY());
            origin = center();
            moved = false;
            event.consume();
        });
        header.addEventHandler(MouseEvent.MOUSE_DRAGGED, event -> {
            if (press != null && event.isPrimaryButtonDown()) {
                drag(event);
                event.consume();
            }
        });
        header.addEventHandler(MouseEvent.MOUSE_RELEASED, event -> {
            if (press != null && event.getButton() == MouseButton.PRIMARY) {
                drag(event);
                press = null;
                var position = center();
                if (moved && !origin.equals(position)) {
                    anchor = new Anchor(position.getX() / width, position.getY() / height);
                    save.accept(anchor);
                }
                event.consume();
            }
        });
    }

    void fit(double width, double height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        press = null;
        this.width = width;
        this.height = height;
        double margin = margin();
        double scale = Math.min(1, Math.min((width - 2 * margin) / pane.getWidth(),
                (height - 2 * margin) / pane.getHeight()));
        pane.setScaleX(scale);
        pane.setScaleY(scale);
        restore();
    }

    void reset() {
        anchor = null;
        restore();
        save.accept(null);
    }

    void cancel() {
        if (press != null) {
            restore();
        }
    }

    private void restore() {
        press = null;
        if (width > 0 && height > 0) {
            // Bias the default toward the top to leave room for the bottom toolbar.
            move(anchor == null ? width / 2 : width * anchor.x(),
                    anchor == null ? height / 2 - 52 : height * anchor.y());
        }
    }

    private Point2D center() {
        return new Point2D(pane.getLayoutX() + pane.getWidth() / 2, pane.getLayoutY() + pane.getHeight() / 2);
    }

    private void drag(MouseEvent event) {
        var delta = new Point2D(event.getSceneX(), event.getSceneY()).subtract(press);
        if (!moved && delta.magnitude() < THRESHOLD) {
            return;
        }
        moved = true;
        move(origin.getX() + delta.getX(), origin.getY() + delta.getY());
    }

    private double margin() {
        return Math.min(MARGIN, Math.min(width, height) / 4);
    }

    private void move(double x, double y) {
        double halfWidth = pane.getWidth() / 2;
        double halfHeight = pane.getHeight() / 2;
        double insetX = halfWidth * pane.getScaleX() + margin();
        double insetY = halfHeight * pane.getScaleY() + margin();
        pane.relocate(Math.max(insetX, Math.min(x, width - insetX)) - halfWidth,
                Math.max(insetY, Math.min(y, height - insetY)) - halfHeight);
    }
}
