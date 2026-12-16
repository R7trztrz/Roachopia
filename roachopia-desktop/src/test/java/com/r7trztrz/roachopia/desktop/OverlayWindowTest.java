package com.r7trztrz.roachopia.desktop;

import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the overlay with real windows on an interactive desktop.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
class OverlayWindowTest {
    @Test
    void overlayTracksThePrimaryDisplayAndClosesWithTheController() throws Exception {
        // Run the entire scenario on the FX thread and propagate failures to JUnit.
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage controller = new Stage();
            try {
                new RoachopiaApplication().start(controller);
                Button show = button(controller, "显示覆盖层");
                Button hide = button(controller, "隐藏覆盖层");
                assertTrue(hide.isDisabled());
                show.fire();

                Stage overlay = Window.getWindows().stream()
                        .filter(window -> window != controller && window instanceof Stage)
                        .map(Stage.class::cast)
                        .filter(window -> window.getStyle() == StageStyle.TRANSPARENT)
                        .findFirst().orElseThrow();
                assertTrue(overlay.isAlwaysOnTop());
                assertFalse(overlay.isResizable());
                assertEquals(Color.TRANSPARENT, overlay.getScene().getFill());
                assertTrue(show.isDisabled());

                Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
                assertEquals(bounds.getMinX(), overlay.getX(), 1);
                assertEquals(bounds.getMinY(), overlay.getY(), 1);
                assertEquals(bounds.getWidth(), overlay.getWidth(), 1);
                assertEquals(bounds.getHeight(), overlay.getHeight(), 1);

                Circle marker = (Circle) overlay.getScene().getRoot().getChildrenUnmodifiable().get(0);
                assertEquals(bounds.getWidth() / 2, marker.getLayoutX(), 1);
                assertEquals(bounds.getHeight() / 2, marker.getLayoutY(), 1);
                var pixels = overlay.getScene().snapshot(null).getPixelReader();
                assertEquals(Color.TRANSPARENT, pixels.getColor(0, 0));
                assertEquals(Color.CORAL, pixels.getColor((int) marker.getLayoutX(), (int) marker.getLayoutY()));

                hide.fire();
                assertFalse(overlay.isShowing());
                show.fire();
                overlay.getScene().getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,
                        "", "", KeyCode.ESCAPE, false, false, false, false));
                assertFalse(overlay.isShowing());
                assertFalse(show.isDisabled());
                show.fire();
                marker.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, null, 1,
                        false, false, false, false, false, false, false, false, false, true, null));
                assertFalse(overlay.isShowing());
                show.fire();
                controller.close();
                assertFalse(overlay.isShowing());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.startup(scenario);
        try {
            scenario.get(15, TimeUnit.SECONDS);
        } finally {
            Platform.exit();
        }
    }

    private Button button(Stage controller, String text) {
        return controller.getScene().getRoot().lookupAll(".button").stream()
                .map(Button.class::cast)
                .filter(button -> text.equals(button.getText()))
                .findFirst().orElseThrow();
    }
}
