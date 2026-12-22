package com.r7trztrz.roachopia.desktop.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Loads the bundled tool categories and validates the complete upgrade paths.
 *
 * @author Simon Tian
 */
public final class ToolCatalogLoader {
    private ToolCatalogLoader() {
    }

    public static ToolCatalog load() throws IOException {
        return load(ToolCatalogLoader.class::getResourceAsStream);
    }

    static ToolCatalog load(Function<String, InputStream> resources) throws IOException {
        List<ToolDefinition> definitions = new ArrayList<>();
        for (ToolCategory category : ToolCategory.values()) {
            String path = "/config/tools/" + category.name().toLowerCase(Locale.ROOT) + ".json";
            CategoryFile file = JsonConfig.read(resources, path, CategoryFile.class);
            if (file.schemaVersion() != 1) {
                throw new IOException("Unsupported schemaVersion " + file.schemaVersion() + " in " + path);
            }
            for (int i = 0; i < file.tools().size(); i++) {
                Entry entry = file.tools().get(i);
                String location = path + " tools[" + i + "]";
                if (entry == null) {
                    throw new IOException("Missing tool at " + location);
                }
                if (entry.id().category() != category) {
                    throw new IOException("Unexpected tool " + entry.id() + " in " + location);
                }
                try {
                    definitions.add(entry.definition());
                } catch (IOException | IllegalArgumentException error) {
                    throw new IOException("Invalid " + entry.id() + " at " + location + ": " + error.getMessage(), error);
                }
            }
        }
        try {
            return new ToolCatalog(definitions);
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid catalog in /config/tools/: " + error.getMessage(), error);
        }
    }

    /**
     * Versioned envelope for one category resource.
     *
     * @author Simon Tian
     */
    private record CategoryFile(int schemaVersion, List<Entry> tools) {
    }

    /**
     * Delays binding the parameters until the action selects a permitted record type.
     *
     * @author Simon Tian
     */
    private record Entry(ToolId id, int level, long price, String action, JsonNode parameters) {
        ToolDefinition definition() throws IOException {
            Class<? extends ToolSpec> type = switch (action) {
                case "STRIKE" -> ToolSpec.StrikeSpec.class;
                case "SPRAY_ATTACK" -> ToolSpec.SprayAttackSpec.class;
                case "CHAIN_LIGHTNING" -> ToolSpec.ChainLightningSpec.class;
                case "WIPE" -> ToolSpec.WipeSpec.class;
                case "SPRAY_CLEAN" -> ToolSpec.SprayCleanSpec.class;
                case "SCRUB" -> ToolSpec.ScrubSpec.class;
                case "GRAB" -> ToolSpec.GrabSpec.class;
                case "SCOOP" -> ToolSpec.ScoopSpec.class;
                case "VACUUM" -> ToolSpec.VacuumSpec.class;
                default -> throw new IllegalArgumentException("Unknown action: " + action);
            };
            if (!parameters.isObject()) {
                throw new IllegalArgumentException("Expected a parameters object");
            }
            return new ToolDefinition(id, level, price, JsonConfig.bind(parameters, type));
        }
    }
}
