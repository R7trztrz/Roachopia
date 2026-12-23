package com.r7trztrz.roachopia.tools.preview;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Workspace-local animation edits. Only validated manifests can be exported.
 *
 * @author Simon Tian
 */
final class AnimationDraft {
    private static final JsonMapper JSON = new JsonMapper();
    private final ToolAnimations defaults;
    private ToolAnimations current;
    private ObjectNode tree;

    AnimationDraft(ToolAnimations defaults) {
        this.defaults = defaults;
        reset();
    }

    void reset() {
        current = defaults;
        tree = JSON.valueToTree(defaults);
    }

    ToolAnimations current() {
        return current;
    }

    double get(String path) {
        var node = tree.at(path);
        if (!node.isNumber()) {
            throw new IllegalArgumentException("Unknown numeric parameter " + path);
        }
        return node.doubleValue();
    }

    void set(String path, double value) {
        if (get(path) == value) {
            return;
        }
        var candidate = tree.deepCopy();
        int split = path.lastIndexOf('/');
        var parent = (ObjectNode) candidate.at(path.substring(0, split));
        String key = path.substring(split + 1);
        if (parent.get(key).isIntegralNumber()) {
            if (value != (int) value) {
                throw new IllegalArgumentException("Expected an integer for " + path);
            }
            parent.put(key, (int) value);
        } else {
            parent.put(key, value);
        }
        current = JSON.convertValue(candidate, ToolAnimations.class);
        tree = candidate;
    }

    void export(Path destination) throws IOException {
        String json = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(current);
        Files.writeString(destination, json + System.lineSeparator());
    }
}
