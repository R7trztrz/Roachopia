package com.r7trztrz.roachopia.desktop.persistence;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;

import java.io.IOException;

/**
 * Strict UTF-8 JSON boundary. Domain validation runs before a document may replace a save.
 *
 * @author Simon Tian
 */
final class PlayerSaveCodec {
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

    private final PlayerSaveMapper mapper;

    PlayerSaveCodec(ToolCatalog catalog) {
        mapper = new PlayerSaveMapper(catalog);
    }

    PlayerSave decode(byte[] bytes) throws IOException {
        var document = SaveMigration.current(JSON.readTree(bytes));
        var save = JSON.treeToValue(document, PlayerSave.class);
        try {
            mapper.restore(save);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid player progress", invalid);
        }
        return save;
    }

    byte[] encode(PlayerSave save) throws IOException {
        byte[] bytes = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(save);
        if (!save.equals(decode(bytes))) {
            throw new IOException("Player save did not survive serialization");
        }
        return bytes;
    }
}
