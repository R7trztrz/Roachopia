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

    PointerZone zoneAt(Point2D point) {
        if (point == null || !canvas.getLayoutBounds().contains(point)
                || point.getX() >= canvas.getWidth() || point.getY() >= canvas.getHeight()) {
            return PointerZone.OUTSIDE;
        }
        var parentPoint = canvas.localToParent(point);
        // Controls are supplied in paint order. The topmost visible node wins.
        for (int i = controls.length - 1; i >= 0; i--) {
            var control = controls[i];
            if (!control.isVisible() || control.isMouseTransparent()) {
                continue;
            }
            var local = control.parentToLocal(parentPoint);
            if (local == null || !control.contains(local)) {
                continue;
            }
            if (control instanceof FloatingToolbar toolbar) {
                return toolbar.shopContains(local) ? PointerZone.SHOP : PointerZone.TOOLBAR;
            }
            return PointerZone.CONTROL;
        }
        return PointerZone.PLAYFIELD;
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
