package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;
import javafx.scene.image.WritableImage;

import java.util.Arrays;

/**
 * Rasterize black and white pixels directly. Center the symbol with at least four
 * clear modules on every edge, including when the spare pixels are odd.
 *
 * @author Simon Tian
 */
final class QrRenderer {
    static final int SIZE = 256;
    private static final int MARGIN = 4;

    private QrRenderer() {}

    static int scale(int modules) {
        return SIZE / (modules + 2 * MARGIN);
    }

    static WritableImage render(LoginQrCode code) {
        int n = code.size();
        int scale = scale(n);
        int offset = (SIZE - n * scale) / 2;
        int[] pixels = new int[SIZE * SIZE];
        Arrays.fill(pixels, 0xffffffff);
        for (int row = 0; row < n; row++) {
            for (int col = 0; col < n; col++) {
                if (!code.isBlack(col, row)) continue;
                for (int y = 0; y < scale; y++) {
                    int start = (offset + row * scale + y) * SIZE + offset + col * scale;
                    Arrays.fill(pixels, start, start + scale, 0xff000000);
                }
            }
        }
        var image = new WritableImage(SIZE, SIZE);
        image.getPixelWriter().setPixels(0, 0, SIZE, SIZE,
                javafx.scene.image.PixelFormat.getIntArgbInstance(), pixels, 0, SIZE);
        return image;
    }
}
