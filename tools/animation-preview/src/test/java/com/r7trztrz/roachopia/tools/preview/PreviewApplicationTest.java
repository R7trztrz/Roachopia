package com.r7trztrz.roachopia.tools.preview;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Slider;
import javafx.scene.image.PixelFormat;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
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

                var scene = stage.getScene();
                var duration = (Label) scene.lookup("#duration");
                assertTrue(duration.getText().contains("2.60"));
                ((RadioButton) scene.lookup("#WALK")).fire();
                assertTrue(duration.getText().contains("0.70"));
                var zoom = (Slider) scene.lookup("#zoom");
                var size = (Slider) scene.lookup("#size");
                var heading = (Slider) scene.lookup("#heading");
                assertStableLabelPositions((Button) scene.lookup("#reset"), size, zoom, heading);
                zoom.setValue(100);
                heading.setValue(90);
                assertTrue(duration.getText().contains("0.70"));
                size.setValue(128);
                assertTrue(duration.getText().contains("1.40"));
                var background = (ChoiceBox<?>) scene.lookup("#backdrop");
                background.getSelectionModel().select(2);
                scene.getRoot().layout();
                assertEquals(1, ((javafx.scene.layout.Region) canvas.getParent()).getBackground().getImages().size());

                ((Button) scene.lookup("#reset")).fire();
                assertEquals(64, size.getValue());
                assertEquals(400, zoom.getValue());
                assertEquals(154, heading.getValue());
                assertEquals(0, background.getSelectionModel().getSelectedIndex());
                assertTrue(duration.getText().contains("0.70"));

                // Save the workspace next to other build outputs for visual inspection.
                var snapshot = scene.snapshot(null);
                int width = (int) snapshot.getWidth();
                int height = (int) snapshot.getHeight();
                int[] pixels = new int[width * height];
                snapshot.getPixelReader().getPixels(0, 0, width, height,
                        PixelFormat.getIntArgbInstance(), pixels, 0, width);
                var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                output.setRGB(0, 0, width, height, pixels, 0, width);
                ImageIO.write(output, "png", new File("target/preview-workspace.png"));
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

    private static void assertStableLabelPositions(Button reset, Slider... sliders) {
        for (Slider slider : sliders) {
            Node value = slider.getParent().lookup(".value");
            focusAndLayout(reset);
            double before = value.localToScene(0, 0).getY();
            focusAndLayout(slider);
            assertEquals(before, value.localToScene(0, 0).getY(), slider.getId());
        }
    }

    private static void focusAndLayout(Node control) {
        control.requestFocus();
        var root = control.getScene().getRoot();
        root.applyCss();
        root.layout();
        assertEquals(control, control.getScene().getFocusOwner());
    }
}
