package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;

/**
 * Draws the selected tool on the shared canvas, leaving native cursors on overlay controls.
 * The canvas and controls share the same parent, and positions are in logical pixels.
 *
 * @author Simon Tian
 */
final class ToolPointer {
    private final Canvas canvas;
    private final ToolAssets assets;
    private final Node[] controls;
    private ToolId visibleTool;
    private double x;
    private double y;

    ToolPointer(Canvas canvas, ToolAssets assets, Node... controls) {
        this.canvas = canvas;
        this.assets = assets;
        this.controls = controls.clone();
    }

    /** Use the same sample as the world, including when the pointer has stopped moving. */
    void update(ToolController tools, Point2D position, boolean draggingToolbar) {
        var selected = tools.selectedTool();
        if (selected.isEmpty() || position == null || draggingToolbar
                || position.getX() < 0 || position.getX() >= canvas.getWidth()
                || position.getY() < 0 || position.getY() >= canvas.getHeight()) {
            clear();
            return;
        }
        x = position.getX();
        y = position.getY();
        tools.moveTo(x, y);
        Point2D parentPoint = canvas.localToParent(position);
        for (var control : controls) {
            if (control.isVisible() && !control.isMouseTransparent()
                    && control.contains(control.parentToLocal(parentPoint))) {
                clear();
                return;
            }
        }
        visibleTool = selected.get().id();
        canvas.setCursor(Cursor.NONE);
    }

    boolean isVisible() {
        return visibleTool != null;
    }

    /** Report whether a paused canvas needs repainting to remove the last tool image. */
    boolean clear() {
        if (visibleTool == null) {
            return false;
        }
        visibleTool = null;
        canvas.setCursor(null);
        return true;
    }

    /** Draw above the world, allowing the texture to clip naturally at the playfield edges. */
    void render() {
        if (visibleTool == null) {
            return;
        }
        var visual = assets.visual(visibleTool);
        double width = visual.width();
        double height = visual.height();
        double left = visual.pointerOffset().x() - width * visual.hotspot().x();
        double top = visual.pointerOffset().y() - height * visual.hotspot().y();

        // Side-mounted tools face inward near the right edge. The tweezer tips also
        // straddle the top-right corner when both arms would otherwise be clipped.
        boolean sideMounted = left >= 0 && x + left + width > canvas.getWidth();
        boolean tightCorner = x + left > canvas.getWidth() - width / 4
                && y + top + height < height / 4;
        boolean mirror = x > canvas.getWidth() / 2 && (sideMounted || tightCorner);

        // Keep a below-target weapon visible without shifting the actual aim point.
        if (top >= 0) {
            top = Math.min(top, canvas.getHeight() - y - height / 2);
        }
        double pivotX = width * visual.rotationPivot().x();
        double pivotY = height * visual.rotationPivot().y();
        var graphics = canvas.getGraphicsContext2D();
        graphics.save();
        try {
            graphics.translate(x, y);
            if (mirror) {
                graphics.scale(-1, 1);
            }
            graphics.translate(left + pivotX, top + pivotY);
            graphics.rotate(visual.defaultRotation());
            graphics.drawImage(assets.image(visibleTool), -pivotX, -pivotY, width, height);
        } finally {
            graphics.restore();
        }
    }
}
