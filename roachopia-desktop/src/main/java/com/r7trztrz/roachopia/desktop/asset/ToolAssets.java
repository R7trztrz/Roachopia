package com.r7trztrz.roachopia.desktop.asset;

import com.r7trztrz.roachopia.core.combat.LaserSight;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.config.JsonConfig;
import javafx.scene.image.Image;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Loads the bundled tool textures once for use by the toolbar and canvas.
 *
 * @author Simon Tian
 */
public final class ToolAssets {
    private static final String ROOT = "/assets/tools/";
    private final ToolVisuals visuals;
    private final ToolAnimations animations;
    private final LaserSight laserSight;
    private final Map<String, Image> textures = new HashMap<>();

    public ToolAssets() throws IOException {
        this(ToolAssets.class::getResourceAsStream);
    }

    ToolAssets(Function<String, InputStream> resources) throws IOException {
        visuals = JsonConfig.read(resources, ROOT + "visuals.json", ToolVisuals.class);
        animations = JsonConfig.read(resources, ROOT + "animation.json", ToolAnimations.class);
        var gun = visual(ToolId.CHAIN_STUN_GUN);
        laserSight = new LaserSight(gun.pointerOffset().x(), gun.pointerOffset().y(),
                gun.width() * (1 - gun.hotspot().x()));
        for (var visual : visuals.tools().values()) {
            load(resources, visual.image());
        }
        for (String path : visuals.foreground().values()) {
            load(resources, path);
        }
        for (String path : visuals.icons().values()) {
            load(resources, path);
        }
    }

    private void load(Function<String, InputStream> resources, String name) throws IOException {
        if (textures.containsKey(name)) {
            return;
        }
        String path = ROOT + name;
        try (var input = resources.apply(path)) {
            if (input == null) {
                throw new IOException("Missing tool texture: " + path);
            }
            var image = new Image(input);
            if (image.isError() || image.getWidth() != 256 || image.getHeight() != 256) {
                throw new IOException("Expected a valid 256 x 256 texture: " + path, image.getException());
            }
            textures.put(name, image);
        }
    }

    public LaserSight laserSight() {
        return laserSight;
    }

    public ToolVisuals.Geometry geometry() {
        return visuals.geometry();
    }

    public ToolAnimations animations() {
        return animations;
    }

    public ToolVisuals.Visual visual(ToolId id) {
        return visuals.tools().get(id);
    }

    public Image image(ToolId id) {
        return textures.get(visual(id).image());
    }

    /** Redraw this layer above carried objects using the same transform as the base. */
    public Optional<Image> foreground(ToolId id) {
        return Optional.ofNullable(visuals.foreground().get(id)).map(textures::get);
    }

    public Image icon(ToolVisuals.Icon icon) {
        return textures.get(visuals.icons().get(icon));
    }
}
