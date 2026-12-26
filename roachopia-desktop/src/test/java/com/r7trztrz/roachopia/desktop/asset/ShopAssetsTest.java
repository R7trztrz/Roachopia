package com.r7trztrz.roachopia.desktop.asset;

import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the shipped shop images and their derived silhouettes without a window.
 *
 * @author Simon Tian
 */
class ShopAssetsTest {
    @Test
    void sharesTheOverlayPackAndLoadsOnlyShopSpecificArt() throws IOException {
        var tools = new ToolAssets();
        var shop = new ShopAssets(tools);
        assertSame(tools.icon(ToolVisuals.Icon.SHOP), shop.television());
        assertSame(tools.icon(ToolVisuals.Icon.COIN), shop.coin());
        assertEquals(0xff68bf99, shop.host().getPixelReader().getArgb(90, 64));
        assertEquals(0xffa89478, shop.lock().getPixelReader().getArgb(128, 160));
        assertEquals(0, shop.lock().getPixelReader().getArgb(128, 64) >>> 24);
    }

    @Test
    void cachesPureBlackCopiesWithoutChangingToolTextures() throws IOException {
        var tools = new ToolAssets();
        var shop = new ShopAssets(tools);
        for (var id : ToolId.values()) {
            var original = tools.image(id);
            var mask = shop.silhouette(id);
            assertSame(mask, shop.silhouette(id));
            assertSame(original, shop.product(id));
            assertNotSame(original, mask);
            var source = original.getPixelReader();
            var pixels = mask.getPixelReader();
            boolean hasColor = false;
            for (int y = 0; y < original.getHeight(); y++) {
                for (int x = 0; x < original.getWidth(); x++) {
                    int argb = source.getArgb(x, y);
                    hasColor |= (argb & 0x00ffffff) != 0;
                    assertEquals(argb & 0xff000000, pixels.getArgb(x, y));
                }
            }
            assertTrue(hasColor, id.name());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"180|-1", "0.96|1.9", "1.07|0", "1500|0", "850|false"})
    void rejectsInvalidAnimationParameters(String mutation) throws IOException {
        String resource = "/assets/shop/animation.json";
        try (var input = getClass().getResourceAsStream(resource)) {
            assertNotNull(input);
            var encoding = java.nio.charset.StandardCharsets.UTF_8;
            String source = new String(input.readAllBytes(), encoding);
            String invalid = source.replace(mutation.substring(0, mutation.indexOf('|')),
                    mutation.substring(mutation.indexOf('|') + 1));
            assertNotEquals(source, invalid);
            var error = assertThrows(IOException.class, () -> new ShopAssets(new ToolAssets(), path ->
                    resource.equals(path) ? new ByteArrayInputStream(invalid.getBytes(encoding))
                            : getClass().getResourceAsStream(path)));
            assertTrue(error.getMessage().contains(resource));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"rochi.png", "lock.png", "animation.json"})
    void reportsMissingAndInvalidImages(String file) throws IOException {
        var tools = new ToolAssets();
        var missing = assertThrows(IOException.class, () -> new ShopAssets(tools, path ->
                path.endsWith(file) ? null : getClass().getResourceAsStream(path)));
        assertTrue(missing.getMessage().contains(file));
        var invalid = assertThrows(IOException.class, () -> new ShopAssets(tools, path ->
                path.endsWith(file) ? new ByteArrayInputStream(new byte[0]) : getClass().getResourceAsStream(path)));
        assertTrue(invalid.getMessage().contains(file));
    }
}
