package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.desktop.animation.RoachPose;
import com.r7trztrz.roachopia.desktop.render.RoachRenderer;
import javafx.scene.canvas.Canvas;
import javafx.scene.layout.Region;

/**
 * Centers the production rig on a transparent surface above the inspection background.
 *
 * @author Simon Tian
 */
final class PreviewCanvas extends Region {
    private final Canvas canvas = new Canvas();
    private final RoachRenderer renderer;
    private RoachPose pose = RoachPose.REST;
    private double diameter;
    private double heading;
    private CombatPreview combat;

    PreviewCanvas(RoachRenderer renderer) {
        this.renderer = renderer;
        // Keep the previous canvas dimensions out of the parent's minimum size calculation.
        canvas.setManaged(false);
        getChildren().add(canvas);
    }

    Canvas canvas() {
        return canvas;
    }

    void showCombat(CombatPreview combat) {
        this.combat = combat;
        requestLayout();
    }

    void setView(double diameter, double heading) {
        this.diameter = diameter;
        this.heading = heading;
        requestLayout();
    }

    void setPose(RoachPose pose) {
        this.pose = pose;
        requestLayout();
    }

    @Override
    protected void layoutChildren() {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, getWidth(), getHeight());
        if (combat == null) {
            renderer.renderAt(graphics, getWidth() / 2, getHeight() / 2, diameter, heading, pose);
        } else {
            combat.render();
        }
    }
}
