package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.List;

/**
 * Paints sealed canisters in world order, independently of the selected tool.
 *
 * @author Simon Tian
 */
final class CanisterRenderer {
    static final double SIZE = 64;
    private static final Font COUNT = Font.font("Segoe UI", FontWeight.BOLD, 16);
    private static final Color INK = Color.web("#31251f");
    private final Canvas canvas;
    private final Image texture;

    CanisterRenderer(Canvas canvas, ToolAssets assets) {
        this.canvas = canvas;
        texture = assets.icon(ToolVisuals.Icon.CANISTER);
    }

    void render(List<DustCanister> canisters) {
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
                g.drawImage(texture, can.x() - SIZE / 2, can.y() - SIZE / 2, SIZE, SIZE);
                g.fillText(Integer.toString(can.count()), can.x(), can.y());
            }
        } finally {
            g.restore();
        }
    }
}
