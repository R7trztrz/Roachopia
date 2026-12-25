package com.r7trztrz.roachopia.tools.preview;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Slider;
import javafx.scene.image.PixelFormat;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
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

                checkCombat(scene, canvas);
                checkInteractions(scene);
                saveWorkspace(scene, "workspace");
            } finally {
                stage.close();
            }
            return null;
        });
        Platform.startup(scenario);
        try {
            scenario.get(35, TimeUnit.SECONDS);
        } finally {
            Platform.exit();
        }
    }

    private static void saveWorkspace(Scene scene, String name) throws Exception {
        var snapshot = scene.snapshot(null);
        int width = (int) snapshot.getWidth();
        int height = (int) snapshot.getHeight();
        int[] pixels = new int[width * height];
        snapshot.getPixelReader().getPixels(0, 0, width, height,
                PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        output.setRGB(0, 0, width, height, pixels, 0, width);
        ImageIO.write(output, "png", new File("target/preview-" + name + ".png"));
    }

    private static void mouse(Node surface, javafx.event.EventType<MouseEvent> type, double x, double y) {
        var point = surface.localToScene(x, y);
        surface.fireEvent(new MouseEvent(type, point.getX(), point.getY(), 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, type != MouseEvent.MOUSE_RELEASED,
                false, false, false, false, false, null));
    }

    private static void checkInteractions(Scene scene) throws Exception {
        var seek = (Slider) scene.lookup("#seek");
        for (var category : new String[]{"cleaning", "collection"}) {
            ((Button) scene.lookup("#" + category)).fire();
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            var result = (Label) scene.lookup("#kills");
            var ids = category.equals("cleaning")
                    ? new String[]{"TISSUE", "SPONGE", "BRUSH", "CLEANING_SPRAY", "ELECTRIC_SCRUBBER"}
                    : new String[]{"TWEEZERS", "TONGS", "SCOOP", "HAND_VACUUM", "POWER_VACUUM"};
            for (var id : ids) {
                ((RadioButton) scene.lookup("#" + id)).fire();
                seek.setValue(0);
                String initial = result.getText();
                seek.setValue(.45);
                String middle = result.getText();
                if (category.equals("collection") && !id.endsWith("VACUUM")) {
                    assertFalse(middle.contains("携带  0"), id);
                }
                if (id.equals("POWER_VACUUM")) {
                    seek.setValue(.675);
                } else if (id.equals("CLEANING_SPRAY")) {
                    seek.setValue(.20);
                } else if (id.equals("ELECTRIC_SCRUBBER")) {
                    seek.setValue(.27);
                }
                saveWorkspace(scene, id);
                seek.setValue(1);
                if (category.equals("cleaning")) {
                    assertEquals("污渍  0   ·   耐久  0", result.getText(), id);
                } else if (id.equals("POWER_VACUUM")) {
                    assertEquals("机内  3   ·   罐  1", result.getText());
                } else if (id.equals("HAND_VACUUM")) {
                    assertEquals("机内  10   ·   罐  0", result.getText());
                } else {
                    assertEquals(initial, result.getText());
                }
                seek.setValue(.45);
                assertEquals(middle, result.getText(), id);
                seek.setValue(0);
                assertEquals(initial, result.getText(), id);
                var miss = (CheckBox) scene.lookup("#miss");
                miss.fire();
                seek.setValue(.5);
                assertEquals(initial, result.getText(), id);
                miss.fire();
            }
            var manual = (CheckBox) scene.lookup("#manual");
            manual.fire();
            assertTrue(seek.isDisabled());
            assertFalse(scene.lookup("#interaction").isMouseTransparent());
            ((Button) scene.lookup("#reset-scene")).fire();
            scene.getRoot().layout();
            var surface = scene.lookup("#interaction");
            ((Slider) scene.lookup("#tool-zoom")).setValue(130);
            scene.getRoot().layout();
            if (category.equals("collection")) {
                mouse(surface, MouseEvent.MOUSE_PRESSED, 230, 155);
                assertTrue(result.getText().contains("机内  1"), result.getText());
                mouse(surface, MouseEvent.MOUSE_RELEASED, 230, 155);
                scene.getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.E,
                        false, false, false, false));
                assertEquals("机内  0   ·   罐  1", result.getText());
                ((RadioButton) scene.lookup("#TONGS")).fire();
                mouse(surface, MouseEvent.MOUSE_PRESSED, 177, 155);
                assertTrue(result.getText().contains("携带  2"), result.getText());
                mouse(surface, MouseEvent.MOUSE_DRAGGED, 250, 160);
                mouse(surface, MouseEvent.MOUSE_RELEASED, 250, 160);
                assertTrue(result.getText().contains("携带  0"), result.getText());
            } else {
                ((RadioButton) scene.lookup("#TISSUE")).fire();
                mouse(surface, MouseEvent.MOUSE_PRESSED, 200, 155);
                mouse(surface, MouseEvent.MOUSE_DRAGGED, 280, 155);
                mouse(surface, MouseEvent.MOUSE_RELEASED, 280, 155);
                assertTrue(result.getText().contains("耐久  14"), result.getText());
            }
            ((Slider) scene.lookup("#tool-zoom")).setValue(100);
            saveWorkspace(scene, category + "-manual");
            manual.fire();
            assertFalse(seek.isDisabled());
        }
        ((Button) scene.lookup("#characters")).fire();
        scene.getRoot().layout();
    }

    private static void checkCombat(Scene scene, Canvas canvas) throws Exception {
        ((Button) scene.lookup("#combat")).fire();
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        var seek = (Slider) scene.lookup("#seek");
        for (var id : new String[]{"SLIPPER", "SWATTER", "ELECTRIC_SWATTER", "INSECTICIDE", "CHAIN_STUN_GUN"}) {
            ((RadioButton) scene.lookup("#" + id)).fire();
            seek.setValue(0);
            scene.getRoot().layout();
            int[] before = pixels(canvas);
            seek.setValue(.55);
            scene.getRoot().layout();
            assertFalse(Arrays.equals(before, pixels(canvas)), id);
            if (id.equals("ELECTRIC_SWATTER") || id.equals("INSECTICIDE")) {
                saveWorkspace(scene, id);
                var show = (CheckBox) scene.lookup("#show-tool");
                seek.setValue(.28);
                var withTool = pixels(canvas);
                show.fire();
                assertFalse(Arrays.equals(withTool, pixels(canvas)));
                show.fire();
            }
            seek.setValue(1);
            int expected = switch (id) {
                case "ELECTRIC_SWATTER" -> 2;
                case "CHAIN_STUN_GUN" -> 4;
                default -> 1;
            };
            assertEquals("击杀  " + expected + "  只", ((Label) scene.lookup("#kills")).getText(), id);
            assertTrue(scene.lookup("#export-tools").isVisible());
            seek.setValue(0);
            assertEquals("击杀  0  只", ((Label) scene.lookup("#kills")).getText());
        }
        seek.setValue(.30);
        var slider = (Slider) scene.lookup("#param-arcJitter");
        scene.getRoot().layout();
        int[] baseline = pixels(canvas);
        slider.setValue(.18);
        scene.getRoot().layout();
        assertFalse(Arrays.equals(baseline, pixels(canvas)));
        assertEquals(.30, seek.getValue(), 1e-9);
        saveWorkspace(scene, "combat");
        String time = ((Label) scene.lookup("#position")).getText();
        ((Slider) scene.lookup("#param-arcSeconds")).setValue(.85);
        assertEquals(time, ((Label) scene.lookup("#position")).getText());
        ((CheckBox) scene.lookup("#miss")).fire();
        seek.setValue(.5);
        assertEquals("击杀  0  只", ((Label) scene.lookup("#kills")).getText());
        ((Button) scene.lookup("#reset-tools")).fire();
        assertEquals(.065, ((Slider) scene.lookup("#param-arcJitter")).getValue(), 1e-9);
        ((Button) scene.lookup("#characters")).fire();
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        assertTrue(((RadioButton) scene.lookup("#FLY")).isSelected());
        seek.setValue(.5);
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
