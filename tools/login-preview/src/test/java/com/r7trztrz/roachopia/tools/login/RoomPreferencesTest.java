package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.core.live.LiveConnectionRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verify mode isolation and that pasted links never reach disk.
 *
 * @author Simon Tian
 */
class RoomPreferencesTest {
    @Test void onlyAValidNumericRoomAndModeSurvive(@TempDir Path root) throws Exception {
        var store = new RoomPreferences(root, false);
        var dev = new RoomPreferences(root, true);
        assertTrue(store.read().isEmpty());
        store.save(new LiveConnectionRequest("https://live.bilibili.com/7?x=ignored", AUTHENTICATED));
        assertEquals(new LiveConnectionRequest("7", AUTHENTICATED), store.read().orElseThrow());
        assertTrue(dev.read().isEmpty());
        var file = root.resolve("config/settings.json");
        assertFalse(Files.readString(file).contains("ignored"));
        store.save(new LiveConnectionRequest("42", ANONYMOUS));
        assertEquals(ANONYMOUS, store.read().orElseThrow().mode());
        Files.writeString(file, "{}");
        assertTrue(store.read().isEmpty());
    }
}
