package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import javafx.application.Platform;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the actual JavaFX composite and saves transparent previews for visual review.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class RoachRendererTest {
    @Test
    void paintsRestingPoseAndPreservesSharedCanvas() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var assets = new RoachAssets();
            var renderer = new RoachRenderer(assets, RoachAssets.COMMON);
            int size = assets.rig().designSize();
            Canvas canvas = new Canvas(size, size);
            var graphics = canvas.getGraphicsContext2D();
            graphics.setStroke(Color.BLUE);
            graphics.setLineWidth(3);
            graphics.setFill(Color.LIME);
            graphics.fillRect(0, 0, 4, 4);
            renderer.render(graphics);
            assertEquals(Color.BLUE, graphics.getStroke());
            assertEquals(3, graphics.getLineWidth());
            var pixels = snapshot(canvas).getPixelReader();
            assertEquals(Color.LIME, pixels.getColor(1, 1));
            assertEquals(Color.TRANSPARENT, pixels.getColor(500, 500));

            // Probe the interior of each feature, away from antialiased edges.
            var ink = Color.web("#231f20");
            assertEquals(ink, pixels.getColor(97, 314));
            assertEquals(ink, pixels.getColor(187, 297));
            assertEquals(ink, pixels.getColor(142, 329));
            assertEquals(Color.web("#fff7e6"), pixels.getColor(150, 280));
            assertEquals(Color.web("#c69770"), pixels.getColor(275, 150));
            assertEquals(Color.web("#c69770"), pixels.getColor(320, 220));
            assertEquals(Color.web("#916851"), pixels.getColor(280, 345));
            for (var leg : assets.rig().legs().segments()) {
                assertEquals(ink, pixels.getColor((int) leg.tip().x(), (int) leg.tip().y()));
            }
            for (var curve : assets.rig().head().antennae().curves()) {
                assertEquals(ink, pixels.getColor((int) curve.tip().x(), (int) curve.tip().y()));
            }
            assertEquals(Color.web("#fff7e6"), pixels.getColor(15, 146));
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void rendersAtDesignAndDefaultSizes() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var assets = new RoachAssets();
            var renderer = new RoachRenderer(assets, RoachAssets.COMMON);
            for (int size : new int[]{assets.rig().designSize(), assets.rig().defaultSize()}) {
                var canvas = new Canvas(size, size);
                var graphics = canvas.getGraphicsContext2D();
                renderer.renderAt(graphics, size / 2.0, size / 2.0, size, assets.rig().forwardAngle());
                var image = snapshot(canvas);
                assertEquals(Color.TRANSPARENT, image.getPixelReader().getColor(0, 0));
                assertEquals(1.0, image.getPixelReader().getColor(size / 2, size / 2).getOpacity());
                writePreview(image, Integer.toString(size));
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void facesEightHeadingsOnOneCanvas() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var renderer = new RoachRenderer(new RoachAssets(), RoachAssets.COMMON);
            var canvas = new Canvas(720, 400);
            var graphics = canvas.getGraphicsContext2D();
            graphics.setTextAlign(TextAlignment.CENTER);
            graphics.setFont(Font.font(16));
            graphics.setFill(Color.web("#324960"));
            for (int i = 0; i < 8; i++) {
                int x = 90 + i % 4 * 180;
                int y = 88 + i / 4 * 200;
                renderer.renderAt(graphics, x, y, 128, i * 45);
                graphics.fillText(i * 45 + "°", x, y + 93);
            }
            var image = snapshot(canvas);
            writePreview(image, "headings");
            var pixels = image.getPixelReader();
            for (int i = 0; i < 8; i++) {
                int x = 90 + i % 4 * 180;
                int y = 88 + i / 4 * 200;
                // Sample the face ahead of the pivot and the wing behind it.
                double angle = Math.toRadians(i * 45);
                int dx = (int) Math.round(25 * Math.cos(angle));
                int dy = (int) Math.round(25 * Math.sin(angle));
                assertEquals(Color.web("#fff7e6"), pixels.getColor(x + dx, y + dy));
                assertEquals(Color.web("#c69770"), pixels.getColor(x - dx, y - dy));
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void scalesAroundTheRequestedCenterAndRestoresCallerTransform() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var renderer = new RoachRenderer(new RoachAssets(), RoachAssets.COMMON);
            var canvas = new Canvas(720, 200);
            var graphics = canvas.getGraphicsContext2D();
            graphics.translate(10, 8);
            graphics.setTextAlign(TextAlignment.CENTER);
            graphics.setFont(Font.font(16));
            graphics.setFill(Color.web("#324960"));
            int[] sizes = {32, 64, 96, 128};
            for (int i = 0; i < sizes.length; i++) {
                renderer.renderAt(graphics, 80 + i * 180, 80, sizes[i], i % 2 == 0 ? -360 : 720);
                assertEquals(10, graphics.getTransform().getTx(), 1e-9);
                assertEquals(8, graphics.getTransform().getTy(), 1e-9);
                assertEquals(1, graphics.getTransform().getMxx(), 1e-9);
                graphics.fillText(sizes[i] + " px", 80 + i * 180, 173);
            }
            var image = snapshot(canvas);
            writePreview(image, "sizes");
            for (int i = 0; i < sizes.length; i++) {
                int x = 90 + i * 180;
                var pixels = image.getPixelReader();
                assertEquals(1.0, pixels.getColor(x + sizes[i] / 4, 88).getOpacity());
                assertEquals(Color.TRANSPARENT, pixels.getColor(x + sizes[i] / 2, 88));
            }
            assertThrows(IllegalArgumentException.class, () -> renderer.renderAt(graphics, 0, 0, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> renderer.renderAt(graphics, 0, 0, 64, Double.NaN));
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void rendersTheWholePopulationAndClearsOldPositions() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var canvas = new Canvas(720, 400);
            var renderer = new GameRenderer(canvas, new RoachAssets());
            var world = new GameWorld(720, 400, GameWorldConfig.DEFAULT, new Random(42));
            for (int i = 0; i < 8; i++) {
                world.spawnRoach().orElseThrow();
            }
            for (int i = 0; i < 120; i++) {
                world.update(1.0 / 60);
            }
            renderer.render(world);
            var image = snapshot(canvas);
            writePreview(image, "world");
            for (var roach : world.roaches()) {
                int x = (int) roach.x();
                int y = (int) roach.y();
                assertTrue(image.getPixelReader().getColor(x, y).isOpaque());
                assertEquals(160, roach.distanceTraveled(), 1e-8);
            }

            // Move all residents away from their original positions in a controlled layout.
            for (int i = 0; i < world.roaches().size(); i++) {
                world.roaches().get(i).reposition(80 + 80 * i, 50, 90);
            }
            renderer.render(world);
            world.update(1);
            renderer.render(world);
            var pixels = snapshot(canvas).getPixelReader();
            for (int x = 80; x <= 640; x += 80) {
                assertEquals(Color.TRANSPARENT, pixels.getColor(x, 50));
                assertTrue(pixels.getColor(x, 130).isOpaque());
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void worldAnimatesAtFixedScreenCoordinatesAndBlendsBothDirections() throws Exception {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Canvas canvas = new Canvas(256, 256);
            var renderer = new GameRenderer(canvas, new RoachAssets());
            var world = new GameWorld(512, 512, new GameWorldConfig(1, 128), new Random(42));
            var roach = world.spawnRoach().orElseThrow();
            roach.reposition(128, 128, 0);
            world.update(0.01);
            roach.reposition(128, 128, 0);
            int[] start = renderPixels(renderer, world, canvas);

            // Cancel world translation to isolate movement of the rig itself.
            world.update(0.175);
            roach.reposition(128, 128, 0);
            int[] walking = renderPixels(renderer, world, canvas);
            assertFalse(Arrays.equals(start, walking));
            roach.stopWalking();
            assertArrayEquals(walking, renderPixels(renderer, world, canvas));
            world.update(0.12);
            int[] idle = renderPixels(renderer, world, canvas);
            assertFalse(Arrays.equals(walking, idle));
            world.update(0.65);
            int[] breathing = renderPixels(renderer, world, canvas);
            assertFalse(Arrays.equals(idle, breathing));
            roach.startWalking();
            assertArrayEquals(breathing, renderPixels(renderer, world, canvas));
            world.update(0.12);
            roach.reposition(128, 128, 0);
            assertFalse(Arrays.equals(breathing, renderPixels(renderer, world, canvas)));
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    private int[] renderPixels(GameRenderer renderer, GameWorld world, Canvas canvas) {
        renderer.render(world);
        var image = snapshot(canvas);
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return pixels;
    }

    private WritableImage snapshot(Canvas canvas) {
        var parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return canvas.snapshot(parameters, null);
    }

    private void writePreview(WritableImage image, String name) throws IOException {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        output.setRGB(0, 0, width, height, pixels, 0, width);
        assertTrue(ImageIO.write(output, "png", Path.of("target", "roach-" + name + ".png").toFile()));
    }
}
