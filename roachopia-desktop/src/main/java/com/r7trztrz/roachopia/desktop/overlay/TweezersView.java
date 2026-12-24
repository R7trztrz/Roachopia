package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.shape.Polygon;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;

/**
 * A single reusable grip above the toolbar. The shared world canvas remains the input surface.
 * The rear arm, carried body and front arm are painted in that order.
 *
 * @author Simon Tian
 */
final class TweezersView extends Group {
    private final GameRenderer renderer;
    private final ToolVisuals.Visual visual;
    private final ToolAnimations.Tweezers pose;
    private final ImageView body = new ImageView();
    private final Rotate rearAngle = new Rotate();
    private final Rotate frontAngle = new Rotate();
    private final Scale mirror = new Scale();

    TweezersView(ToolAssets assets, GameRenderer renderer) {
        this.renderer = renderer;
        visual = assets.visual(ToolId.TWEEZERS);
        pose = assets.animations().tweezers();
        var rear = arm(assets.image(ToolId.TWEEZERS), rearAngle);
        var front = arm(assets.foreground(ToolId.TWEEZERS).orElseThrow(), frontAngle);
        // Split the full texture along the shaft of the 44-degree SVG. The foreground
        // texture supplies the other blade and the bridge at the hinge.
        double w = visual.width();
        double h = visual.height();
        rear.setClip(new Polygon(0, 0, w, 0, w, .03 * h, .03 * w, h, 0, h));
        double size = pose.carriedSize();
        body.setFitWidth(size);
        body.setFitHeight(size);
        body.setX(w * visual.hotspot().x() - size / 2);
        body.setY(h * visual.hotspot().y() - size / 2);
        getChildren().addAll(rear, body, front);
        mirror.setPivotX(w * visual.hotspot().x());
        getTransforms().add(mirror);
        setManaged(false);
        setMouseTransparent(true);
        setVisible(false);
    }

    private ImageView arm(Image image, Rotate angle) {
        var arm = new ImageView(image);
        arm.setFitWidth(visual.width());
        arm.setFitHeight(visual.height());
        // SVG hinge (128, 12) after the artwork's rotation about its center.
        angle.setPivotX(visual.width() * .815);
        angle.setPivotY(visual.height() * .174);
        arm.getTransforms().add(angle);
        return arm;
    }

    void draw(ToolFrame frame, double now, double canvasWidth) {
        boolean gripping = frame.active() && frame.followingTool() == ToolId.TWEEZERS;
        setVisible(gripping);
        if (!gripping) {
            return;
        }
        var point = frame.position();
        setLayoutX(point.getX() - visual.width() * visual.hotspot().x());
        setLayoutY(point.getY() - visual.height() * visual.hotspot().y());
        mirror.setX(visual.mirrored(point.getX(), point.getY(), canvasWidth) ? -1 : 1);
        boolean loaded = !frame.carried().isEmpty();
        body.setVisible(loaded);
        if (loaded) {
            renderer.configureCargo(body, frame.carried().get(0));
        }
        double t = Math.max(0, Math.min(1, (now - frame.pressedAt()) / pose.closeSeconds()));
        double angle = (loaded ? pose.loadedDegrees() : pose.emptyDegrees()) * t * (2 - t);
        rearAngle.setAngle(-angle);
        frontAngle.setAngle(angle);
    }
}
