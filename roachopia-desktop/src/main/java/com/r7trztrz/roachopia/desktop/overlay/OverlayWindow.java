package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.desktop.loop.GameLoop;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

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
    private final OverlayMarker marker = new OverlayMarker();
    private final GameLoop loop = new GameLoop(this::onFrame);

    public OverlayWindow() {
        // Prevent an opaque, always-on-top fallback on unsupported platforms.
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            throw new UnsupportedOperationException("Transparent windows are unavailable.");
        }

        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle("Roachopia Overlay");
        stage.setResizable(false);
        stage.setAlwaysOnTop(true);

        // Keep the canvas out of preferred-size calculations so the root can shrink.
        canvas.setManaged(false);
        root.getChildren().add(canvas);
        root.layoutBoundsProperty().addListener((observable, previous, bounds) ->
                resizeCanvas(bounds.getWidth(), bounds.getHeight()));
        canvas.setOnMouseClicked(event -> {
            if (marker.contains(event.getX() - canvas.getWidth() / 2, event.getY() - canvas.getHeight() / 2)) {
                hide();
            }
        });
        root.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(root, Color.TRANSPARENT);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.ESCAPE), this::hide);
        stage.setScene(scene);

        // All exit paths, including controller shutdown, hide the same stage.
        stage.setOnShown(event -> loop.start());
        stage.setOnHidden(event -> loop.stop());
    }

    private void onFrame(double deltaSeconds) {
        if (deltaSeconds > 0) {
            marker.update(deltaSeconds);
        }
        render();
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
        double radius = marker.radius();
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        graphics.setFill(Color.CORAL);
        graphics.fillOval(width / 2 - radius, height / 2 - radius, radius * 2, radius * 2);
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
