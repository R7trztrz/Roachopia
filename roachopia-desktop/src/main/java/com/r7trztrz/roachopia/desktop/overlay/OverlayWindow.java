package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.RoachRig;
import com.r7trztrz.roachopia.desktop.loop.GameLoop;
import com.r7trztrz.roachopia.desktop.render.RoachRenderer;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;

/**
 * Manages a reusable, transparent overlay on the primary display.
 * All operations must run on the JavaFX application thread.
 *
 * @author Simon Tian
 */
public final class OverlayWindow {
    private final Stage stage;
    private final StackPane root = new StackPane();
    private final Canvas canvas = new Canvas();
    private final RoachRig rig;
    private final RoachRenderer renderer;
    private final GameLoop loop;

    public OverlayWindow() throws IOException {
        // Prevent an opaque, always-on-top fallback on unsupported platforms.
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            throw new UnsupportedOperationException("Transparent windows are unavailable.");
        }

        // Resolve the complete pack once, before showing the always-on-top window.
        RoachAssets assets = new RoachAssets();
        rig = assets.rig();
        renderer = new RoachRenderer(assets, RoachAssets.COMMON);
        loop = new GameLoop(deltaSeconds -> render());

        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle("Roachopia Overlay");
        stage.setResizable(false);
        stage.setAlwaysOnTop(true);

        // Keep the canvas out of preferred-size calculations so the root can shrink.
        canvas.setManaged(false);
        root.getChildren().addAll(canvas, createCloseButton());
        root.layoutBoundsProperty().addListener((observable, previous, bounds) ->
                resizeCanvas(bounds.getWidth(), bounds.getHeight()));
        Scene scene = new Scene(root, Color.TRANSPARENT);
        scene.getStylesheets().add(OverlayWindow.class.getResource("/styles/overlay.css").toExternalForm());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.ESCAPE), this::hide);
        stage.setScene(scene);

        // All exit paths, including controller shutdown, hide the same stage.
        stage.setOnShown(event -> loop.start());
        stage.setOnHidden(event -> loop.stop());
    }

    private Button createCloseButton() {
        Button close = new Button("×");
        close.setId("overlay-close");
        close.setAccessibleText("隐藏覆盖层");
        close.setOnAction(event -> hide());
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(16, 16, 0, 0));
        return close;
    }

    private void resizeCanvas(double width, double height) {
        canvas.setWidth(width);
        canvas.setHeight(height);

        // Resize immediately, even before the first animation pulse.
        render();
    }

    private void render() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        renderer.renderAt(graphics, width / 2, height / 2, rig.defaultSize(), rig.forwardAngle());
    }

    public ReadOnlyBooleanProperty showingProperty() {
        return stage.showingProperty();
    }

    /** Recalculate logical bounds on each show to account for display changes. */
    public void show() {
        Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
        // Match the first layout pass to the screen before the window is shown.
        root.setPrefSize(bounds.getWidth(), bounds.getHeight());
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        stage.setWidth(bounds.getWidth());
        stage.setHeight(bounds.getHeight());
        stage.show();
    }

    public void hide() {
        stage.hide();
    }

    public void close() {
        stage.close();
    }
}
