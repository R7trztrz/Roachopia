package com.r7trztrz.roachopia.desktop.asset;

import javafx.scene.image.Image;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Function;

/**
 * Validates the shared texture format for bundled game artwork.
 *
 * @author Simon Tian
 */
final class TextureLoader {
    private TextureLoader() {
    }

    static Image required(Function<String, InputStream> resources, String path) throws IOException {
        try (var input = resources.apply(path)) {
            if (input == null) {
                throw new IOException("Missing required texture: " + path);
            }
            return decode(input, path);
        }
    }

    /** Optional packs handle absent resources before decoding and close their own stream. */
    static Image decode(InputStream input, String path) throws IOException {
        var image = new Image(input);
        if (image.isError() || image.getWidth() != 256 || image.getHeight() != 256) {
            throw new IOException("Expected a valid 256 x 256 texture: " + path, image.getException());
        }
        return image;
    }
}
