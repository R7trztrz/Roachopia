package com.r7trztrz.roachopia.desktop.asset;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import javafx.scene.image.Image;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Loads bundled roach artwork once per desktop session. Use on one thread
 * and resolve packs before drawing frames.
 *
 * @author Simon Tian
 */
public final class RoachAssets {
    public static final String COMMON = "roachopia:common";
    private static final String ROOT = "/assets/roaches/";
    private static final String RIG = ROOT + "common/rig.json";

    private final Function<String, InputStream> resources;
    private final RoachRig rig;
    private final Map<String, Map<String, Image>> packs = new HashMap<>();

    public RoachAssets() throws IOException {
        this(RoachAssets.class::getResourceAsStream);
    }

    RoachAssets(Function<String, InputStream> resources) throws IOException {
        this.resources = resources;
        try (InputStream input = resources.apply(RIG)) {
            if (input == null) {
                throw new IOException("Missing rig");
            }
            rig = JsonMapper.builder()
                    .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                            DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                            DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                            DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .build().readValue(input, RoachRig.class);
            if (rig == null) {
                throw new IOException("Empty rig");
            }
        } catch (IOException error) {
            throw new IOException("Cannot load " + RIG + ": " + error.getMessage(), error);
        }
        textures(COMMON);
    }

    public RoachRig rig() {
        return rig;
    }

    /** Returns a complete read-only pack. Absent overrides reuse the common Image instances. */
    public Map<String, Image> textures(String packId) throws IOException {
        if (!packId.matches("roachopia:[a-z0-9][a-z0-9-]*")) {
            throw new IllegalArgumentException("Invalid bundled pack ID: " + packId);
        }
        var cached = packs.get(packId);
        if (cached != null) {
            return cached;
        }
        String folder = ROOT + packId.substring(packId.indexOf(':') + 1) + "/";
        Map<String, Image> result = new HashMap<>();
        for (String name : rig.texturePaths()) {
            if (!name.matches("[a-z0-9-]+/[a-z0-9-]+[.]png")) {
                throw new IOException("Invalid texture path in " + RIG + ": " + name);
            }
            String path = folder + name;
            try (InputStream input = resources.apply(path)) {
                if (input == null) {
                    if (COMMON.equals(packId)) {
                        throw new IOException("Missing required texture: " + path);
                    }
                    result.put(name, packs.get(COMMON).get(name));
                } else {
                    Image image = new Image(input);
                    if (image.isError() || image.getWidth() != 256 || image.getHeight() != 256) {
                        throw new IOException("Expected a valid 256 x 256 texture: " + path, image.getException());
                    }
                    result.put(name, image);
                }
            }
        }
        // Publish only after the whole pack has passed validation.
        var complete = Map.copyOf(result);
        packs.put(packId, complete);
        return complete;
    }
}
