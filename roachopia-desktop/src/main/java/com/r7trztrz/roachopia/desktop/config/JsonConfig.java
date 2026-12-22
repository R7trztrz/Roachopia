package com.r7trztrz.roachopia.desktop.config;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Function;

/**
 * Reads bundled configuration records with strict scalar types and path-aware errors.
 *
 * @author Simon Tian
 */
public final class JsonConfig {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    private JsonConfig() {
    }

    /** Applies the same strict mapping rules to a nested configuration object. */
    static <T> T bind(JsonNode node, Class<T> type) throws IOException {
        return JSON.treeToValue(node, type);
    }

    public static <T> T read(Function<String, InputStream> resources, String path,
                             Class<T> type) throws IOException {
        try (InputStream input = resources.apply(path)) {
            if (input == null) {
                throw new IOException("Missing configuration");
            }
            T config = JSON.readValue(input, type);
            if (config == null) {
                throw new IOException("Empty configuration");
            }
            return config;
        } catch (IOException error) {
            throw new IOException("Cannot load " + path + ": " + error.getMessage(), error);
        }
    }
}
