package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.qr.QrCodeEncoder;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.Decoder;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Decode the actual public matrix, including its coordinate order and error correction level.
 *
 * @author Simon Tian
 */
class QrCodeEncoderTest {
    static String decode(LoginQrCode code) throws Exception {
        var bits = new BitMatrix(code.size());
        for (int y = 0; y < code.size(); y++) {
            for (int x = 0; x < code.size(); x++) {
                if (code.isBlack(x, y)) bits.set(x, y);
            }
        }
        var decoded = new Decoder().decode(bits);
        assertEquals("M", decoded.getECLevel());
        return decoded.getText();
    }

    @Test
    void roundTripsUtf8WithoutScalingOrPadding() throws Exception {
        String content = "https://example.invalid/fixture?label=Gr\u00fc\u00dfe&data=%2B";
        var matrix = QrCodeEncoder.encode(content);
        assertTrue(matrix.isBlack(0, 0));
        assertEquals(content, decode(matrix));
    }

    @Test
    void hidesWriterErrors() {
        var error = assertThrows(LoginException.class, () -> QrCodeEncoder.encode("private".repeat(500)));
        assertEquals(LoginException.Reason.PROTOCOL, error.reason());
        assertNull(error.getCause());
    }
}
