package com.r7trztrz.roachopia.tools.login;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;
import javafx.scene.image.PixelFormat;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * All rendering checks use synthetic, non-login payloads.
 *
 * @author Simon Tian
 */
class QrRendererTest {
    private static final String PAYLOAD = "https://example.invalid/preview?test=" + "x".repeat(108);

    static LoginQrCode fixture() throws WriterException {
        var matrix = new QRCodeWriter().encode(PAYLOAD, BarcodeFormat.QR_CODE, 1, 1,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 0));
        int size = matrix.getWidth();
        boolean[] modules = new boolean[size * size];
        for (int i = 0; i < modules.length; i++) modules[i] = matrix.get(i % size, i / size);
        return new LoginQrCode(size, modules);
    }

    @Test
    void preservesFourModulesOnBothSidesAtEverySupportedSize() {
        for (int n = 21; n <= 177; n += 4) {
            int scale = QrRenderer.scale(n);
            assertTrue(scale >= 1);
            assertTrue((256 - n * scale) / 2 >= 4 * scale);
            assertTrue((n + 8) * (scale + 1) > 256);
        }
    }

    @Test
    void renderedPixelsAreBinaryAndDecodeToTheOriginalPayload() throws Exception {
        var code = fixture();
        var image = QrRenderer.render(code);
        assertEquals(256, image.getWidth());
        assertEquals(256, image.getHeight());
        int[] pixels = new int[256 * 256];
        image.getPixelReader().getPixels(0, 0, 256, 256, PixelFormat.getIntArgbInstance(), pixels, 0, 256);
        int margin = QrRenderer.scale(code.size()) * 4;
        for (int i = 0; i < pixels.length; i++) {
            assertTrue(pixels[i] == 0xffffffff || pixels[i] == 0xff000000);
            int x = i % 256;
            int y = i / 256;
            if (Math.min(Math.min(x, 255 - x), Math.min(y, 255 - y)) < margin) assertEquals(0xffffffff, pixels[i]);
        }
        var bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(256, 256, pixels)));
        assertEquals(PAYLOAD, new QRCodeReader().decode(bitmap).getText());
    }
}
