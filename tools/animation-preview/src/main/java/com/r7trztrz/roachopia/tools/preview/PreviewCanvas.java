package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.desktop.animation.RoachPose;
import com.r7trztrz.roachopia.desktop.render.RoachRenderer;
import com.r7trztrz.roachopia.desktop.overlay.ToolSurface;
import javafx.scene.canvas.Canvas;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;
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
    private ToolSurface surface;
    private double zoom;

    PreviewCanvas(RoachRenderer renderer) {
        this.renderer = renderer;
        // Keep the previous canvas dimensions out of the parent's minimum size calculation.
        canvas.setManaged(false);
        getChildren().add(canvas);
        var clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);
    }

    Canvas canvas() {
        return canvas;
    }

    void showCombat(CombatPreview combat) {
        showInteraction(null, 1);
        this.combat = combat;
        requestLayout();
    }

    void showInteraction(ToolSurface next, double zoom) {
        if (surface != next) {
            if (surface != null) {
                getChildren().remove(surface);
            }
            surface = next;
            canvas.setVisible(next == null);
            if (next != null) {
                getChildren().add(next);
            }
        }
        this.zoom = zoom;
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
        if (surface != null) {
            double scale = Math.min(getWidth() / InteractionPreview.WIDTH,
                    getHeight() / InteractionPreview.HEIGHT) * zoom;
            surface.getTransforms().setAll(new Scale(scale, scale));
            surface.setLayoutX((getWidth() - InteractionPreview.WIDTH * scale) / 2);
            surface.setLayoutY((getHeight() - InteractionPreview.HEIGHT * scale) / 2);
            return;
        }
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
