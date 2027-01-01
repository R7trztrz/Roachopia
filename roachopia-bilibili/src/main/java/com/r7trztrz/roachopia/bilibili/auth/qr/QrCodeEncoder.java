package com.r7trztrz.roachopia.bilibili.auth.qr;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Produces one module per cell without a quiet zone. No image toolkit or files are involved.
 *
 * @author Simon Tian
 */
public final class QrCodeEncoder {
    private static final Map<EncodeHintType, Object> HINTS = Map.of(
            EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name(),
            EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN, 0);

    private QrCodeEncoder() {}

    public static LoginQrCode encode(String content) {
        try {
            var matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 1, 1, HINTS);
            int size = matrix.getWidth();
            boolean[] modules = new boolean[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    modules[y * size + x] = matrix.get(x, y);
                }
            }
            return new LoginQrCode(size, modules);
        } catch (WriterException | IllegalArgumentException invalid) {
            throw new LoginException(LoginException.Reason.PROTOCOL);
        }
    }
}
