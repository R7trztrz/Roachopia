package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the active pickup tool above controls without introducing another canvas.
 * Scoop contents sit between the tray and its registered foreground lip.
 *
 * @author Simon Tian
 */
final class CarryView extends Group {
    private final GameRenderer renderer;
    private final GrabView grab;
    private final Group scoop = new Group();
    private final Group cargo = new Group();
    private final List<ImageView> sprites = new ArrayList<>();
    private final ToolAnimations.Scoop animation;
    private final ToolVisuals.Visual visual;
    private final ToolVisuals.Geometry geometry;
    private final Rotate tilt;
    private final Scale mirror;

    CarryView(ToolAssets assets, GameRenderer renderer) {
        this(assets, renderer, assets.animations());
    }

    CarryView(ToolAssets assets, GameRenderer renderer, ToolAnimations animations) {
        this.renderer = renderer;
        geometry = assets.geometry();
        grab = new GrabView(assets, renderer, animations);
        visual = assets.visual(ToolId.SCOOP);
        animation = animations.scoop();
        var tray = new ImageView(assets.image(ToolId.SCOOP));
        var lip = new ImageView(assets.foreground(ToolId.SCOOP).orElseThrow());
        for (var part : List.of(tray, lip)) {
            part.setFitWidth(visual.width());
            part.setFitHeight(visual.height());
        }
        double x = visual.width() * visual.hotspot().x();
        double y = visual.height() * visual.hotspot().y();
        tilt = new Rotate(0, x, y);
        mirror = new Scale(1, 1, x, y);
        scoop.getTransforms().addAll(mirror, tilt);
        scoop.getChildren().addAll(tray, cargo, lip);
        getChildren().addAll(grab, scoop);
        setManaged(false);
        setMouseTransparent(true);
        setVisible(false);
    }

    void draw(ToolFrame frame, double now, double canvasWidth) {
        grab.draw(frame, now, canvasWidth);
        scoop.setVisible(frame.active() && frame.followingTool() == ToolId.SCOOP);
        setVisible(grab.isVisible() || scoop.isVisible());
        if (!scoop.isVisible()) {
            return;
        }
        var point = frame.position();
        scoop.setLayoutX(point.getX() - tilt.getPivotX());
        scoop.setLayoutY(point.getY() - tilt.getPivotY());
        mirror.setX(visual.mirrored(point.getX(), point.getY(), canvasWidth) ? -1 : 1);
        double progress = Math.max(0, Math.min(1, (now - frame.pressedAt()) / animation.liftSeconds()));
        tilt.setAngle(animation.tiltDegrees() * progress * (2 - progress));
        arrange(frame);
    }

    private void arrange(ToolFrame frame) {
        int count = frame.carried().size();
        double size = animation.carriedSize();
        while (sprites.size() < count) {
            var sprite = new ImageView();
            sprite.setFitWidth(size);
            sprite.setFitHeight(size);
            sprites.add(sprite);
            cargo.getChildren().add(sprite);
        }
        // Arrange two staggered rows in the SVG's unrotated design space.
        int back = count >= 4 ? count / 2 : 0;
        double angle = Math.toRadians(geometry.scoopAngle());
        for (int i = 0; i < sprites.size(); i++) {
            var sprite = sprites.get(i);
            sprite.setVisible(i < count);
            if (i >= count) {
                continue;
            }
            int rowSize = i < back ? back : count - back;
            int column = i < back ? i : i - back;
            double x = (column - (rowSize - 1) / 2.0) * geometry.rowSpacing() * Math.min(1, 2.0 / Math.max(1, rowSize - 1));
            double y = i < back ? geometry.backRow() : back == 0 ? geometry.singleRow() : geometry.frontRow();
            sprite.setX(visual.width() * (.5 + (x * Math.cos(angle) - y * Math.sin(angle)) / geometry.trayUnits()) - size / 2);
            sprite.setY(visual.height() * (.5 + (x * Math.sin(angle) + y * Math.cos(angle)) / geometry.trayUnits()) - size / 2);
            renderer.configureCargo(sprite, frame.carried().get(i));
        }
    }
}
