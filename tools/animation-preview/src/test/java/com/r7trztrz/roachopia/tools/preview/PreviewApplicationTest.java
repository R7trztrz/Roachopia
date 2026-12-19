package com.r7trztrz.roachopia.tools.preview;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Slider;
import javafx.scene.image.PixelFormat;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
                checkMotion(scene, canvas);
                ((RadioButton) scene.lookup("#WALK")).fire();
                checkMotion(scene, canvas);
                checkShortcuts(scene);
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

                checkTurn(scene, canvas, duration);
                ((RadioButton) scene.lookup("#RUN")).fire();
                assertFalse(scene.lookup("#turn-direction").getParent().isVisible());
                assertTrue(duration.getText().contains("0.37"));
                checkMotion(scene, canvas);
                size.setValue(128);
                assertTrue(duration.getText().contains("0.73"));
                size.setValue(64);
                ((RadioButton) scene.lookup("#BRAKE")).fire();
                assertTrue(duration.getText().contains("0.15"));
                checkMotion(scene, canvas);
                ((RadioButton) scene.lookup("#STARTLE")).fire();
                assertTrue(duration.getText().contains("0.25"));
                checkMotion(scene, canvas);
                ((RadioButton) scene.lookup("#FLY")).fire();
                assertTrue(duration.getText().contains("1.75"));
                checkMotion(scene, canvas);
                ((Slider) scene.lookup("#seek")).setValue(0.5);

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

    private static void checkTurn(Scene scene, Canvas canvas, Label duration) {
        var turn = (RadioButton) scene.lookup("#TURN");
        var seek = (Slider) scene.lookup("#seek");
        var direction = (ChoiceBox<?>) scene.lookup("#turn-direction");
        var angle = (Slider) scene.lookup("#turn-angle");
        var speed = (Slider) scene.lookup("#turn-speed");
        assertFalse(direction.getParent().isVisible());
        turn.fire();
        assertTrue(direction.getParent().isVisible());
        assertTrue(duration.getText().contains("0.25"));
        int[] start = pixels(canvas);
        seek.setValue(0.5);
        int[] right = pixels(canvas);
        assertFalse(Arrays.equals(start, right));
        direction.getSelectionModel().selectLast();
        assertFalse(Arrays.equals(right, pixels(canvas)));
        angle.setValue(180);
        assertTrue(duration.getText().contains("0.50"));
        speed.setValue(180);
        assertTrue(duration.getText().contains("1.00"));
        assertEquals(0.5, seek.getValue());
        ((Button) scene.lookup("#reset")).fire();
        assertEquals(90, angle.getValue());
        assertEquals(360, speed.getValue());
        assertEquals(0, direction.getSelectionModel().getSelectedIndex());
        assertTrue(Arrays.equals(right, pixels(canvas)));
    }

    private static void checkMotion(Scene scene, Canvas canvas) {
        Slider seek = (Slider) scene.lookup("#seek");
        assertEquals(0, seek.getValue());
        int[] start = pixels(canvas);
        var play = (Button) scene.lookup("#play");
        play.fire();
        assertEquals("暂停", play.getText());
        seek.setValue(0.25);
        assertEquals("播放", play.getText());
        assertFalse(Arrays.equals(start, pixels(canvas)), "Expected a distinct quarter-cycle pose");
        seek.setValue(1);
        assertTrue(Arrays.equals(start, pixels(canvas)), "Loop endpoints must match");
    }

    private static int[] pixels(Canvas canvas) {
        canvas.getScene().getRoot().layout();
        var frame = canvas.snapshot(null, null);
        int width = (int) frame.getWidth();
        int height = (int) frame.getHeight();
        int[] data = new int[width * height];
        frame.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), data, 0, width);
        return data;
    }

    private static void checkShortcuts(Scene scene) {
        Slider seek = (Slider) scene.lookup("#seek");
        var zoom = (Slider) scene.lookup("#zoom");
        zoom.setValue(200);
        key(scene, KeyCode.DIGIT0);
        assertEquals(400, zoom.getValue());
        key(scene, KeyCode.HOME);
        assertEquals(0, seek.getValue());
        key(scene, KeyCode.RIGHT);
        assertEquals(1.0 / 42, seek.getValue(), 1e-10);
        key(scene, KeyCode.LEFT);
        assertEquals(0, seek.getValue());
        key(scene, KeyCode.L);
        key(scene, KeyCode.LEFT);
        assertEquals(0, seek.getValue());
        key(scene, KeyCode.L);
        key(scene, KeyCode.F5);
        var play = (Button) scene.lookup("#play");
        assertEquals("暂停", play.getText());
        key(scene, KeyCode.SPACE);
        assertEquals("播放", play.getText());
    }

    private static void key(Scene scene, KeyCode code) {
        scene.getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code,
                false, false, false, false));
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
