package com.r7trztrz.roachopia.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Exports roach packs, tool artwork and shop textures without loading JavaFX.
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
        count += generateTools(root.resolve("assets-source/tools"),
                root.resolve("roachopia-desktop/src/main/resources/assets/tools"));
        count += generateShop(root.resolve("assets-source/shop"),
                root.resolve("roachopia-desktop/src/main/resources/assets/shop"));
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
        return writeTextures(rendered);
    }

    static int generateShop(Path sources, Path output) throws Exception {
        var renderer = new SvgRasterizer(null, 0);
        return writeTextures(Map.of(
                output.resolve("rochi.png"), renderer.renderTool(sources.resolve("rochi.svg"), false),
                output.resolve("lock.png"), renderer.renderTool(sources.resolve("lock.svg"), false)));
    }

    static int generateTools(Path sources, Path output) throws Exception {
        JsonNode manifest = new ObjectMapper().readTree(output.resolve("visuals.json").toFile());
        if (manifest.required("schemaVersion").asInt() != 1) {
            throw new IOException("Unsupported tool visuals version");
        }
        Set<String> textures = new TreeSet<>();
        collectTextures(manifest.required("tools"), textures);
        collectTextures(manifest.required("icons"), textures);
        Set<String> foregrounds = new TreeSet<>();
        collectTextures(manifest.required("foreground"), foregrounds);

        var renderer = new SvgRasterizer(null, 0);
        Map<Path, byte[]> rendered = new TreeMap<>();
        for (String texture : textures) {
            Path svg = sources.resolve(texture.replace(".png", ".svg"));
            rendered.put(output.resolve(texture), renderer.renderTool(svg, false));
        }
        for (String front : foregrounds) {
            String base = front.replace("-front.png", ".png");
            if (base.equals(front) || !textures.contains(base)) {
                throw new IOException("Missing base texture for " + front);
            }
            Path svg = sources.resolve(base.replace(".png", ".svg"));
            byte[] mask = renderer.renderTool(svg, true);
            rendered.put(output.resolve(front), maskedForeground(rendered.get(output.resolve(base)), mask));
        }
        return writeTextures(rendered);
    }

    // Sample final colors from the complete tool so overlapping strokes and highlights
    // stay identical when a jaw or scoop lip is drawn over a carried item.
    private static byte[] maskedForeground(byte[] texture, byte[] mask) throws IOException {
        var base = ImageIO.read(new ByteArrayInputStream(texture));
        var layer = ImageIO.read(new ByteArrayInputStream(mask));
        for (int y = 0; y < layer.getHeight(); y++) {
            for (int x = 0; x < layer.getWidth(); x++) {
                int alpha = layer.getRGB(x, y) >>> 24;
                int pixel = base.getRGB(x, y);
                layer.setRGB(x, y, (Math.min(alpha, pixel >>> 24) << 24) | (pixel & 0x00ffffff));
            }
        }
        var output = new ByteArrayOutputStream();
        ImageIO.write(layer, "png", output);
        return output.toByteArray();
    }

    private static int writeTextures(Map<Path, byte[]> rendered) throws IOException {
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
