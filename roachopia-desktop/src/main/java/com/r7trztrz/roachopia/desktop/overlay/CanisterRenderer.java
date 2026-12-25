package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.collection.CollectionSystem.CanisterDrag;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals;
import javafx.geometry.VPos;
import javafx.scene.Group;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

/**
 * Paints sealed canisters in world order, independently of the selected tool.
 *
 * @author Simon Tian
 */
final class CanisterRenderer extends Group {
    // Exclude the transparent padding around the outlined jar in the 64-unit texture.
    static final double HALF_WIDTH = 23;
    static final double HALF_HEIGHT = 29;
    private static final double SIZE = 64;
    private static final Font COUNT = Font.font("Segoe UI", FontWeight.BOLD, 16);
    private static final Color INK = Color.web("#31251f");
    private final Text count = new Text();
    private final Canvas canvas;
    private final Image texture;
    private final ToolAnimations.Vacuum animation;
    private final ToolVisuals.Visual vacuum;
    private final ToolVisuals.Point origin;

    CanisterRenderer(Canvas canvas, ToolAssets assets) {
        this(canvas, assets, assets.animations().vacuum());
    }

    CanisterRenderer(Canvas canvas, ToolAssets assets, ToolAnimations.Vacuum settings) {
        this.canvas = canvas;
        animation = settings;
        origin = assets.geometry().canisterOrigin();
        vacuum = assets.visual(ToolId.POWER_VACUUM);
        texture = assets.icon(ToolVisuals.Icon.CANISTER);
        var image = new ImageView(texture);
        image.setFitWidth(SIZE);
        image.setFitHeight(SIZE);
        image.setX(-SIZE / 2);
        image.setY(-SIZE / 2);
        count.setFont(COUNT);
        count.setFill(INK);
        count.setTextOrigin(VPos.CENTER);
        getChildren().addAll(image, count);
        setManaged(false);
        setMouseTransparent(true);
        setVisible(false);
    }

    /** Only the moving jar is lifted above controls. Its ground position remains reserved. */
    void render(GameWorld world, CanisterDrag drag) {
        var canisters = world.canisters();
        setVisible(drag != null);
        if (drag != null) {
            setLayoutX(drag.x());
            setLayoutY(drag.y());
            count.setText(Integer.toString(drag.count()));
            count.setX(-count.getLayoutBounds().getWidth() / 2);
        }
        if (canisters.isEmpty()) {
            return;
        }
        var g = canvas.getGraphicsContext2D();
        g.save();
        try {
            g.setFont(COUNT);
            g.setFill(INK);
            g.setTextAlign(TextAlignment.CENTER);
            g.setTextBaseline(VPos.CENTER);
            for (var can : canisters) {
                if (drag != null && drag.id().equals(can.id())) {
                    continue;
                }
                double phase = can.ageSeconds(world.gameTimeSeconds()) / animation.ejectSeconds();
                if (phase < 1) {
                    drawLaunch(g, can, phase);
                } else {
                    drawJar(g, can.count(), can.x(), can.y());
                }
            }
        } finally {
            g.restore();
        }
    }

    private void drawJar(GraphicsContext g, int amount, double x, double y) {
        g.drawImage(texture, x - SIZE / 2, y - SIZE / 2, SIZE, SIZE);
        g.fillText(Integer.toString(amount), x, y);
    }

    /** Launch from the housing, then rebound once at the original nozzle location. */
    private void drawLaunch(GraphicsContext g, DustCanister can, double phase) {
        double side = vacuum.mirrored(can.x(), can.y(), canvas.getWidth()) ? -1 : 1;
        double startX = side * vacuum.width() * (origin.x() - vacuum.hotspot().x());
        double startY = vacuum.height() * (origin.y() - vacuum.hotspot().y());
        double direction = can.y() < animation.ejectHeight() + HALF_HEIGHT - startY / 2 ? 1 : -1;
        double flight = Math.min(1, phase / .72);
        double bounce = Math.max(0, (phase - .72) / .28);
        double arc = 4 * flight * (1 - flight);
        double rebound = 4 * bounce * (1 - bounce);
        double x = can.x() + startX * (1 - flight) - side * animation.ejectHeight() * .78 * arc;
        double y = can.y() + startY * (1 - flight)
                + direction * (animation.ejectHeight() * arc + animation.bounceHeight() * rebound);
        // Keep the arc visible near the screen edges without moving the settled body.
        double left = Math.min(HALF_WIDTH, can.x());
        double right = Math.max(canvas.getWidth() - HALF_WIDTH, can.x());
        x = Math.max(left, Math.min(right, x));
        double top = Math.min(HALF_HEIGHT, can.y());
        double bottom = Math.max(canvas.getHeight() - HALF_HEIGHT, can.y());
        y = Math.max(top, Math.min(bottom, y));
        double squash = .15 * Math.max(0, 1 - Math.abs(phase - .72) / .09);
        double scale = .82 + .18 * Math.min(1, flight * 2);
        g.save();
        try {
            g.translate(x, y + squash * HALF_HEIGHT);
            g.rotate(side * (-24 * (1 - flight) + 32 * arc - 6 * rebound));
            g.scale(scale * (1 + squash), scale * (1 - squash));
            drawJar(g, can.count(), 0, 0);
        } finally {
            g.restore();
        }
    }
}
