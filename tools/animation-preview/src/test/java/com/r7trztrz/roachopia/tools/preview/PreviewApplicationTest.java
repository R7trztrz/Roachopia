package com.r7trztrz.roachopia.tools.preview;

import javafx.application.Platform;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that the preview displays actual packaged artwork in a single window.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
class PreviewApplicationTest {
    @Test
    void showsCommonRoachWithoutGameOverlay() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage stage = new Stage();
            try {
                new PreviewApplication().start(stage);
                assertTrue(stage.isShowing());
                assertEquals(1, Window.getWindows().size());

                Canvas canvas = (Canvas) stage.getScene().lookup("Canvas");
                SnapshotParameters parameters = new SnapshotParameters();
                parameters.setFill(Color.TRANSPARENT);
                var image = canvas.snapshot(parameters, null);
                var center = image.getPixelReader().getColor(
                        (int) image.getWidth() / 2, (int) image.getHeight() / 2);
                assertTrue(center.getOpacity() > 0, "Expected artwork at the canvas center");
            } finally {
                stage.close();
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
}
