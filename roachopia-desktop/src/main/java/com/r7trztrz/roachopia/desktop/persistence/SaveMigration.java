package com.r7trztrz.roachopia.desktop.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Upgrades a private copy before strict binding and domain validation.
 *
 * @author Simon Tian
 */
public final class SaveMigration {
    private SaveMigration() {
    }

    static JsonNode current(JsonNode root) throws IOException {
        try {
            return migrate(root, PlayerSave.VERSION, Map.of(1, SaveMigration::addOrigins));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid legacy save", invalid);
        }
    }

    /** Old vacuum loads contained no evidence of who spawned the individual. */
    private static JsonNode addOrigins(JsonNode document) {
        for (var slot : document.path("vacuumStorage")) {
            if (!slot.isArray()) {
                continue;
            }
            for (var node : slot) {
                if (node instanceof ObjectNode body) {
                    // A v1 document carrying a v2 field must not inject an unverified attribution.
                    if (body.has("origin")) {
                        throw new IllegalArgumentException("Unexpected origin in v1 player save");
                    }
                    body.putObject("origin").put("trigger", "UNKNOWN").put("platform", "").put("userId", "");
                }
            }
        }
        return ((ObjectNode) document).put("schemaVersion", 2);
    }

    /** Each step is keyed by its input version and must produce exactly the next schema. */
    static JsonNode migrate(JsonNode root, int target, Map<Integer, UnaryOperator<JsonNode>> steps)
            throws IOException {
        int version = versionOf(root);
        if (version > target || version < 1) {
            throw new UnsupportedVersionException(Integer.toString(version));
        }
        JsonNode document = version == target ? root : root.deepCopy();
        while (version < target) {
            var step = steps.get(version);
            if (step == null) {
                throw new UnsupportedVersionException(Integer.toString(version));
            }
            document = step.apply(document);
            if (document == null || versionOf(document) != version + 1) {
                throw new UnsupportedVersionException("invalid migration from " + version);
            }
            version++;
        }
        return document;
    }

    private static int versionOf(JsonNode root) throws IOException {
        var version = root.path("schemaVersion");
        if (!version.isIntegralNumber()) {
            throw new IOException("Missing or non-integral player save version");
        }
        if (!version.canConvertToInt()) {
            throw new UnsupportedVersionException(version.asText());
        }
        return version.intValue();
    }

    /**
     * An unsupported document must never enter corruption recovery.
     *
     * @author Simon Tian
     */
    public static final class UnsupportedVersionException extends IOException {
        UnsupportedVersionException(String version) {
            super("Unsupported player save version: " + version);
        }
    }
}
