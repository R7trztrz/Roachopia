package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.render.RoachRenderer;
import javafx.application.Application;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.io.IOException;

/**
 * Previews bundled artwork without starting the game world or desktop overlay.
 *
 * @author Simon Tian
 */
public final class PreviewApplication extends Application {
    private static final double DEFAULT_ZOOM = 4;

    @Override
    public void start(Stage stage) throws IOException {
        var assets = new RoachAssets();
        var renderer = new RoachRenderer(assets, RoachAssets.COMMON);
        double size = GameWorldConfig.DEFAULT.baseSize() * DEFAULT_ZOOM;

        // Leave room around the rig origin for the antennae and legs.
        double side = size * 1.5;
        Canvas canvas = new Canvas(side, side);
        renderer.renderAt(canvas.getGraphicsContext2D(), side / 2, side / 2,
                size, assets.rig().forwardAngle());

        Label title = new Label("Roachopia");
        title.setFont(Font.font("Segoe UI", FontWeight.BOLD, 32));
        title.setTextFill(Color.web("#302721"));

        Label caption = new Label("普通蟑螂  ·  静态预览  ·  %.0f%%".formatted(DEFAULT_ZOOM * 100));
        caption.setFont(Font.font("Microsoft YaHei", 16));
        caption.setTextFill(Color.web("#25735e"));

        VBox content = new VBox(8, title, canvas, caption);
        content.setAlignment(Pos.CENTER);
        stage.setTitle("Roachopia · 动画预览");
        stage.setScene(new Scene(content, 1200, 800, Color.web("#f8f6ef")));
        stage.show();
    }
}
