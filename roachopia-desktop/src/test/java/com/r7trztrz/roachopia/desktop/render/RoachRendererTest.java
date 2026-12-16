package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.desktop.JavaFxExtension;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import javafx.application.Platform;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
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
            var parameters = new SnapshotParameters();
            parameters.setFill(Color.TRANSPARENT);
            var pixels = canvas.snapshot(parameters, null).getPixelReader();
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
                double scale = (double) size / assets.rig().designSize();
                graphics.scale(scale, scale);
                renderer.render(graphics);
                var parameters = new SnapshotParameters();
                parameters.setFill(Color.TRANSPARENT);
                var image = canvas.snapshot(parameters, null);
                assertEquals(Color.TRANSPARENT, image.getPixelReader().getColor(0, 0));
                assertEquals(1.0, image.getPixelReader().getColor(size / 2, size / 2).getOpacity());
                writePreview(image, size);
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    private void writePreview(WritableImage image, int size) throws IOException {
        int[] pixels = new int[size * size];
        image.getPixelReader().getPixels(0, 0, size, size, PixelFormat.getIntArgbInstance(), pixels, 0, size);
        var output = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        output.setRGB(0, 0, size, size, pixels, 0, size);
        assertTrue(ImageIO.write(output, "png", Path.of("target", "roach-" + size + ".png").toFile()));
    }
}
