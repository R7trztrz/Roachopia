package com.r7trztrz.roachopia.desktop.overlay;

import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;

/**
 * Tracks the canvas-local pointer and restores the native cursor on overlay controls.
 * All controls share the canvas parent, so no screen conversion is needed.
 *
 * @author Simon Tian
 */
final class ToolPointer {
    private final Canvas canvas;
    private final Node[] controls;
    private Point2D position;

    ToolPointer(Canvas canvas, Node... controls) {
        this.canvas = canvas;
        this.controls = controls.clone();
    }

    boolean accepts(Point2D point) {
        if (point == null || !canvas.getLayoutBounds().contains(point)
                || point.getX() >= canvas.getWidth() || point.getY() >= canvas.getHeight()) {
            return false;
        }
        var parentPoint = canvas.localToParent(point);
        for (var control : controls) {
            if (control.isVisible() && !control.isMouseTransparent()
                    && control.contains(control.parentToLocal(parentPoint))) {
                return false;
            }
        }
        return true;
    }

    void show(Point2D point) {
        position = point;
        canvas.setCursor(Cursor.NONE);
    }

    Point2D position() {
        return position;
    }

    boolean clear() {
        if (position == null) {
            return false;
        }
        position = null;
        canvas.setCursor(null);
        return true;
    }
}
