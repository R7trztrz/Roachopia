package com.r7trztrz.roachopia.tools.login;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import com.r7trztrz.roachopia.core.live.LiveConnectionRequest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Preview-only preferences. Store the last acknowledged numeric room and mode,
 * without touching the desktop player's settings or persisting login material.
 *
 * @author Simon Tian
 */
final class RoomPreferences {
    private static final JsonMapper JSON = new JsonMapper();
    private final Path file;

    RoomPreferences(Path directory, boolean developer) {
        file = directory.resolve(developer ? "config/dev" : "config").resolve("settings.json");
    }

    Optional<LiveConnectionRequest> read() {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 1024) return Optional.empty();
            var node = JSON.readTree(file.toFile());
            var number = node.path("roomId").asText();
            if (!RoomReference.normalize(number).equals(number)) return Optional.empty();
            return Optional.of(new LiveConnectionRequest(number,
                    LiveConnectionRequest.Mode.valueOf(node.path("mode").asText())));
        } catch (IOException | IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    void save(LiveConnectionRequest request) throws IOException {
        String number = RoomReference.normalize(request.roomId());
        var data = JSON.createObjectNode().put("roomId", number).put("mode", request.mode().name());
        Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(file.getParent(), "room-", ".tmp");
        try {
            JSON.writeValue(temp.toFile(), data);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unavailable) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
