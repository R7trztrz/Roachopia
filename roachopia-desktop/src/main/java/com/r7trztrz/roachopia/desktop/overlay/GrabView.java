package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.shape.Polygon;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;

/**
 * Reuses one mouse-transparent layer above the toolbar for both grab tools.
 * Only the arms close. Cargo keeps its settled pose and stays between the jaws.
 *
 * @author Simon Tian
 */
final class GrabView extends Group {
    private final GameRenderer renderer;
    private final ToolAssets assets;
    private final ToolAnimations.Tweezers tweezers;
    private final ToolAnimations.Tongs tongs;
    private final ImageView rear = new ImageView();
    private final ImageView front = new ImageView();
    private final ImageView top = new ImageView();
    private final ImageView bottom = new ImageView();
    private final Rotate rearAngle = new Rotate();
    private final Rotate frontAngle = new Rotate();
    private final Scale squeeze = new Scale();
    private final Scale mirror = new Scale();
    private ToolId current;
    private ToolVisuals.Visual visual;

    GrabView(ToolAssets assets, GameRenderer renderer, ToolAnimations animations) {
        this.renderer = renderer;
        this.assets = assets;
        tweezers = animations.tweezers();
        tongs = animations.tongs();
        getChildren().addAll(rear, bottom, top, front);
        getTransforms().add(mirror);
        setManaged(false);
        setMouseTransparent(true);
        setVisible(false);
    }

    private void equip(ToolId id) {
        current = id;
        visual = assets.visual(id);
        double w = visual.width();
        double h = visual.height();
        mirror.setPivotX(w * visual.hotspot().x());
        rear.setImage(assets.image(id));
        front.setImage(assets.foreground(id).orElseThrow());
        rear.setFitWidth(w);
        rear.setFitHeight(h);
        front.setFitWidth(w);
        front.setFitHeight(h);
        if (id == ToolId.TWEEZERS) {
            double overlap = assets.geometry().jawOverlap();
            rear.setClip(new Polygon(0, 0, w, 0, w, overlap * h, overlap * w, h, 0, h));
            pivot(rearAngle, w, h);
            pivot(frontAngle, w, h);
            rear.getTransforms().setAll(rearAngle);
            front.getTransforms().setAll(frontAngle);
        } else {
            // Compress across the shaft in the original artwork’s local axes.
            rear.setClip(null);
            var align = new Rotate(assets.geometry().tongAngle(), w / 2, h / 2);
            var restore = new Rotate(-assets.geometry().tongAngle(), w / 2, h / 2);
            squeeze.setPivotX(w / 2);
            rear.getTransforms().setAll(align, squeeze, restore);
            front.getTransforms().setAll(align, squeeze, restore);
        }
    }

    private void pivot(Rotate angle, double width, double height) {
        angle.setPivotX(width * assets.geometry().hinge().x());
        angle.setPivotY(height * assets.geometry().hinge().y());
    }

    void draw(ToolFrame frame, double now, double canvasWidth) {
        var id = frame.followingTool();
        setVisible(frame.active() && (id == ToolId.TWEEZERS || id == ToolId.TONGS));
        if (!isVisible()) {
            return;
        }
        if (current != id) {
            equip(id);
        }
        var point = frame.position();
        double x = visual.width() * visual.hotspot().x();
        double y = visual.height() * visual.hotspot().y();
        setLayoutX(point.getX() - x);
        setLayoutY(point.getY() - y);
        mirror.setX(visual.mirrored(point.getX(), point.getY(), canvasWidth) ? -1 : 1);
        boolean paired = frame.carried().size() == 2;
        boolean loaded = !frame.carried().isEmpty();
        top.setVisible(loaded);
        bottom.setVisible(paired);
        double size = id == ToolId.TONGS ? tongs.carriedSize() : tweezers.carriedSize();
        if (loaded) {
            double dx = paired ? tongs.spacingX() / 2 : 0;
            double dy = paired ? tongs.spacingY() / 2 : 0;
            place(top, frame, 0, x - dx, y - dy, size);
            if (paired) {
                place(bottom, frame, 1, x + dx, y + dy, size);
            }
        }
        double duration = id == ToolId.TONGS ? tongs.closeSeconds() : tweezers.closeSeconds();
        double t = Math.max(0, Math.min(1, (now - frame.pressedAt()) / duration));
        double pressure = t * (2 - t);
        if (id == ToolId.TONGS) {
            squeeze.setX(1 - (1 - tongs.closedWidth()) * pressure);
        } else {
            double angle = (loaded ? tweezers.loadedDegrees() : tweezers.emptyDegrees()) * pressure;
            rearAngle.setAngle(-angle);
            frontAngle.setAngle(angle);
        }
    }

    private void place(ImageView sprite, ToolFrame frame, int index, double x, double y, double size) {
        sprite.setFitWidth(size);
        sprite.setFitHeight(size);
        sprite.setX(x - size / 2);
        sprite.setY(y - size / 2);
        renderer.configureCargo(sprite, frame.carried().get(index));
    }
}
