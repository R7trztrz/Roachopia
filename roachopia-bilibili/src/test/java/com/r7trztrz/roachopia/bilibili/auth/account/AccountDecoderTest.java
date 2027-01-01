package com.r7trztrz.roachopia.bilibili.auth.account;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Missing optional data must not invalidate an otherwise verified account.
 *
 * @author Simon Tian
 */
class AccountDecoderTest {
    @Test
    void identityRequiresLoginAndPositiveIntegralUid() {
        var root = JsonNodeFactory.instance.objectNode();
        var data = root.putObject("data");
        data.put("isLogin", false).put("mid", 1);
        assertThrows(LoginException.class, () -> AccountDecoder.decode(root));
        data.put("isLogin", true).put("mid", 0);
        assertThrows(LoginException.class, () -> AccountDecoder.decode(root));
        data.put("mid", "42");
        assertThrows(LoginException.class, () -> AccountDecoder.decode(root));
        data.put("mid", 42).put("face", "https://invalid.example/a.png");
        var identity = AccountDecoder.decode(root);
        assertEquals("42", identity.userId());
        assertTrue(identity.nickname().isEmpty());
        assertTrue(identity.avatar().isEmpty());
    }

    @Test
    void allowsOnlyPublicAvatarOrigins() {
        String url = "http://i0.hdslb.com/bfs/face/abc.jpg";
        assertEquals("https", AvatarLoader.source(url).orElseThrow().getScheme());
        for (String other : new String[]{url + "?secret=1", url + "#x", url.replace("i0", "user@i0"),
                url.replace(".com", ".com.invalid"), url.replace("jpg", "gif"), url.replace(".com", ".com:8443")}) {
            assertTrue(AvatarLoader.source(other).isEmpty());
        }
    }

    @Test
    void enforcesImageFormatByteAndDimensionLimits() throws Exception {
        for (String format : new String[]{"png", "jpeg", "gif"}) {
            for (int width : new int[]{2048, 2049}) {
                var bytes = new ByteArrayOutputStream();
                try (var output = new MemoryCacheImageOutputStream(bytes)) {
                    ImageIO.write(new BufferedImage(width, 2, BufferedImage.TYPE_INT_RGB), format, output);
                }
                assertEquals(width == 2048 && !format.equals("gif"), AvatarLoader.supported(bytes.toByteArray()));
            }
        }
        assertFalse(AvatarLoader.supported(new byte[2 * 1024 * 1024 + 1]));
        assertFalse(AvatarLoader.supported(new byte[]{1, 2, 3}));
    }
}
