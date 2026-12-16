package com.r7trztrz.roachopia.desktop.overlay;

import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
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

    public OverlayWindow() {
        // Prevent an opaque, always-on-top fallback on unsupported platforms.
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            throw new UnsupportedOperationException("Transparent windows are unavailable.");
        }

        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle("Roachopia Overlay");
        stage.setResizable(false);
        stage.setAlwaysOnTop(true);

        // The temporary marker doubles as a way out if the controls are covered.
        Circle marker = new Circle(40, Color.CORAL);
        marker.setOnMouseClicked(event -> hide());
        root.getChildren().add(marker);
        root.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(root, Color.TRANSPARENT);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.ESCAPE), this::hide);
        stage.setScene(scene);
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
