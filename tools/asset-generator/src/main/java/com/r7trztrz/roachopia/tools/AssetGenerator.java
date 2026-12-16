package com.r7trztrz.roachopia.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Exports the common rig and compatible part overrides without loading JavaFX.
 *
 * @author Simon Tian
 */
public final class AssetGenerator {
    private AssetGenerator() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        int count = generate(root.resolve("assets-source/roaches"),
                root.resolve("roachopia-desktop/src/main/resources/assets/roaches"));
        System.out.println("Generated " + count + " textures in " + root);
    }

    static int generate(Path sources, Path output) throws Exception {
        JsonNode rig = new ObjectMapper().readTree(output.resolve("common/rig.json").toFile());
        if (rig.required("schemaVersion").asInt() != 1) {
            throw new IOException("Unsupported rig version");
        }
        JsonNode outline = rig.required("outline");
        SvgRasterizer renderer = new SvgRasterizer(outline.required("color").asText(),
                outline.required("extraStrokeWidth").asDouble());
        Set<String> textures = new TreeSet<>();
        collectTextures(rig, textures);
        if (textures.isEmpty() || !Files.isDirectory(sources.resolve("common"))) {
            throw new IOException("Missing common artwork or texture definitions");
        }

        // Render everything before writing so a bad source cannot leave a partial set.
        Map<Path, byte[]> rendered = new TreeMap<>();
        try (var packs = Files.list(sources)) {
            for (Path pack : packs.filter(Files::isDirectory).toList()) {
                String name = pack.getFileName().toString();
                for (String texture : textures) {
                    String source = texture.replaceFirst("(-outline)?[.]png$", ".svg");
                    Path svg = pack.resolve(source);
                    // Partial variants only supply replacements for existing common parts.
                    if (!name.equals("common") && Files.notExists(svg)) {
                        continue;
                    }
                    if (!Files.isRegularFile(svg)) {
                        throw new IOException("Missing SVG: " + svg);
                    }
                    rendered.put(output.resolve(name).resolve(texture),
                            renderer.render(svg, texture.endsWith("-outline.png")));
                }
            }
        }
        for (var entry : rendered.entrySet()) {
            Files.createDirectories(entry.getKey().getParent());
            Files.write(entry.getKey(), entry.getValue());
        }
        return rendered.size();
    }

    private static void collectTextures(JsonNode node, Set<String> textures) throws IOException {
        if (node.isTextual() && node.textValue().endsWith(".png")) {
            String path = node.textValue();
            if (!path.matches("[a-z0-9-]+/[a-z0-9-]+[.]png")) {
                throw new IOException("Invalid rig texture path: " + path);
            }
            textures.add(path);
        }
        for (JsonNode child : node) {
            collectTextures(child, textures);
        }
    }
}
