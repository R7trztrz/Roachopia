package com.r7trztrz.roachopia.desktop.asset;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ShopAnimations;
import com.r7trztrz.roachopia.desktop.config.JsonConfig;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;

import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.function.Function;

/**
 * Artwork for one shop. The overlay supplies its existing tool pack, so browsing
 * never reloads the toolbar icons or alters the equipment textures.
 *
 * @author Simon Tian
 */
public final class ShopAssets {
    private final ToolAssets tools;
    private final ShopAnimations animations;
    private final Image host;
    private final Image lock;
    private final EnumMap<ToolId, Image> silhouettes = new EnumMap<>(ToolId.class);

    public ShopAssets(ToolAssets tools) throws IOException {
        this(tools, ShopAssets.class::getResourceAsStream);
    }

    ShopAssets(ToolAssets tools, Function<String, InputStream> resources) throws IOException {
        this.tools = tools;
        animations = JsonConfig.read(resources, "/assets/shop/animation.json", ShopAnimations.class);
        host = TextureLoader.required(resources, "/assets/shop/rochi.png");
        lock = TextureLoader.required(resources, "/assets/shop/lock.png");
    }

    public ShopAnimations animations() {
        return animations;
    }

    public Image host() {
        return host;
    }

    public Image lock() {
        return lock;
    }

    public Image television() {
        return tools.icon(ToolVisuals.Icon.SHOP);
    }

    public Image coin() {
        return tools.icon(ToolVisuals.Icon.COIN);
    }

    public Image product(ToolId id) {
        return tools.image(id);
    }

    /** Generate only on first use, preserving the alpha of every antialiased edge. */
    public Image silhouette(ToolId id) {
        return silhouettes.computeIfAbsent(id, key -> {
            var source = product(key);
            var reader = source.getPixelReader();
            int width = (int) source.getWidth();
            int height = (int) source.getHeight();
            var result = new WritableImage(width, height);
            var writer = result.getPixelWriter();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    writer.setArgb(x, y, reader.getArgb(x, y) & 0xff000000);
                }
            }
            return result;
        });
    }
}
